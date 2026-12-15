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

@Composable fun Welcome(add: () -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Spacer(Modifier.height(6.dp))
        Artwork()
        Title("Твой гараж", 32)
        Detail("Добавь первый автомобиль, чтобы вести историю работ и вовремя планировать обслуживание.")
        Action("Добавить автомобиль", R.drawable.i_plus, add)
        Panel {
            Benefit(R.drawable.i_journal, "История обслуживания", "Работы, пробег и заметки в одном месте")
            HorizontalDivider(color = Line)
            Benefit(R.drawable.i_plan, "План ТО", "Напоминания по дате и пробегу")
        }
    }
}

@Composable fun Benefit(icon: Int, title: String, subtitle: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Tile(icon)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Title(title, 16)
            Detail(subtitle)
        }
    }
}

@Composable fun Hint(icon: Int, title: String, subtitle: String) {
    Panel { Benefit(icon, title, subtitle) }
}

@Composable fun Section(title: String, more: Boolean, open: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 3.dp).heightIn(min = 40.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Title(title, 20, Modifier.weight(1f))
        if (more) TextButton(open, contentPadding = PaddingValues(horizontal = 4.dp)) {
            Text("Все")
            Glyph(R.drawable.i_next, size = 16)
        }
    }
}

@Composable fun History(entry: Service, edit: () -> Unit) {
    Panel {
        Benefit(symbol(entry.title), entry.title, entry.day.date() + "  ·  " + entry.km.distance())
        if (!entry.bill.isEmpty) Breakdown(entry.bill)
        if (entry.note.isNotBlank()) {
            HorizontalDivider(color = Line)
            Detail(entry.note, Paper)
        }
        TextButton(edit, contentPadding = PaddingValues(horizontal = 4.dp)) {
            Glyph(if (entry.bill.isEmpty) R.drawable.i_plus else R.drawable.i_edit, size = 17)
            Spacer(Modifier.width(6.dp))
            Text(if (entry.bill.isEmpty) "Добавить расходы" else "Изменить расходы")
        }
    }
}

@Composable fun Reminder(entry: Service, today: LocalDate, km: Int, complete: () -> Unit) {
    val (label, accent) = when (entry.status(today, km)) {
        Status.DUE -> "Пора на ТО" to Rose
        Status.SOON -> "Скоро" to Gold
        else -> "В плане" to Sage
    }
    val left = entry.nextKm?.minus(km)
    val days = entry.nextDay?.minus(today.toEpochDay())
    val progress = maxOf(
        entry.nextKm?.let { (km - entry.km).toFloat() / (it - entry.km) } ?: 0f,
        entry.nextDay?.let { (today.toEpochDay() - entry.day).toFloat() / (it - entry.day) } ?: 0f
    ).coerceIn(0f, 1f)
    Panel {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Tile(symbol(entry.title), accent)
            Column(Modifier.weight(1f)) {
                Detail(label, accent)
                Title(entry.title, 17)
            }
        }
        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().height(5.dp)
            .clip(CircleShape), color = accent, trackColor = Line, drawStopIndicator = {})
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (left != null) Metric(R.drawable.i_speed, entry.nextKm!!.distance(), when {
                left == 0 -> "Пора"
                left < 0 -> "Сверх срока " + (-left).distance()
                else -> "Ещё " + left.distance()
            }, accent)
            if (days != null) Metric(R.drawable.i_plan, entry.nextDay!!.date(), when {
                days == 0L -> "Сегодня"
                days == 1L -> "Завтра"
                days < 0 -> "Просрочено на " + (-days) + " дн."
                else -> "Через " + days + " дн."
            }, accent)
        }
        OutlinedButton(complete, Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = Small,
            border = BorderStroke(1.dp, Color(0xFF464548))) {
            Glyph(R.drawable.i_check, size = 18)
            Spacer(Modifier.width(7.dp))
            Text("Отметить выполнение")
        }
    }
}

@Composable private fun Metric(icon: Int, target: String, left: String, accent: Color) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        Glyph(icon, color = Muted, size = 16)
        Detail(target, mod = Modifier.weight(1f))
        Text(left, fontSize = 14.sp, color = accent, textAlign = TextAlign.End,
            modifier = Modifier.weight(1.15f), lineHeight = 19.sp)
    }
}

@Composable fun AddSection(title: String, add: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Title(title, 21, Modifier.weight(1f))
        Button(add, shape = Small, contentPadding = PaddingValues(horizontal = 13.dp, vertical = 10.dp)) {
            Glyph(R.drawable.i_plus, size = 18)
            Spacer(Modifier.width(5.dp))
            Text("Новая запись")
        }
    }
}
