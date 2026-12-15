package io.github.kulikartemtop.autolog

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
internal fun GarageToolsScreen(
    car: Car?,
    backup: () -> Unit,
    reminders: () -> Unit,
    serviceBook: () -> Unit,
    vehicles: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Title("Инструменты гаража", 25)
            Detail("Сохрани историю, настрой напоминания или подготовь отчёт.")
        }
        GarageToolRow("Резервная копия", "Сохранить или восстановить весь гараж", R.drawable.i_save, backup)
        GarageToolRow("Напоминания", "Уведомления о дате и пробеге", R.drawable.i_bell, reminders)
        GarageToolRow("Сервисная книжка", car?.let { "${it.name} · PDF без цен и заметок" }
            ?: "Добавь автомобиль, чтобы создать PDF", R.drawable.i_journal, serviceBook, enabled = car != null)
        if (car != null) GarageToolRow("Мои автомобили", "Выбрать или добавить автомобиль",
            R.drawable.i_car, vehicles)
    }
}

@Composable
private fun GarageToolRow(title: String, description: String, icon: Int, open: () -> Unit, enabled: Boolean = true) {
    Surface(onClick = open, enabled = enabled, modifier = Modifier.fillMaxWidth(), shape = Corners,
        color = Slate, contentColor = if (enabled) Paper else Muted, border = BorderStroke(1.dp, Line)) {
        Row(Modifier.heightIn(min = 70.dp).padding(14.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Tile(icon, if (enabled) Gold else Muted)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (enabled) Title(title, 17) else Detail(title)
                Detail(description)
            }
            if (enabled) Glyph(R.drawable.i_next, color = Gold, size = 18)
        }
    }
}
