package io.github.kulikartemtop.autolog

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class CostPerKmTest {
    private val today = LocalDate.of(2026, 12, 15)
    private fun day(delta: Long) = today.plusDays(delta).toEpochDay()
    private fun fuel(delta: Long, km: Int, cost: Long = 13_537) =
        FuelFill(day(delta), km, 1_000, cost, true, DriveMode.CITY)

    @Test fun exactMoneyAndMatchingPeriod() {
        val car = Car("Тест", 1_000, listOf(
            Service("За пределами недели", day(-3), 800, bill = Bill(99_000)),
            Service("Плановое ТО", day(-1), 900, bill = Bill(1_000, listOf(Part("Фильтр", 225), Part("Масло")))),
            Service("Без цены", day(0), 999)
        ), listOf(fuel(0, 1_000), fuel(1, 1_000)))
        val cost = car.costPerKm(Period.WEEK, today, today)
        assertEquals(100, cost.distance)
        assertEquals("1.35", cost.rate(cost.fuelCost)?.toPlainString())
        assertEquals("1.48", cost.rate(cost.totalCost)?.toPlainString())
        assertTrue(cost.hasUnpricedService)
        assertFalse(cost.partialPeriod)
    }

    @Test fun noMileageOrSpendIsNotAFakeEstimate() {
        val fill = fuel(0, 900)
        assertEquals(CostMileageIssue.MISSING, Car("Тест", 1_000, fuel = listOf(fill))
            .costPerKm(Period.ALL, today, today).issue)
        val unpriced = Car("Тест", 1_000, listOf(Service("Один", day(-1), 800), Service("Два", day(0), 900)))
            .costPerKm(Period.ALL, today, today)
        assertEquals(100, unpriced.distance)
        assertNull(unpriced.totalCost)
        assertTrue(unpriced.hasUnpricedService)
    }

    @Test fun datedManualReadingsExpandCoverageButCarMileageDoesNot() {
        val car = Car("Тест", 2_000, fuel = listOf(fuel(0, 900)), odometer = listOf(
            OdometerReading(day(-1), 800), OdometerReading(day(0), 1_000)
        ))
        val cost = car.costPerKm(Period.ALL, today, today)
        assertEquals(200, cost.distance)
        assertEquals("0.68", cost.rate(cost.fuelCost)?.toPlainString())
    }

    @Test fun odometerDoesNotDuplicateAndBlocksIncompatibleBackdatedEdits() {
        val saved = Car("Тест", 800).recordOdometer(day(0), 900).recordOdometer(day(0), 900)
        assertEquals(listOf(OdometerReading(day(0), 900)), saved.odometer)
        assertFalse(saved.validFuelOdometer(day(-1), 901, null))
        assertFalse(saved.validServiceOdometer(day(-1), 901))
        assertTrue(saved.validFuelOdometer(day(0), 901, null))
        assertThrows(IllegalArgumentException::class.java) { saved.recordOdometer(day(-1), 1000) }
    }

    @Test fun sameDayProgressUsesSortedPoints() {
        val cost = Car("Тест", 1_000, fuel = listOf(fuel(0, 1_000), fuel(0, 900), fuel(0, 900)))
            .costPerKm(Period.DAY, today, today)
        assertEquals(100, cost.distance)
        assertEquals("4.06", cost.rate(cost.fuelCost)?.toPlainString())
    }

    @Test fun recordsWithDecreasingOdometerAreNotCounted() {
        val cost = Car("Тест", 1_000, fuel = listOf(fuel(-1, 1_000), fuel(0, 950)))
            .costPerKm(Period.ALL, today, today)
        assertEquals(CostMileageIssue.INCONSISTENT, cost.issue)
        assertNull(cost.distance)
    }

    @Test fun shortCoverageIsDisclosedAndFutureRecordsArentUsed() {
        val cost = Car("Тест", 1_000, fuel = listOf(fuel(-3, 900), fuel(-1, 950), fuel(1, 1_000)))
            .costPerKm(Period.MONTH, today, today)
        assertTrue(cost.partialPeriod)
        assertEquals(day(-1), cost.to)
        assertEquals(50, cost.distance)
    }
}
