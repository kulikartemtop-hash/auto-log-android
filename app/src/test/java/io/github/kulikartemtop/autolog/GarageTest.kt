package io.github.kulikartemtop.autolog

import java.time.LocalDate
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class GarageTest {
    private val today = LocalDate.of(2026, 12, 15)
    private val day = today.toEpochDay()
    private val oil = Service("Масло", day - 300, 80000, nextDay = day + 30, nextKm = 90000)

    @Test fun eitherLimitTriggers() {
        assertEquals(Status.DUE, oil.status(today, 90000))
        assertEquals(Status.DUE, oil.status(today.plusDays(30), 81000))
        assertEquals(Status.DUE, oil.copy(nextKm = null).status(today.plusDays(31), 81000))
        assertEquals(Status.DUE, oil.copy(nextDay = null).status(today, 90001))
    }

    @Test fun warningBoundaries() {
        assertEquals(Status.PLANNED, oil.status(today.plusDays(22), 89499))
        assertEquals(Status.SOON, oil.status(today.plusDays(23), 89499))
        assertEquals(Status.SOON, oil.status(today, 89500))
        assertEquals(Status.NONE, oil.copy(nextKm = null, nextDay = null).status(today, 95000))
    }

    @Test fun historyKeepsCurrentOdometer() {
        assertEquals(87000, Car("Авто", 87000).add(oil).km)
    }

    @Test fun completionKeepsHistoryAndReplacesOnlySelectedReminder() {
        val car = Car("Авто", 88000).add(oil).add(oil.copy(title = "Фильтр"))
        val updated = car.add(Service("Масло", day, 90000, nextKm = 100000), 0)
        assertEquals(90000, updated.km)
        assertEquals(listOf(Status.NONE, Status.DUE, Status.PLANNED),
            updated.log.map { it.status(today, updated.km) })
        assertEquals(updated, Json.decodeFromString<Car>(Json.encodeToString(updated)))
    }

    @Test(expected = IllegalArgumentException::class)
    fun invalidTarget() { oil.copy(nextKm = 80000) }
}
