package io.github.kulikartemtop.autolog

import android.app.AlarmManager
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.time.LocalDate
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.junit.Test

class ReminderNotificationsTest {
    private val day = 20000L

    @Test fun dateOpensAtSelectedLeadBoundaryAndNeverRequiresMileage() {
        val fixed = ReminderCandidate("a", "Масло", "Авто", day, null, 0, null)
        assertTrue(fixed.signals(day - 8, 7).isEmpty())
        assertEquals(setOf(fixed.dateKey), fixed.signals(day - 7, 7))
        assertTrue(fixed.signals(day - 1, 0).isEmpty())
        assertEquals(setOf(fixed.dateKey), fixed.signals(day, 0))
    }

    @Test fun mileageRequiresCrossingAndCanTriggerAlongsideDate() {
        val candidate = ReminderCandidate("a", "Масло", "Авто", day, 5000, 5000, 4999)
        assertEquals(setOf(candidate.kmKey), candidate.signals(day - 8, 7))
        assertEquals(setOf(candidate.kmKey, candidate.dateKey), candidate.signals(day - 7, 7))
        assertTrue(candidate.copy(previousKm = 5000).signals(day - 8, 7).isEmpty())
        assertTrue(candidate.copy(previousKm = null).signals(day - 8, 7).isEmpty())
        assertTrue(candidate.copy(currentKm = 4999).signals(day - 8, 7).isEmpty())
    }

    @Test fun closedOrCompletedEventsCannotNotify() {
        val service = Service("Масло", day - 7, 4500, nextDay = day)
        val expense = PlannedExpense(PlanExpenseType.TIRES, day)
        val car = Car("Авто", 5000, log = listOf(service, service.copy(closed = true)),
            plans = listOf(expense, expense.copy(done = true)))
        val active = listOf(car).reminderCandidates(null)
        assertEquals(listOf("Масло", expense.type.label), active.map { it.title })
        assertNotEquals(active[0].dateKey, active[1].dateKey)
    }

    @Test fun budgetChangesDoNotRepeatDeliveredAlerts() {
        val expense = PlannedExpense(PlanExpenseType.INSURANCE, day)
        val car = Car("Авто", 5000, plans = listOf(expense, expense))
        val original = listOf(car).reminderCandidates(null)
        val changed = listOf(car.copy(plans = listOf(expense.copy(estimate = 100L), expense))).reminderCandidates(null)
        assertEquals(original.map { it.dateKey }, changed.map { it.dateKey })
        assertEquals(2, original.map { it.dateKey }.distinct().size)
    }

    @Test fun mileageIsNotCarriedBetweenDifferentCarsOrAfterCarRemoval() {
        val service = Service("Ремонт", day - 7, 0, nextKm = 100)
        val old = Car("Старое", 50, listOf(service))
        val same = old.copy(km = 100)
        assertEquals(50, listOf(same).reminderCandidates(listOf(old)).single().previousKm)
        assertNull(listOf(same.copy(name = "Другое")).reminderCandidates(listOf(old)).single().previousKm)
        assertNull(listOf(same).reminderCandidates(listOf(old, Car("Удалённое", 500))).single().previousKm)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ReminderPlatformTest {
    @Test fun enabledSchedulesFutureAndPostsDueOnceThenOptOutClearsBoth() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        val nm = app.getSystemService(NotificationManager::class.java)
        val alarms = shadowOf(app.getSystemService(AlarmManager::class.java))
        val reminders = shadowOf(nm)
        val today = LocalDate.now().toEpochDay()
        val car = Car("Авто", 5000, plans = listOf(
            PlannedExpense(PlanExpenseType.TIRES, today + 3),
            PlannedExpense(PlanExpenseType.INSURANCE, today + 30)
        ))
        app.getSharedPreferences("journal", Context.MODE_PRIVATE).edit()
            .putString("cars", Json.encodeToString(listOf(car))).commit()
        fun awaitRefresh() {
            val barrier = CountDownLatch(1)
            ReminderNotifications.refresh(app, finish = barrier::countDown)
            assertTrue(barrier.await(10, TimeUnit.SECONDS))
        }
        awaitRefresh()
        assertEquals(0, reminders.size())
        assertNull(alarms.nextScheduledAlarm)
        assertTrue(BackupRestoreSession.begin())
        try {
            ReminderNotifications.configure(app, true, 7)
            awaitRefresh()
            assertEquals(0, reminders.size())
            assertNull(alarms.nextScheduledAlarm)
        } finally {
            BackupRestoreSession.end()
        }
        awaitRefresh()
        assertEquals(1, reminders.size())
        assertNotNull(alarms.nextScheduledAlarm)
        nm.cancelAll()
        awaitRefresh()
        assertEquals(0, reminders.size())
        assertNotNull(alarms.nextScheduledAlarm)
        ReminderNotifications.configure(app, false, 7)
        awaitRefresh()
        assertEquals(0, reminders.size())
        assertNull(alarms.nextScheduledAlarm)
    }
}
