package io.github.kulikartemtop.autolog

import java.time.LocalDate
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class Plan90Test {
    private val today = LocalDate.of(2026, 12, 15)
    private val day = today.toEpochDay()

    @Test fun includesOverdueTodayAndDayNinetyButNotDayNinetyOne() {
        val car = Car("Авто", 5000, plans = listOf(
            PlannedExpense(PlanExpenseType.INSURANCE, day + 91, 500L),
            PlannedExpense(PlanExpenseType.INSURANCE, day - 1, 150L),
            PlannedExpense(PlanExpenseType.TIRES, day + 90, 200L),
            PlannedExpense(PlanExpenseType.TIRES, day, 0L)
        ))
        val plan = car.plan90(today)
        assertEquals(day + 90, plan.through)
        assertEquals(listOf(1, 3, 2), plan.upcoming.map { it.expenseIndex })
        assertEquals(listOf(0), plan.other.map { it.expenseIndex })
        assertEquals(350L, plan.total)
        assertEquals(0, plan.withoutEstimate)
    }

    @Test fun considersReachedMileageEvenWhenDueDateIsLater() {
        val car = Car("Авто", 5000, log = listOf(
            Service("По пробегу", day - 100, 4000, nextKm = 5000, nextDay = day + 91, nextEstimate = 100L),
            Service("Ещё рано", day - 100, 4000, nextKm = 5001, nextEstimate = 900L),
            Service("Выполнено", day - 100, 4000, nextKm = 4500, closed = true, nextEstimate = 900L),
            Service("Без напоминания", day - 100, 4000, nextEstimate = 900L),
            Service("По дате", day - 100, 4000, nextDay = day + 20)
        ))
        val plan = car.plan90(today)
        assertEquals(listOf(0, 4), plan.upcoming.map { it.serviceIndex })
        assertEquals(listOf(1), plan.other.map { it.serviceIndex })
        assertEquals(100L, plan.total)
        assertEquals(1, plan.withoutEstimate)
    }

    @Test fun distinguishesUnknownFromZeroAndIgnoresActualBill() {
        val noEstimate = Service("Масло", day - 1, 4000, nextDay = day + 30, bill = Bill(10000L))
        val car = Car("Авто", 5000, listOf(noEstimate))
        assertNull(car.plan90(today).total)
        assertEquals(1, car.plan90(today).withoutEstimate)
        val free = car.copy(log = listOf(noEstimate.copy(nextEstimate = 0)))
        assertEquals(0L, free.plan90(today).total)
        assertEquals(0, free.plan90(today).withoutEstimate)
    }

    @Test fun completedEventsLeaveBudgetAndCanBeReopened() {
        val expense = PlannedExpense(PlanExpenseType.INSURANCE, day - 7, 12345L)
        val car = Car("Авто", 5000, plans = listOf(expense.copy(done = true)))
        val plan = car.plan90(today)
        assertTrue(plan.upcoming.isEmpty())
        assertNull(plan.total)
        assertEquals(0, plan.completed.single().expenseIndex)
        assertEquals(12345L, car.copy(plans = listOf(expense)).plan90(today).total)
    }

    @Test fun readsOldHistoryAndPersistsPlanWithoutAlteration() {
        val previous = Json.decodeFromString<Car>(
            """{"name":"Авто","km":5000,"log":[{"title":"Масло","day":100,"km":3000,"nextDay":200}]}"""
        )
        assertTrue(previous.plans.isEmpty())
        assertNull(previous.log.single().nextEstimate)
        val current = previous.copy(
            log = listOf(previous.log.single().copy(nextEstimate = 123456L)),
            plans = listOf(PlannedExpense(PlanExpenseType.INSURANCE, day, 120000L, "ОСАГО"))
        )
        assertEquals(current, Json.decodeFromString<Car>(Json.encodeToString(current)))
    }
}
