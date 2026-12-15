package io.github.kulikartemtop.autolog

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate

internal enum class CostMileageIssue { MISSING, INCONSISTENT }

internal data class CostPerKm(
    val from: Long? = null,
    val to: Long? = null,
    val distance: Int? = null,
    val fuelCost: BigDecimal? = null,
    val serviceCost: BigDecimal? = null,
    val hasUnpricedService: Boolean = false,
    val issue: CostMileageIssue? = null,
    val partialPeriod: Boolean = false
) {
    val totalCost: BigDecimal? get() =
        if (fuelCost == null && serviceCost == null) null
        else (fuelCost ?: BigDecimal.ZERO) + (serviceCost ?: BigDecimal.ZERO)
    fun rate(amount: BigDecimal?): BigDecimal? = distance?.let {
        amount?.movePointLeft(2)?.divide(BigDecimal.valueOf(it.toLong()), 2, RoundingMode.HALF_UP)
    }
}

internal fun Car.costPerKm(period: Period, anchor: LocalDate, today: LocalDate): CostPerKm {
    val firstDay = if (period == Period.ALL) Long.MIN_VALUE else period.start(anchor).toEpochDay()
    val lastDay = if (period == Period.ALL) today.toEpochDay()
        else minOf(today.toEpochDay(), period.shift(anchor, 1).toEpochDay() - 1L)
    val fuelInPeriod = fuel.filter { it.day in firstDay..lastDay }
    val serviceInPeriod = log.filter { it.day in firstDay..lastDay }
    val points = (fuelInPeriod.map { it.day to it.km } + serviceInPeriod.map { it.day to it.km }
        + odometer.filter { it.day in firstDay..lastDay }.map { it.day to it.km })
        .sortedWith(compareBy<Pair<Long, Int>> { it.first }.thenBy { it.second })
    if (points.zipWithNext().any { (a, b) -> b.second < a.second })
        return CostPerKm(issue = CostMileageIssue.INCONSISTENT)
    val start = points.firstOrNull()
    val end = points.lastOrNull()
    if (start == null || end == null || end.second <= start.second)
        return CostPerKm(issue = CostMileageIssue.MISSING)
    val prices = serviceInPeriod.flatMap { listOfNotNull(it.bill.labor) + it.bill.parts.mapNotNull { p -> p.cost } }
    return CostPerKm(
        from = start.first, to = end.first, distance = end.second - start.second,
        fuelCost = fuelInPeriod.takeIf { it.isNotEmpty() }?.fold(BigDecimal.ZERO) { acc, fill -> acc + BigDecimal.valueOf(fill.cost) },
        serviceCost = prices.takeIf { it.isNotEmpty() }?.fold(BigDecimal.ZERO) { acc, price -> acc + BigDecimal.valueOf(price) },
        hasUnpricedService = serviceInPeriod.any { !it.bill.hasPrice || it.bill.parts.any { part -> part.cost == null } },
        partialPeriod = period != Period.ALL && (start.first != firstDay || end.first != lastDay)
    )
}
