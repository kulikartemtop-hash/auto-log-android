package io.github.kulikartemtop.autolog

import org.junit.Assert.*
import org.junit.Test

class ReliabilityTest {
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
