package io.github.kulikartemtop.autolog

import java.time.LocalDate
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class FuelTest {
    private val date = LocalDate.of(2026, 12, 15)
    private fun fill(daysAgo: Long, km: Int, liters: Int, mode: DriveMode = DriveMode.CITY,
                     full: Boolean = true, cost: Long = liters * 6_000L) =
        FuelFill(date.minusDays(daysAgo).toEpochDay(), km, liters * 1000, cost, full, mode)

    @Test fun oldJournalWithoutFuelStillLoadsAndNewEntriesRoundTrip() {
        val old = Json.decodeFromString<Car>("""{"name":"Audi","km":1000,"log":[{"title":"ТО","day":20000,"km":900}]}""")
        assertTrue(old.fuel.isEmpty())
        val next = old.putFuel(fill(0, 1100, 30))
        assertEquals(1100, next.km)
        assertEquals(old.log, next.log)
        assertEquals(next, Json.decodeFromString<Car>(Json.encodeToString(next)))
    }

    @Test fun consumptionCountsIntermediateTopUpsButNotFirstPurchase() {
        val fills = listOf(fill(8, 1000, 55), fill(5, 1200, 10, full = false), fill(0, 1500, 30))
        val interval = fills.reversed().fuelIntervals().single()
        assertEquals(500, interval.distance)
        assertEquals(40_000L, interval.milliliters)
        assertEquals(8.0, listOf(interval).fuelRate()!!.per100, 0.000001)
    }

    @Test fun weightedConsumptionAndSeparateModes() {
        val fills = listOf(fill(12, 0, 30), fill(9, 100, 12), fill(7, 300, 10, DriveMode.HIGHWAY),
            fill(3, 400, 6, DriveMode.CITY, full = false), fill(0, 600, 21, DriveMode.HIGHWAY))
        val summary = fills.fuelSummary(Period.ALL, date)
        assertEquals(12.0, summary.rate(DriveMode.CITY)!!.per100, 0.000001)
        assertEquals(5.0, summary.rate(DriveMode.HIGHWAY)!!.per100, 0.000001)
        assertEquals(9.0, summary.rate(DriveMode.MIXED)!!.per100, 0.000001)
        assertEquals(49.0 / 6, summary.rate!!.per100, 0.000001)
    }

    @Test fun receiptTotalsUseDatesAndIntervalBelongsToClosingDate() {
        val fills = listOf(fill(20, 1000, 40), fill(1, 1200, 30), fill(0, 1400, 20))
        assertEquals(120_000L, fills.fuelSummary(Period.DAY, date).total)
        assertEquals(300_000L, fills.fuelSummary(Period.WEEK, date).total)
        assertEquals(300_000L, fills.fuelSummary(Period.MONTH, date).total)
        assertEquals(540_000L, fills.fuelSummary(Period.ALL, date).total)
        assertEquals(10.0, fills.fuelSummary(Period.DAY, date).rate!!.per100, 0.000001)
        assertEquals(400L, fills.fuelSummary(Period.MONTH, date).rate!!.km)
        assertEquals(20_000L, fills.fuelSummary(Period.MONTH, date).averageDailyCost(Period.MONTH, date, date))
    }

    @Test fun incompleteAndZeroDistanceDoNotInventConsumption() {
        val fills = listOf(fill(5, 1000, 40), fill(4, 1000, 5), fill(0, 1100, 8, full = false))
        assertNull(fills.fuelSummary(Period.ALL, date).rate)
        assertEquals(318_000L, fills.fuelSummary(Period.ALL, date).total)
    }

    @Test fun forecastsCountDaysWithoutPurchasesAndExcludeOlderOrFutureReceipts() {
        val fills = listOf(fill(40, 100, 20, cost = 999_999), fill(18, 200, 30, cost = 90_000),
            fill(3, 400, 30, cost = 60_000), fill(-1, 500, 60, cost = 999_999))
        val forecast = fills.fuelForecast(date)!!
        assertEquals(30L, forecast.days)
        assertEquals(5_000L, forecast.cost(1))
        assertEquals(35_000L, forecast.cost(7))
        assertEquals(150_000L, forecast.cost(30))
        assertNull(fills.takeLast(1).fuelForecast(date))
        assertNull(listOf(fill(1, 10, 10), fill(0, 20, 10)).fuelForecast(date))
    }

    @Test fun chronologicallyImpossibleOdometerIsRejectedButEditingExcludesCurrentEntry() {
        val car = Car("Audi", 500).putFuel(fill(7, 200, 30)).putFuel(fill(0, 500, 20))
        assertFalse(car.validFuelOdometer(date.minusDays(2).toEpochDay(), 501, null))
        assertTrue(car.validFuelOdometer(date.minusDays(2).toEpochDay(), 501, 1))
        assertEquals(501, car.putFuel(fill(2, 501, 20), 1).km)
    }

    @Test fun acceptsDecimalLitersButRejectsZeroAndExcessPrecision() {
        assertEquals(40125, "40,125".fuelMilliliters())
        assertEquals(500, "0.5".fuelMilliliters())
        assertNull("0".fuelMilliliters())
        assertNull("1,2345".fuelMilliliters())
        assertNull("9000".fuelMilliliters())
    }
}
