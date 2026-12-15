package io.github.kulikartemtop.autolog

import kotlinx.serialization.Serializable
import java.time.LocalDate

@Serializable
data class Service(
    val title: String,
    val day: Long,
    val km: Int,
    val note: String = "",
    val nextDay: Long? = null,
    val nextKm: Int? = null,
    val closed: Boolean = false,
    val bill: Bill = Bill()
) {
    init {
        require(title.isNotBlank() && km >= 0)
        require(nextKm == null || nextKm > km)
        require(nextDay == null || nextDay > day)
    }

    fun canBeCompletedAt(onDay: Long, odometer: Int): Boolean = !closed && (nextDay != null || nextKm != null) && onDay >= day && odometer >= km

    fun status(today: LocalDate, odometer: Int): Status {
        if (closed || nextDay == null && nextKm == null) return Status.NONE
        val days = nextDay?.minus(today.toEpochDay()) ?: Long.MAX_VALUE
        val distance = nextKm?.minus(odometer) ?: Int.MAX_VALUE
        return when {
            days <= 0 || distance <= 0 -> Status.DUE
            days <= 7 || distance <= 500 -> Status.SOON
            else -> Status.PLANNED
        }
    }
}

enum class Status { DUE, SOON, PLANNED, NONE }

@Serializable
data class Car(val name: String, val km: Int, val log: List<Service> = emptyList(),
               val fuel: List<FuelFill> = emptyList()) {
    init {
        require(name.isNotBlank() && km >= 0 && log.all { it.km <= km } && fuel.all { it.km <= km })
    }

    fun add(entry: Service, completes: Int? = null): Car {
        require(completes == null || log.getOrNull(completes)?.canBeCompletedAt(entry.day, entry.km) == true)
        val history = log.mapIndexed { i, item ->
            if (i == completes) item.copy(closed = true) else item
        }
        return copy(km = maxOf(km, entry.km), log = history + entry)
    }
}

fun Car.upcoming(today: LocalDate): List<Int> = log.indices
    .filter { log[it].status(today, km) != Status.NONE }
    .sortedWith(compareBy<Int> { log[it].status(today, km) }
        .thenBy { log[it].nextDay ?: Long.MAX_VALUE }
        .thenBy { log[it].nextKm ?: Int.MAX_VALUE })
