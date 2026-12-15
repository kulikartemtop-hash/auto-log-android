package io.github.kulikartemtop.autolog

import android.content.Context
import android.content.SharedPreferences
import android.graphics.BitmapFactory
import android.util.AtomicFile
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.time.LocalDate
import java.util.Base64
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

internal object GarageFileLock

internal object BackupRestoreSession {
    private val active = MutableStateFlow(false)
    val inProgress = active.asStateFlow()
    fun begin(): Boolean = active.compareAndSet(false, true)
    fun end() { active.value = false }
}

internal const val backupMaxBytes = 32 * 1024 * 1024
private const val coverMaxBytes = 4 * 1024 * 1024
private const val backupVersion = 1
private const val backupMaxRecords = 100_000
private const val backupMaxPrice = 99_999_999_999L
private val backupDates = LocalDate.of(1, 1, 1).toEpochDay()..LocalDate.of(9999, 12, 31).toEpochDay()

@Serializable
internal data class BackupGarage(
    val cars: List<Car>,
    val selected: Int,
    val covers: Map<Int, String>
)

@Serializable
private data class BackupEnvelope(val format: String, val version: Int, val payload: String, val sha256: String)

private fun String.backupSha() = MessageDigest.getInstance("SHA-256")
    .digest(toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it.toInt() and 255) }

internal fun InputStream.readBackupLimited(limit: Int = backupMaxBytes): ByteArray {
    val result = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (true) {
        val n = read(buffer)
        if (n < 0) break
        require(n <= limit - result.size()) { "Файл слишком большой" }
        result.write(buffer, 0, n)
    }
    return result.toByteArray()
}

private fun BackupGarage.validateShape(validateRecords: Boolean = true) {
    require(cars.size <= 1_000)
    require(if (cars.isEmpty()) selected == 0 else selected in cars.indices)
    require(covers.keys.all { it in cars.indices })
    if (!validateRecords) return
    var remaining = backupMaxRecords
    fun count(size: Int) {
        require(size in 0..remaining)
        remaining -= size
    }
    fun date(day: Long?) { require(day == null || day in backupDates) }
    fun price(value: Long?) { require(value == null || value in 0..backupMaxPrice) }
    for (car in cars) {
        require(car.name.length <= 1_024)
        count(car.log.size)
        count(car.fuel.size)
        count(car.plans.size)
        count(car.odometer.size)
        for (service in car.log) {
            require(service.title.length <= 1_024 && service.note.length <= 16_384)
            date(service.day)
            date(service.nextDay)
            price(service.bill.labor)
            count(service.bill.parts.size)
            for (part in service.bill.parts) {
                require(part.name.length <= 1_024)
                price(part.cost)
            }
        }
        for (fill in car.fuel) date(fill.day)
        for (reading in car.odometer) date(reading.day)
        for (plan in car.plans) {
            require(plan.note.length <= 16_384)
            date(plan.day)
            price(plan.estimate)
        }
    }
}

internal fun BackupGarage.encodeBackup(): ByteArray {
    validateShape()
    val payload = Json.encodeToString(this)
    return Json.encodeToString(BackupEnvelope("AutoLog", backupVersion, payload, payload.backupSha()))
        .toByteArray(Charsets.UTF_8).also { require(it.size <= backupMaxBytes) }
}

internal fun decodeGarageBackup(bytes: ByteArray): BackupGarage {
    require(bytes.size <= backupMaxBytes)
    val archive = Json.decodeFromString<BackupEnvelope>(bytes.decodeToString(throwOnInvalidSequence = true))
    require(archive.format == "AutoLog" && archive.version == backupVersion)
    require(archive.payload.backupSha() == archive.sha256)
    return Json.decodeFromString<BackupGarage>(archive.payload).also { it.validateShape() }
}

private fun BackupGarage.validatedPhotos(): Map<Int, ByteArray> = covers.mapValues { (_, text) ->
    require(text.length <= ((coverMaxBytes + 2) / 3) * 4)
    val jpg = Base64.getDecoder().decode(text)
    require(jpg.size in 4..coverMaxBytes && jpg[0] == 0xff.toByte() && jpg[1] == 0xd8.toByte()
        && jpg[jpg.lastIndex - 1] == 0xff.toByte() && jpg.last() == 0xd9.toByte())
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(jpg, 0, jpg.size, bounds)
    require(bounds.outWidth in 1..8192 && bounds.outHeight in 1..8192 &&
        bounds.outWidth.toLong() * bounds.outHeight <= 16_000_000L)
    val bitmap = requireNotNull(BitmapFactory.decodeByteArray(jpg, 0, jpg.size,
        BitmapFactory.Options().apply { inSampleSize = 4 }))
    bitmap.recycle()
    jpg
}

internal fun parseGarageBackup(bytes: ByteArray): BackupGarage =
    decodeGarageBackup(bytes).also { it.validatedPhotos() }

private fun Context.coverFile(index: Int) = File(filesDir, "cover-$index.jpg")
private fun Context.rollbackFile() = AtomicFile(File(filesDir, "autolog-backup-rollback.json"))
private fun Context.rollbackMarker() = File(filesDir, "autolog-backup-pending")

internal fun Context.captureGarageBackup(cars: List<Car>, selected: Int): BackupGarage =
    synchronized(GarageFileLock) { BackupGarage(cars, selected, buildMap {
        var total = 0
        for (index in cars.indices) {
            val file = coverFile(index)
            if (file.exists() || File(file.path + ".bak").exists()) {
                val bytes = AtomicFile(file).openRead().use {
                    it.readBackupLimited(minOf(coverMaxBytes, backupMaxBytes / 2 - total))
                }
                total += bytes.size
                put(index, Base64.getEncoder().encodeToString(bytes))
            }
        }
    }) }

private fun AtomicFile.writeBackupBytes(bytes: ByteArray) {
    val stream = startWrite()
    try {
        stream.write(bytes)
        finishWrite(stream)
    } catch (e: Exception) {
        failWrite(stream)
        throw e
    }
    // AtomicFile's finishWrite logs a failed rename rather than throwing.
    check(openRead().use { it.readBackupLimited() }.contentEquals(bytes))
}

private fun Context.writeGarageBackup(prefs: SharedPreferences, state: BackupGarage,
                                      photos: Map<Int, ByteArray>, extent: Int) {
    for (index in 0 until extent) {
        val file = coverFile(index)
        val data = photos[index]
        if (data == null) {
            AtomicFile(file).delete()
            check(!file.exists() && !File(file.path + ".bak").exists() && !File(file.path + ".new").exists())
        } else AtomicFile(file).writeBackupBytes(data)
    }
    check(prefs.edit().putString("cars", Json.encodeToString(state.cars))
        .putInt("current", state.selected).commit())
}

@Serializable
private data class BackupRollback(val garage: BackupGarage, val affectedCovers: Int)

internal fun recoverGarageBackup(context: Context, prefs: SharedPreferences) = synchronized(GarageFileLock) {
    val marker = context.rollbackMarker()
    if (!marker.exists()) return@synchronized
    val rollback = context.rollbackFile().openRead().use {
        Json.decodeFromString<BackupRollback>(it.readBackupLimited().decodeToString(throwOnInvalidSequence = true))
    }
    rollback.garage.validateShape(validateRecords = false)
    require(rollback.affectedCovers in rollback.garage.cars.size..1_000)
    // The local rollback restores the original bytes even if an old cover was already damaged.
    val photos = rollback.garage.covers.mapValues { (_, image) -> Base64.getDecoder().decode(image) }
    context.writeGarageBackup(prefs, rollback.garage, photos, rollback.affectedCovers)
    check(marker.delete())
    context.rollbackFile().delete()
}

internal fun Context.restoreGarageBackup(prefs: SharedPreferences, before: BackupGarage, incoming: BackupGarage,
                                         afterWrite: () -> Unit = {}) = synchronized(GarageFileLock) {
    incoming.validateShape()
    val photos = incoming.validatedPhotos()
    val marker = rollbackMarker()
    check(!marker.exists())
    val extent = maxOf(before.cars.size, incoming.cars.size)
    val rollback = Json.encodeToString(BackupRollback(before, extent)).toByteArray(Charsets.UTF_8)
    require(rollback.size <= backupMaxBytes)
    rollbackFile().writeBackupBytes(rollback)
    check(marker.createNewFile())
    try {
        writeGarageBackup(prefs, incoming, photos, extent)
        afterWrite()
        check(marker.delete())
        rollbackFile().delete()
    } catch (e: Exception) {
        try {
            recoverGarageBackup(this, prefs)
        } catch (rollbackFailure: Exception) {
            throw BackupRecoveryPendingException(rollbackFailure).apply { addSuppressed(e) }
        }
        throw e
    }
}

internal class BackupRecoveryPendingException(cause: Throwable) : Exception(cause)
