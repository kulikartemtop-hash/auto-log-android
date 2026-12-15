package io.github.kulikartemtop.autolog

import java.math.BigDecimal
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.serialization.Serializable

// Store integer kopecks. A blank price is distinct from a free job.
@Serializable
data class Part(val name: String, val cost: Long? = null)

@Serializable
data class Bill(val labor: Long? = null, val parts: List<Part> = emptyList()) {
    val hasPrice get() = labor != null || parts.any { it.cost != null }
    val partsSum get() = parts.sumOf { it.cost ?: 0L }
    val total get() = (labor ?: 0L) + partsSum
    val isEmpty get() = labor == null && parts.isEmpty()
}

fun String.kopecks(): Long? {
    val amount = trim().replace(',', '.')
    if (!Regex("""(?:[0-9]{1,9}|[0-9]{1,3}(?:[ \u00a0\u202f][0-9]{3}){1,2})(?:\.[0-9]{1,2})?""").matches(amount)) return null
    return BigDecimal(amount.filter { it.isDigit() || it == '.' }).movePointRight(2).longValueExact()
}

fun Long.inputPrice(): String = BigDecimal.valueOf(this, 2).stripTrailingZeros().toPlainString().replace('.', ',')
fun Long.rubles(): String {
    val digits = (this / 100).toString().reversed().chunked(3).joinToString("\u00a0").reversed()
    val cents = this % 100
    return digits + (if (cents == 0L) "" else "," + cents.toString().padStart(2, '0')) + "\u00a0₽"
}

private fun String.taskKey() = lowercase().replace('ё','е').trim().replace(Regex("\\s+"), " ")

fun Car.lastBill(title: String, day: Long, km: Int?): Service? {
    val key = title.taskKey()
    if (key.isEmpty()) return null
    return log.asReversed().asSequence().filter {
        it.title.taskKey() == key && it.day <= day && (it.day < day || km == null || it.km <= km) && !it.bill.isEmpty
    }.maxWithOrNull(compareBy<Service> { it.day }.thenBy { it.km })
}

enum class Period(val title: String) {
    ALL("Всё время"), MONTH("Месяц"), WEEK("Неделя"), DAY("День");

    fun start(day: LocalDate): LocalDate = when (this) {
        MONTH -> day.withDayOfMonth(1)
        WEEK -> day.minusDays(day.dayOfWeek.value - 1L)
        else -> day
    }
    fun shift(day: LocalDate, by: Long): LocalDate = when (this) {
        MONTH -> start(day).plusMonths(by)
        WEEK -> start(day).plusWeeks(by)
        DAY -> day.plusDays(by)
        ALL -> day
    }
    fun caption(day: LocalDate): String {
        val ru = Locale.forLanguageTag("ru-RU")
        return when (this) {
            ALL -> "Всё время"
            MONTH -> day.format(DateTimeFormatter.ofPattern("LLLL yyyy", ru)).replaceFirstChar { it.uppercase() }
            WEEK -> start(day).format(DateTimeFormatter.ofPattern("d MMM", ru)) + " — " + start(day).plusDays(6).toEpochDay().date()
            DAY -> day.toEpochDay().date()
        }
    }
}

data class Statement(val car: String, val period: String, val entries: List<Service>) {
    val labor = entries.sumOf { it.bill.labor ?: 0L }
    val parts = entries.sumOf { it.bill.partsSum }
    val total = labor + parts
    val missing = entries.count { !it.bill.hasPrice || it.bill.parts.any { part -> part.cost == null } }
}

fun Car.statement(period: Period, day: LocalDate): Statement {
    val start = period.start(day).toEpochDay()
    val endExclusive = period.shift(day, 1).toEpochDay()
    return Statement(name, period.caption(day), log.asReversed().filter {
        period == Period.ALL || it.day in start until endExclusive
    }.sortedByDescending { it.day })
}
