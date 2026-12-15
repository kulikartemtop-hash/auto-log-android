package io.github.kulikartemtop.autolog

import android.app.Application
import android.content.Context
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.File
import java.security.MessageDigest
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class BackupTest {
    private val car = Car("Машина 🚙", 20, log = listOf(Service("Масло", 100, 10, bill = Bill(100))),
        fuel = listOf(FuelFill(102, 20, 2_500, 300, true, DriveMode.CITY)),
        odometer = listOf(OdometerReading(101, 12)), plans = listOf(PlannedExpense(PlanExpenseType.INSURANCE, 120, 450)))
    private val first = BackupGarage(listOf(car), 0, emptyMap())
    private val empty = BackupGarage(emptyList(), 0, emptyMap())

    @Test fun roundTripWithSelectedCarAndJournal() {
        val garage = first.copy(cars = first.cars + car.copy(name = "Другая"), selected = 1)
        assertEquals(garage, parseGarageBackup(garage.encodeBackup()))
    }

    @Test fun corruptionAndWrongVersionCannotProducePreview() {
        val raw = first.encodeBackup().decodeToString()
        listOf(raw.dropLast(10), raw.replace("Масло", "Другое"), raw.replace("\"version\":1", "\"version\":2"))
            .forEach { assertTrue(runCatching { parseGarageBackup(it.encodeToByteArray()) }.isFailure) }
        val invalidImage = first.copy(covers = mapOf(0 to "aGVsbG8="))
        assertTrue(runCatching { parseGarageBackup(invalidImage.encodeBackup()) }.isFailure)
        assertTrue(runCatching { first.copy(selected = 99).encodeBackup() }.isFailure)
    }

    @Test fun semanticValidationRejectsInvalidContentsEvenWithValidChecksum() {
        val envelope = Json.parseToJsonElement(first.encodeBackup().decodeToString()).jsonObject
        val valid = envelope.getValue("payload").jsonPrimitive.content
        val invalidPayloads = listOf(
            valid.replace("\"day\":100", "\"day\":${Long.MAX_VALUE}"),
            valid.replace("\"labor\":100", "\"labor\":-1"),
            valid.replace("\"labor\":100", "\"labor\":${Long.MAX_VALUE}"),
            valid.replace("Масло", "x".repeat(1_025))
        )
        invalidPayloads.forEach { payload ->
            assertNotEquals(valid, payload)
            val digest = MessageDigest.getInstance("SHA-256").digest(payload.encodeToByteArray())
                .joinToString("") { "%02x".format(it.toInt() and 255) }
            val forged = Json.encodeToString(buildJsonObject {
                for ((name, value) in envelope) put(name, value)
                put("payload", payload)
                put("sha256", digest)
            })
            assertTrue(runCatching { parseGarageBackup(forged.encodeToByteArray()) }.isFailure)
        }
    }

    @Test fun boundedReadRejectsExtraByte() {
        assertArrayEquals(byteArrayOf(1, 2), ByteArrayInputStream(byteArrayOf(1, 2)).readBackupLimited(2))
        assertTrue(runCatching { ByteArrayInputStream(byteArrayOf(1, 2, 3)).readBackupLimited(2) }.isFailure)
    }

    @Test fun restoreExplicitEmptyReplacesAndRemovesObsoleteCover() {
        val ctx = RuntimeEnvironment.getApplication()
        val prefs = ctx.getSharedPreferences("journal", Context.MODE_PRIVATE)
        val cover = File(ctx.filesDir, "cover-0.jpg").apply { writeText("old") }
        val before = ctx.captureGarageBackup(first.cars, 0)
        ctx.restoreGarageBackup(prefs, before, empty)
        assertEquals("[]", prefs.getString("cars", null))
        assertFalse(cover.exists())
        assertFalse(File(ctx.filesDir, "autolog-backup-pending").exists())
    }

    @Test fun writeFailureRollsBackPrefsAndOriginalCover() {
        val ctx = RuntimeEnvironment.getApplication()
        val prefs = ctx.getSharedPreferences("journal", Context.MODE_PRIVATE)
        val cover = File(ctx.filesDir, "cover-0.jpg").apply { writeText("old") }
        val before = ctx.captureGarageBackup(first.cars, 0)
        assertTrue(runCatching { ctx.restoreGarageBackup(prefs, before, empty) { error("fake failure") } }.isFailure)
        assertTrue(prefs.getString("cars", "")!!.contains("Масло"))
        assertEquals("old", cover.readText())
        assertFalse(File(ctx.filesDir, "autolog-backup-pending").exists())
    }

    @Test fun interruptedRestoreIsReversedOnStartup() {
        val ctx = RuntimeEnvironment.getApplication()
        val prefs = ctx.getSharedPreferences("journal", Context.MODE_PRIVATE)
        assertTrue(runCatching { ctx.restoreGarageBackup(prefs, first, empty) { throw AssertionError("process died") } }.isFailure)
        assertEquals("[]", prefs.getString("cars", null))
        assertTrue(File(ctx.filesDir, "autolog-backup-pending").exists())
        recoverGarageBackup(ctx, prefs)
        assertTrue(prefs.getString("cars", "")!!.contains("Масло"))
        assertFalse(File(ctx.filesDir, "autolog-backup-pending").exists())
    }
}
