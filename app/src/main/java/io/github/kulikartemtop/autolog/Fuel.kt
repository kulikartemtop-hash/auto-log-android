package io.github.kulikartemtop.autolog

import java.math.BigDecimal
import java.time.LocalDate
import kotlinx.serialization.Serializable
import kotlin.math.roundToLong

@Serializable
enum class DriveMode(val label: String) {
    CITY("Город"), HIGHWAY("Трасса"), MIXED("Смешанный")
}

@Serializable
data class FuelFill(
    val day: Long,
    val km: Int,
    val milliliters: Int,
    val cost: Long,
    val full: Boolean,
    val mode: DriveMode
) {
    init { require(km >= 0 && milliliters in 1..2_000_000 && cost in 1..99_999_999_999L) }
    val pricePerLiter get() = (cost * 1000.0 / milliliters).roundToLong()
}

internal fun String.fuelMilliliters(): Int? {
    val value = trim().replace(',', '.')
    if (!Regex("""[0-9]{1,4}(?:\.[0-9]{1,3})?""").matches(value)) return null
    return BigDecimal(value).movePointRight(3).intValueExact().takeIf { it in 1..2_000_000 }
}

internal fun Int.litersText() = BigDecimal.valueOf(toLong(), 3).stripTrailingZeros().toPlainString().replace('.', ',') + " л"
internal fun Long.litersText() = BigDecimal.valueOf(this, 3).stripTrailingZeros().toPlainString().replace('.', ',') + " л"
internal fun Double.consumptionText() = String.format(java.util.Locale.forLanguageTag("ru-RU"), "%.1f л/100 км", this)

internal data class FuelInterval(val end: FuelFill, val distance: Int, val milliliters: Long, val mode: DriveMode)
internal data class FuelRate(val km: Long, val milliliters: Long) {
    val per100 get() = milliliters / 10.0 / km
}

internal fun List<FuelFill>.chronological() = sortedWith(compareBy<FuelFill> { it.day }.thenBy { it.km })

/** At a full-to-full boundary, the sum of all intervening purchases equals fuel used. */
internal fun List<FuelFill>.fuelIntervals(): List<FuelInterval> = buildList {
    var start: FuelFill? = null
    var ml = 0L
    var mode: DriveMode? = null
    for (fill in chronological()) {
        val begin = start
        if (begin != null) {
            ml += fill.milliliters
            mode = when {
                mode == null -> fill.mode
                mode == fill.mode -> mode
                else -> DriveMode.MIXED
            }
        }
        if (fill.full) {
            if (begin != null && fill.km > begin.km) {
                add(FuelInterval(fill, fill.km - begin.km, ml, requireNotNull(mode)))
            }
            start = fill
            ml = 0
            mode = null
        }
    }
}

internal fun List<FuelInterval>.fuelRate(): FuelRate? = takeIf { it.isNotEmpty() }?.let {
    FuelRate(it.sumOf { entry -> entry.distance.toLong() }, it.sumOf { entry -> entry.milliliters })
}

internal fun Period.includes(anchor: LocalDate, day: Long) = this == Period.ALL ||
    day in start(anchor).toEpochDay() until shift(anchor, 1).toEpochDay()

internal data class FuelSummary(val fills: List<FuelFill>, val intervals: List<FuelInterval>) {
    val total = fills.sumOf { it.cost }
    val milliliters = fills.sumOf { it.milliliters.toLong() }
    val rate = intervals.fuelRate()
    fun rate(mode: DriveMode) = intervals.filter { it.mode == mode }.fuelRate()
}

internal fun FuelSummary.averageDailyCost(period: Period, day: LocalDate, today: LocalDate): Long? {
    if (fills.isEmpty()) return null
    val start = if (period == Period.ALL) fills.minOf { it.day } else period.start(day).toEpochDay()
    val end = if (period == Period.ALL) today.toEpochDay() else
        minOf(today.toEpochDay(), period.shift(day, 1).toEpochDay() - 1)
    if (end < start) return null
    return (total.toDouble() / (end - start + 1)).roundToLong()
}

internal fun List<FuelFill>.fuelSummary(period: Period, day: LocalDate): FuelSummary =
    FuelSummary(chronological().filter { period.includes(day, it.day) }.asReversed(),
        fuelIntervals().filter { period.includes(day, it.end.day) })

internal data class FuelForecast(val days: Long, val perDay: Double) {
    fun cost(days: Int) = (perDay * days).roundToLong()
}

/** At least a week and two separate refueling dates are needed; unused dates count as zero. */
internal fun List<FuelFill>.fuelForecast(today: LocalDate): FuelForecast? {
    val end = today.toEpochDay()
    val eligible = filter { it.day <= end }
    val first = eligible.minOfOrNull { it.day } ?: return null
    val start = maxOf(first, end - 29)
    val days = end - start + 1
    val recent = eligible.filter { it.day >= start }
    if (days < 7L || recent.map { it.day }.distinct().size < 2) return null
    return FuelForecast(days, recent.sumOf { it.cost }.toDouble() / days)
}

internal fun Car.validFuelOdometer(day: Long, km: Int, replacing: Int?) =
    km >= 0 && fuel.withIndex().all { (i, fill) ->
        i == replacing || fill.day == day || if (fill.day < day) fill.km <= km else fill.km >= km
    }

internal fun Car.putFuel(fill: FuelFill, replacing: Int? = null): Car {
    require(validFuelOdometer(fill.day, fill.km, replacing))
    val updated = fuel.toMutableList()
    if (replacing == null) updated.add(fill) else updated[replacing] = fill
    return copy(km = maxOf(km, fill.km), fuel = updated)
}
