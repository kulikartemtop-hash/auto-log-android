package io.github.kulikartemtop.autolog

import org.junit.Test
import org.junit.Assert.*
import java.time.LocalDate
import kotlinx.serialization.json.Json
import kotlinx.serialization.encodeToString

class MoneyTest {
    private val now = LocalDate.of(2026, 12, 15)
    private val day = now.toEpochDay()
    private val oil = Bill(100000, listOf(Part("Масло", 200000), Part("Фильтр", 50000)))
    private val entry = Service("Замена масла", day, 100000, bill = oil)

    @Test fun previousIsChronological() {
        val old = entry.copy(day = day - 10, km = 90000)
        val car = Car("A", 100000).add(entry).add(old)
        assertEquals(entry, car.lastBill("  замена   МАСЛА ", day, 100000))
        assertEquals(old, car.lastBill("Замена масла", day - 1, 95000))
        assertNull(car.lastBill("Колёса", day, null))
        assertNull(car.lastBill("Замена масла", day - 11, null))
        assertEquals(350000L, entry.bill.total)
        assertEquals(250000L, entry.bill.partsSum)
        assertEquals(car, Json.decodeFromString<Car>(Json.encodeToString(car)))
    }

    @Test fun legacyAndFree() {
        val car = Json.decodeFromString<Car>("""{"name":"A","km":1,"log":[{"title":"ТО","day":20000,"km":1}]}""")
        assertTrue(car.log.first().bill.isEmpty)
        assertFalse(car.log.first().bill.hasPrice)
        assertTrue(Bill(0).hasPrice)
        assertEquals(1, car.statement(Period.ALL, now).missing)
    }

    @Test fun calendarPeriods() {
        val car = Car("A", 100000, listOf(entry, entry.copy(day = day - 1), entry.copy(day = day - 2),
            entry.copy(day = day - 15), entry.copy(day = day - 400)))
        assertEquals(350000L, car.statement(Period.DAY, now.minusDays(2)).total)
        assertEquals(700000L, car.statement(Period.WEEK, now).total)
        assertEquals(1050000L, car.statement(Period.MONTH, now).total)
        assertEquals(1750000L, car.statement(Period.ALL, now).total)
        assertEquals(0L, car.statement(Period.DAY, now.minusDays(7)).total)
        assertEquals(LocalDate.of(2027,1,1), Period.MONTH.shift(now,1))
        assertEquals(LocalDate.of(2026,12,14), Period.WEEK.start(now))
    }

    @Test fun rounding() {
        assertEquals(200005L, "2 000,05".kopecks())
        assertEquals(1L, "0.01".kopecks())
        assertEquals(100L, "1".kopecks())
        listOf("", "-80", "1.111", "2 00", "1e9", "1000000000").forEach { assertNull(it.kopecks()) }
    }
}
