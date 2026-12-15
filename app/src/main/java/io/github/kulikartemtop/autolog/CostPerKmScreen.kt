package io.github.kulikartemtop.autolog

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.math.BigDecimal
import java.time.LocalDate

@Composable
internal fun CostPerKmScreen(car: Car, today: LocalDate, updateMileage: () -> Unit) {
    var period by rememberSaveable { mutableStateOf(Period.ALL) }
    var day by rememberSaveable { mutableLongStateOf(today.toEpochDay()) }
    var calendar by rememberSaveable { mutableStateOf(false) }
    val anchor = LocalDate.ofEpochDay(day)
    val cost = remember(car, period, anchor, today) { car.costPerKm(period, anchor, today) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Title("Цена километра", 25)
        Row(Modifier.fillMaxWidth().clip(Small).background(Slate).padding(4.dp).selectableGroup()) {
            listOf(Period.DAY, Period.WEEK, Period.MONTH, Period.ALL).forEach { option ->
                val selected = option == period
                Box(Modifier.weight(1f).clip(Small).background(if (selected) Gold else Slate)
                    .selectable(selected, role = Role.RadioButton, onClick = {
                        period = option
                        day = today.toEpochDay()
                    }).heightIn(min = 48.dp).padding(horizontal = 3.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center) {
                    Text(if (option == Period.ALL) "Всё" else option.title,
                        fontSize = 13.sp, textAlign = TextAlign.Center, color = if (selected) Night else Paper)
                }
            }
        }
        if (period != Period.ALL) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ day = period.shift(anchor, -1).toEpochDay() }) { Glyph(R.drawable.i_back, "Предыдущий период", Gold) }
            Row(Modifier.weight(1f).clip(Small).clickable(onClickLabel = "Выбрать дату") { calendar = true }
                .heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center) {
                Glyph(R.drawable.i_plan, "Календарь", Gold, 17)
                Spacer(Modifier.width(6.dp))
                Text(period.caption(anchor), color = Paper, fontSize = 14.sp, textAlign = TextAlign.Center)
            }
            IconButton({ day = period.shift(anchor, 1).toEpochDay() }, enabled = period.start(anchor) < period.start(today)) {
                Glyph(R.drawable.i_next, "Следующий период")
            }
        }
        Panel {
            when (cost.issue) {
                CostMileageIssue.MISSING -> {
                    Title("Не хватает пробега", 18)
                    Detail("Нужны два разных показания за этот период. Подойдут заправки, записи о работах или пробег, сохранённый вручную. Старый пробег без даты не учитывается.")
                }
                CostMileageIssue.INCONSISTENT -> Detail("Пробег в записях уменьшается с течением времени. Проверь даты и показания одометра.")
                null -> {
                    Detail("По записям: ${if (cost.from == cost.to) cost.from!!.date() else "${cost.from!!.date()} – ${cost.to!!.date()}"}")
                    Title(cost.distance!!.distance(), 30)
                    if (cost.partialPeriod) Detail("Записи покрывают не весь выбранный период.")
                }
            }
        }
        if (cost.issue == null) {
            Panel {
                PriceLine("Только топливо", cost.rate(cost.fuelCost).rateLabel(), Gold)
                if (cost.fuelCost == null) Detail("За этот отрезок нет записанных заправок.")
                PriceLine("Все записанные расходы", cost.rate(cost.totalCost).rateLabel(), Gold)
                if (cost.hasUnpricedService) Detail("Расходы без указанной цены не входят в расчёт.")
                Detail("Сумма заправок и указанных цен работ и деталей делится на разницу двух показаний одометра. Покупки на границах отрезка включены.")
            }
        }
        TextButton(updateMileage) { Text("Записать текущий пробег") }
    }
    if (calendar) ExpenseCalendar(anchor, today, { calendar = false }) {
        day = it.toEpochDay()
        calendar = false
    }
}

private fun BigDecimal?.rateLabel() = this?.toPlainString()?.replace('.', ',')?.plus(" ₽/км") ?: "—"
