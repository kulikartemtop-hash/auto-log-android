package io.github.kulikartemtop.autolog

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.serialization.json.Json
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

internal data class ReminderCandidate(
    val key: String, val title: String, val car: String, val day: Long?, val targetKm: Int?,
    val currentKm: Int, val previousKm: Int?
) {
    val dateKey get() = "$key|date|$day"
    val kmKey get() = "$key|km|$targetKm"

    fun signals(today: Long, leadDays: Int): Set<String> = buildSet {
        if (day != null && day - leadDays <= today) add(dateKey)
        if (targetKm != null && previousKm != null && previousKm < targetKm && currentKm >= targetKm) add(kmKey)
    }
}

internal fun List<Car>.reminderCandidates(oldCars: List<Car>?): List<ReminderCandidate> = flatMapIndexed { i, car ->
    val prior = oldCars?.getOrNull(i)?.takeIf { it.name == car.name }
    // A changed list position after removal must not be interpreted as a fresh odometer reading.
    val previousKm = prior?.takeIf { oldCars?.size == size }?.km
    val owner = "${car.name.length}:${car.name}|${take(i).count { it.name == car.name }}"
    car.log.filter { !it.closed && (it.nextDay != null || it.nextKm != null) }.map {
        ReminderCandidate("$owner|service|${it.day}|${it.km}|${it.title.length}:${it.title}",
            it.title, car.name, it.nextDay, it.nextKm, car.km, previousKm)
    } + car.plans.mapIndexedNotNull { index, plan ->
        if (plan.done) null else {
            val duplicate = car.plans.take(index).count { it.type == plan.type && it.day == plan.day }
            ReminderCandidate("$owner|plan|${plan.type.name}|$duplicate", plan.type.label, car.name, plan.day, null, car.km, null)
        }
    }
}

internal object ReminderNotifications {
    const val CHANNEL_ID = "garage_reminders"
    internal val leadOptions = listOf(0, 3, 7, 14)
    private const val REQUEST_CODE = 7321
    private const val NOTIFICATION_ID = 7322

    private fun prefs(context: Context) = context.getSharedPreferences("reminder_settings", Context.MODE_PRIVATE)
    fun enabled(context: Context) = prefs(context).getBoolean("enabled", false)
    fun lead(context: Context) = prefs(context).getInt("lead_days", 7).takeIf { it in leadOptions } ?: 7
    private fun manager(context: Context) = context.getSystemService(NotificationManager::class.java)
    fun ensureChannel(context: Context) {
        manager(context).createNotificationChannel(NotificationChannel(
            CHANNEL_ID, "Напоминания об автомобиле", NotificationManager.IMPORTANCE_DEFAULT
        ).apply { description = "Сроки ТО, страховки и другие события из плана" })
    }

    fun permitted(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return false
        val nm = manager(context)
        return nm.areNotificationsEnabled() && nm.getNotificationChannel(CHANNEL_ID)?.importance != NotificationManager.IMPORTANCE_NONE
    }

    fun configure(context: Context, enabled: Boolean, days: Int) {
        require(days in leadOptions)
        prefs(context).edit().putBoolean("enabled", enabled).putInt("lead_days", days).apply()
        refresh(context)
    }

    private fun alarmIntent(context: Context) = PendingIntent.getBroadcast(
        context, REQUEST_CODE, Intent(context, ReminderReceiver::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private val worker = Executors.newSingleThreadScheduledExecutor()
    // Accessed only by the reminder worker.
    private var deferred = false

    fun refresh(context: Context, oldCars: List<Car>? = null, freshReading: Boolean = false, finish: () -> Unit = {}) {
        val app = context.applicationContext
        val expected = if (freshReading) app.getSharedPreferences("journal", Context.MODE_PRIVATE).getString("cars", null) else null
        worker.execute {
            try { refreshCommitted(app, expected, oldCars.takeIf { freshReading }) }
            finally { finish() }
        }
    }

    private fun refreshCommitted(app: Context, expected: String? = null, oldCars: List<Car>? = null) {
        fun defer() {
            if (deferred) return
            deferred = true
            worker.schedule({
                deferred = false
                refreshCommitted(app)
            }, 500, TimeUnit.MILLISECONDS)
        }

        // Do not wait on a long restore transaction to finish an Android broadcast.
        if (BackupRestoreSession.inProgress.value) {
            defer()
            return
        }
        synchronized(GarageFileLock) {
            if (BackupRestoreSession.inProgress.value) {
                defer()
                return
            }
            val journal = app.getSharedPreferences("journal", Context.MODE_PRIVATE)
            // A boot receiver can be the first entry point after interruption of a restore.
            // If rollback cannot be read, suppress reminders rather than consume partial state.
            val committed = runCatching {
                recoverGarageBackup(app, journal)
                journal.getString("cars", null) ?: "[]"
            }.getOrNull()
            evaluate(app, committed, oldCars.takeIf { committed != null && committed == expected })
        }
    }

    private fun evaluate(app: Context, raw: String?, oldCars: List<Car>?) {
        val alarm = app.getSystemService(AlarmManager::class.java)
        val pending = alarmIntent(app)
        val nm = manager(app)
        if (!enabled(app)) {
            alarm.cancel(pending)
            nm.cancel(NOTIFICATION_ID)
            return
        }
        ensureChannel(app)
        if (!permitted(app)) {
            alarm.cancel(pending)
            nm.cancel(NOTIFICATION_ID)
            return
        }
        val cars = raw?.let { runCatching { Json.decodeFromString<List<Car>>(it) }.getOrNull() }
        if (cars == null) {
            alarm.cancel(pending)
            nm.cancel(NOTIFICATION_ID)
            return
        }
        val day = LocalDate.now().toEpochDay()
        val days = lead(app)
        val candidates = cars.reminderCandidates(oldCars)
        val allKeys = candidates.flatMapTo(hashSetOf()) { event ->
            listOfNotNull(event.dateKey.takeIf { event.day != null }, event.kmKey.takeIf { event.targetKm != null })
        }
        val state = prefs(app)
        val sent = state.getStringSet("delivered", emptySet()).orEmpty().intersect(allKeys)
        val previous = state.getStringSet("shown", emptySet()).orEmpty()
        val validShown = previous.intersect(allKeys)
        val newSignals = candidates.flatMapTo(hashSetOf()) { it.signals(day, days) } - sent
        val activelyShowing = nm.activeNotifications.any { it.id == NOTIFICATION_ID }
        val merged = when {
            newSignals.isNotEmpty() -> newSignals + if (activelyShowing) validShown else emptySet()
            activelyShowing -> validShown
            else -> emptySet()
        }
        if (merged.isEmpty()) nm.cancel(NOTIFICATION_ID)
        else if (newSignals.isNotEmpty() || merged != previous) {
            val messages = candidates.mapNotNull { item ->
                val reason = when {
                    item.kmKey in merged -> "срок по пробегу"
                    item.dateKey in merged -> item.day?.date()
                    else -> null
                } ?: return@mapNotNull null
                "${item.car}: ${item.title} · $reason"
            }.distinct()
            val open = PendingIntent.getActivity(app, REQUEST_CODE,
                Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val note = Notification.Builder(app, CHANNEL_ID).setSmallIcon(R.drawable.i_bell)
                .setContentTitle(if (messages.size == 1) "Напоминание из Автожурнала" else "Автожурнал: событий — ${messages.size}")
                .setContentText(messages.first()).setContentIntent(open).setAutoCancel(true)
                .setVisibility(Notification.VISIBILITY_PRIVATE).setOnlyAlertOnce(newSignals.isEmpty())
            if (messages.size > 1) note.setStyle(Notification.InboxStyle().apply { messages.take(6).forEach { addLine(it) } })
            runCatching { nm.notify(NOTIFICATION_ID, note.build()) }.onFailure { return }
        }
        state.edit().putStringSet("delivered", sent + newSignals).putStringSet("shown", merged).apply()

        val zone = ZoneId.systemDefault()
        val nextDay = candidates.mapNotNull { it.day?.minus(days.toLong()) }.filter { it > day }.minOrNull()
        if (nextDay == null) alarm.cancel(pending)
        else {
            val next = LocalDate.ofEpochDay(nextDay).atTime(9, 0).atZone(zone).toInstant().toEpochMilli()
            alarm.setWindow(AlarmManager.RTC_WAKEUP, next, 60L * 60L * 1000L, pending)
        }
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        ReminderNotifications.refresh(context, finish = pending::finish)
    }
}
