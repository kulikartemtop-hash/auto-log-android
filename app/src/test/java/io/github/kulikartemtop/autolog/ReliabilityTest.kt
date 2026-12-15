package io.github.kulikartemtop.autolog

import org.junit.Assert.*
import org.junit.Test

class ReliabilityTest {
    @Test fun updateCacheMustMatchBothDigestAndSize() {
        val file = kotlin.io.path.createTempFile(suffix = ".apk").toFile()
        try {
            val digest = "sha256:ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
            file.writeText("abc")
            assertTrue(apkMatchesRelease(file, 3, digest))
            assertFalse(apkMatchesRelease(file, 4, digest))
            file.writeText("abd")
            assertFalse(apkMatchesRelease(file, 3, digest))
            file.delete()
            assertFalse(apkMatchesRelease(file, 3, digest))
        } finally { file.delete() }
    }

    @Test fun coverSamplingNeverStartsAtZeroAndUsesRoundedDimensions() {
        assertEquals(1, coverSampleSize(1200, 900))
        assertEquals(1, coverSampleSize(2048, 1024))
        assertEquals(2, coverSampleSize(2049, 1024))
        assertEquals(4, coverSampleSize(4097, 3000))
        assertEquals(8, coverSampleSize(12000, 8000))
    }

    @Test fun reminderMustBeActiveAndCompletionCannotPredateIt() {
        val task = Service("ТО", 100, 50, nextDay = 120)
        assertFalse(task.canBeCompletedAt(99, 60))
        assertFalse(task.canBeCompletedAt(110, 40))
        assertFalse(task.copy(closed = true).canBeCompletedAt(120, 60))
        assertFalse(task.copy(nextDay = null).canBeCompletedAt(120, 60))
        val next = Car("Авто", 50, listOf(task)).add(Service("ТО", 121, 55), 0)
        assertTrue(next.log.first().closed)
        assertEquals(55, next.km)
    }

    @Test(expected = IllegalArgumentException::class)
    fun invalidCompletionDoesNotCloseExistingReminder() {
        val task = Service("ТО", 100, 50, nextDay = 120)
        Car("Авто", 50, listOf(task)).add(Service("ТО", 99, 55), 0)
    }
}
