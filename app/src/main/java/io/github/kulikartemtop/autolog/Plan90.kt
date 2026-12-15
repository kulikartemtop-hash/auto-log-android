package io.github.kulikartemtop.autolog

import java.time.LocalDate
import kotlinx.serialization.Serializable

@Serializable
enum class PlanExpenseType(val label: String) {
    INSURANCE("Страховка"),
    TIRES("Сезонная замена шин"),
    OTHER("Другая трата")
}

@Serializable
data class PlannedExpense(val type: PlanExpenseType, val day: Long, val estimate: Long? = null, val note: String = "", val done: Boolean = false) {
    init { require(estimate == null || estimate >= 0L) }
}

internal data class Plan90Entry(
    val serviceIndex: Int? = null,
    val expenseIndex: Int? = null,
    val title: String,
    val day: Long?,
    val kmLeft: Int? = null,
    val estimate: Long? = null
) {
    fun inWindow(through: Long) =
        (kmLeft != null && kmLeft <= 0) || (day != null && day <= through)
    fun due(today: Long) = (kmLeft != null && kmLeft <= 0) || (day != null && day <= today)
}

internal data class Plan90(
    val through: Long,
    val upcoming: List<Plan90Entry>,
    val other: List<Plan90Entry>,
    val completed: List<Plan90Entry>
) {
    val total = upcoming.mapNotNull { it.estimate }.takeIf { it.isNotEmpty() }?.sum()
    val withoutEstimate = upcoming.count { it.estimate == null }
}

internal fun Car.plan90(today: LocalDate): Plan90 {
    val start = today.toEpochDay()
    val through = today.plusDays(90).toEpochDay()
    val entries = log.mapIndexedNotNull { i, service ->
        if (service.closed || (service.nextDay == null && service.nextKm == null)) null
        else Plan90Entry(serviceIndex = i, title = service.title, day = service.nextDay,
            kmLeft = service.nextKm?.minus(km), estimate = service.nextEstimate)
    } + plans.mapIndexed { i, expense ->
        Plan90Entry(expenseIndex = i, title = expense.type.label, day = expense.day, estimate = expense.estimate)
    }
    val (completed, active) = entries.partition { entry -> entry.expenseIndex?.let { plans[it].done } == true }
    val (upcoming, other) = active.partition { it.inWindow(through) }
    val order = compareBy<Plan90Entry> { !it.due(start) }.thenBy { it.day ?: Long.MAX_VALUE }
        .thenBy { it.kmLeft ?: Int.MAX_VALUE }
    return Plan90(through, upcoming.sortedWith(order), other.sortedWith(order), completed.sortedByDescending { it.day })
}
