package io.github.kulikartemtop.autolog

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import java.time.LocalDate

@Composable fun ExpenseHeader(s: Statement, period: Period, day: LocalDate, today: LocalDate,
                               select: (Period, LocalDate) -> Unit) {
    var calendar by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Title("Работы и запчасти", 22, Modifier.weight(1f))
            if (s.entries.isNotEmpty()) ExportButton(s)
        }
        Row(Modifier.fillMaxWidth().background(Slate, Small).padding(4.dp)) {
            Period.entries.forEach { option ->
                val selected = option == period
                Box(Modifier.weight(if (option == Period.ALL) 1.28f else 1f).clip(RoundedCornerShape(12.dp))
                    .background(if (selected) Gold else Color.Transparent)
                    .clickable { select(option, today) }.heightIn(min = 44.dp), contentAlignment = Alignment.Center) {
                    Text(option.title, fontSize = 13.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center,
                        color = if (selected) Night else Paper)
                }
            }
        }
        if (period != Period.ALL) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton({ select(period, period.shift(day, -1)) }) { Glyph(R.drawable.i_back, "Назад", Gold) }
                Row(Modifier.weight(1f).clip(Small).clickable { calendar = true }.heightIn(min = 48.dp),
                    horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    Glyph(R.drawable.i_plan, "Календарь", Gold, 18)
                    Spacer(Modifier.width(8.dp))
                    Text(s.period, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                }
                IconButton({ select(period, period.shift(day, 1)) }, enabled = period.start(day) < period.start(today)) {
                    Glyph(R.drawable.i_next, "Вперёд")
                }
            }
            if (period == Period.DAY) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                listOf("Сегодня","Вчера","Позавчера").forEachIndexed { index, label ->
                    val date = today.minusDays(index.toLong())
                    TextButton({ select(Period.DAY, date) }, contentPadding = PaddingValues(horizontal = 6.dp)) {
                        Text(label, color = if (day == date) Gold else Muted, fontSize = 14.sp)
                    }
                }
            }
        }
        Column(Modifier.fillMaxWidth().clip(Corners).background(Brush.linearGradient(listOf(Color(0xFF332C23), Slate)))
            .border(1.dp, Gold.copy(.22f), Corners).padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Detail("Всего за период", Gold)
            Title(s.total.rubles(), if (s.total > 999999999L) 24 else 32)
            Row(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(Line)) {
                if (s.labor > 0) Box(Modifier.weight(s.labor.toFloat()).fillMaxHeight().background(Gold))
                if (s.parts > 0) Box(Modifier.weight(s.parts.toFloat()).fillMaxHeight().background(Sage))
            }
            PriceLine("Работа", s.labor.rubles(), Gold)
            PriceLine("Запчасти", s.parts.rubles(), Sage)
            if (s.missing > 0) {
                HorizontalDivider(color = Line)
                Detail("Есть записи без цены. В итог входят только указанные суммы.")
            }
        }
    }
    if (calendar) ExpenseCalendar(day, today, { calendar = false }) { select(period, it); calendar = false }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun ExpenseCalendar(day: LocalDate, today: LocalDate, close: () -> Unit, choose: (LocalDate) -> Unit) {
    val state = rememberDatePickerState(initialSelectedDateMillis = day.toEpochDay() * 86400000L)
    val selected = state.selectedDateMillis?.let { LocalDate.ofEpochDay(it / 86400000L) }
    DatePickerDialog(onDismissRequest = close, confirmButton = {
        TextButton({ selected?.let(choose) }, enabled = selected != null && selected <= today) { Text("Выбрать") }
    }, dismissButton = { TextButton(close) { Text("Отмена") } }) {
        DatePicker(state, title = null, headline = null, showModeToggle = false, modifier = Modifier.verticalScroll(rememberScrollState()))
    }
}
