package io.github.kulikartemtop.autolog

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate

@Composable
private fun <T> FuelChoices(options: List<T>, selected: T?, label: (T) -> String, choose: (T) -> Unit) {
    Row(Modifier.fillMaxWidth().clip(Small).background(Slate).padding(4.dp).selectableGroup()) {
        options.forEach { option ->
            val active = option == selected
            Box(Modifier.weight(1f).clip(Small).background(if (active) Gold else Slate)
                .selectable(active, role = Role.RadioButton, onClick = { choose(option) })
                .heightIn(min = 48.dp).padding(horizontal = 3.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center) {
                Text(label(option), color = if (active) Night else Paper, fontSize = 13.sp,
                    textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
internal fun FuelOverview(
    summary: FuelSummary, forecast: FuelForecast?, period: Period, day: LocalDate, today: LocalDate,
    select: (Period, LocalDate) -> Unit, add: () -> Unit
) {
    var calendar by rememberSaveable { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Title("Топливо", 25)
        Action("Добавить заправку", R.drawable.i_plus, add)
        FuelChoices(listOf(Period.DAY, Period.WEEK, Period.MONTH, Period.ALL), period,
            { if (it == Period.ALL) "Всё" else it.title }) { select(it, today) }
        if (period != Period.ALL) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton({ select(period, period.shift(day, -1)) }) { Glyph(R.drawable.i_back, "Назад", Gold) }
                Row(Modifier.weight(1f).clip(Small).clickable { calendar = true }.heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                    Glyph(R.drawable.i_plan, "Календарь", Gold, 17)
                    Spacer(Modifier.width(6.dp))
                    Text(period.caption(day), color = Paper, fontSize = 14.sp, textAlign = TextAlign.Center)
                }
                IconButton({ select(period, period.shift(day, 1)) }, enabled = period.start(day) < period.start(today)) {
                    Glyph(R.drawable.i_next, "Вперёд")
                }
            }
        }
        Panel {
            Detail("Потрачено на заправки", Gold)
            Title(summary.total.rubles(), 31)
            Detail("Куплено: ${summary.milliliters.litersText()}")
            val average = summary.averageDailyCost(period, day, today)
            if (average == null) Detail("За этот период заправок нет.")
            else if (period != Period.DAY) PriceLine("В среднем за день", average.rubles(), Muted)
        }
        Panel {
            Title("Средний расход", 20)
            val rate = summary.rate
            if (rate == null) {
                Detail("Нужны две заправки до полного бака с разным пробегом. Доливы между ними тоже учитываются.")
            } else {
                Title(rate.per100.consumptionText(), 29)
                Detail("По измеренным отрезкам: ${rate.km} км")
                DriveMode.entries.forEach { mode ->
                    val byMode = summary.rate(mode)
                    PriceLine(mode.label, byMode?.per100?.consumptionText() ?: "—", if (byMode == null) Muted else Gold)
                    if (byMode != null) Detail("Измерено на ${byMode.km} км")
                }
                Detail("Отрезок относится к дате второй полной заправки. Если режим менялся, весь отрезок считается смешанным.")
            }
        }
        Panel {
            Title("Прогноз расходов", 20)
            if (forecast == null) {
                Detail("Нужны записи хотя бы за два разных дня и не менее недели наблюдений.")
            } else {
                Detail("По среднему за последние ${forecast.days} дн. На дни без заправок приходится 0 ₽.")
                PriceLine("В среднем за день", forecast.cost(1).rubles(), Muted)
                PriceLine("На следующие 7 дней", forecast.cost(7).rubles(), Gold)
                PriceLine("На следующие 30 дней", forecast.cost(30).rubles(), Gold)
                Detail("Оценка, если расходы останутся на прежнем уровне.")
            }
        }
    }
    if (calendar) ExpenseCalendar(day, today, { calendar = false }) { select(period, it); calendar = false }
}

@Composable
internal fun FuelRow(fill: FuelFill, interval: FuelInterval?, previousDistance: Int?, edit: () -> Unit) {
    Panel(Modifier.clickable(onClickLabel = "Редактировать заправку", onClick = edit)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Tile(R.drawable.i_fuel)
            Column(Modifier.weight(1f)) {
                Title(fill.milliliters.litersText(), 19)
                Detail("${fill.day.date()} · ${fill.km.distance()}")
            }
            Title(fill.cost.rubles(), 16)
        }
        Detail("${fill.pricePerLiter.rubles()}/л · ${fill.mode.label}" +
            if (fill.full) " · Полный бак" else " · Долив")
        if (interval != null) Detail("От полного бака: ${interval.distance.distance()} · ${(interval.milliliters / 10.0 / interval.distance).consumptionText()}", Sage)
        else if (previousDistance != null && previousDistance > 0) Detail("С прошлой заправки: ${previousDistance.distance()}")
    }
}

@Composable
internal fun FuelEditor(car: Car, index: Int?, today: LocalDate, close: () -> Unit, save: (Car, Long?) -> Unit) {
    val existing = index?.let { car.fuel.getOrNull(it) }
    if (index != null && existing == null) return
    var day by rememberSaveable { mutableLongStateOf(existing?.day ?: today.toEpochDay()) }
    var km by rememberSaveable { mutableStateOf((existing?.km ?: car.km).toString()) }
    var liters by rememberSaveable { mutableStateOf(existing?.milliliters?.litersText()?.removeSuffix(" л").orEmpty()) }
    var cost by rememberSaveable { mutableStateOf(existing?.cost?.inputPrice().orEmpty()) }
    var full by rememberSaveable { mutableStateOf(existing?.full ?: false) }
    var mode by rememberSaveable { mutableStateOf(existing?.mode) }
    var attempted by rememberSaveable { mutableStateOf(false) }
    var remove by rememberSaveable { mutableStateOf(false) }
    val distance = km.trim().toIntOrNull()
    val volume = liters.fuelMilliliters()
    val price = cost.kopecks()?.takeIf { it > 0 }
    val error = when {
        day > today.toEpochDay() -> "Дата заправки не может быть в будущем."
        distance == null || distance < 0 -> "Введи пробег целым числом."
        !car.validFuelOdometer(day, distance, index) -> "Пробег противоречит другой заправке или записи ТО. Проверь дату и одометр."
        volume == null -> "Введи объём топлива от 0,001 до 2 000 л."
        price == null -> "Введи общую стоимость заправки больше 0 ₽."
        mode == null -> "Выбери режим езды."
        else -> null
    }
    Column(Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)
        .padding(bottom = 26.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Title(if (existing == null) "Новая заправка" else "Изменить заправку", 23, Modifier.weight(1f))
            IconButton(close) { Glyph(R.drawable.i_close, "Закрыть", Muted) }
        }
        Detail(car.name, Gold)
        DayField("Дата заправки", day, day) { if (it != null) day = it }
        FuelInput("Одометр, км", km, KeyboardType.Number) { km = it }
        FuelInput("Заправлено, л", liters, KeyboardType.Decimal) { liters = it }
        FuelInput("Общая стоимость, ₽", cost, KeyboardType.Decimal) { cost = it }
        if (volume != null && price != null) {
            Detail("Цена за литр: ${FuelFill(day, 0, volume, price, full, DriveMode.MIXED).pricePerLiter.rubles()}", Gold)
        }
        Row(Modifier.fillMaxWidth().toggleable(full, role = Role.Switch) { full = it }.heightIn(min = 56.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Title("До полного бака", 17)
                Detail("Отметь, если бак действительно полный.")
            }
            Switch(checked = full, onCheckedChange = null)
        }
        Title("Где ездил до этой заправки?", 17)
        FuelChoices(DriveMode.entries, mode, DriveMode::label) { mode = it }
        Detail("Режим относится к пробегу после предыдущей заправки.")
        if (attempted && error != null) Detail(error, Rose)
        Action("Сохранить заправку", R.drawable.i_check) {
            attempted = true
            val chosen = mode
            if (error == null && distance != null && volume != null && price != null && chosen != null) {
                save(car.putFuel(FuelFill(day, distance, volume, price, full, chosen), index), day)
            }
        }
        if (existing != null) OutlinedButton({ remove = true }, Modifier.fillMaxWidth(), border = BorderStroke(1.dp, Line)) {
            Text("Удалить заправку", color = Rose)
        }
    }
    if (remove && index != null) AlertDialog(
        onDismissRequest = { remove = false },
        title = { Text("Удалить заправку?") },
        text = { Text("Расходы и средний расход пересчитаются. Пробег автомобиля не изменится.") },
        confirmButton = { TextButton({ save(car.copy(fuel = car.fuel.filterIndexed { i, _ -> i != index }), null) }) {
            Text("Удалить", color = Rose)
        } },
        dismissButton = { TextButton({ remove = false }) { Text("Отмена") } }
    )
}

@Composable
private fun FuelInput(label: String, value: String, type: KeyboardType, change: (String) -> Unit) {
    OutlinedTextField(value, change, Modifier.fillMaxWidth(), singleLine = true, shape = Small,
        label = { Text(label) }, keyboardOptions = KeyboardOptions(keyboardType = type))
}
