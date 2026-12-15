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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.text.input.*
import androidx.compose.animation.AnimatedVisibility

@Composable private fun Input(label: String, value: String, icon: Int, numeric: Boolean = false,
                              multi: Boolean = false, change: (String) -> Unit) {
    OutlinedTextField(value, change, modifier = Modifier.fillMaxWidth(), shape = Small,
        leadingIcon = { Glyph(icon, color = Muted, size = 20) },
        label = { Text(label) }, singleLine = !multi, maxLines = if (multi) 5 else 1,
        keyboardOptions = KeyboardOptions(keyboardType = if (numeric) KeyboardType.Number else KeyboardType.Text,
            capitalization = KeyboardCapitalization.Sentences, imeAction = if (multi) ImeAction.Default else ImeAction.Done))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun DayField(label: String, day: Long?, initial: Long, optional: Boolean = false, change: (Long?) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().clip(Small).border(1.dp, MaterialTheme.colorScheme.outline, Small)
        .clickable { open = true }.heightIn(min = 56.dp).padding(horizontal = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Glyph(R.drawable.i_plan, color = Muted, size = 20)
        Column(Modifier.weight(1f).padding(vertical = 7.dp)) {
            Detail(label)
            if (day != null) Text(day.date(), color = Paper)
        }
        if (day != null && optional) {
            IconButton({ change(null) }) { Glyph(R.drawable.i_close, "Убрать дату", Muted, 18) }
        } else Glyph(R.drawable.i_next, color = Muted, size = 18)
    }
    if (open) {
        val state = rememberDatePickerState(initialSelectedDateMillis = (day ?: initial) * 86400000L)
        DatePickerDialog(onDismissRequest = { open = false }, confirmButton = {
            TextButton(onClick = { state.selectedDateMillis?.let { change(it / 86400000L) }; open = false }) { Text("Выбрать") }
        }, dismissButton = { TextButton({ open = false }) { Text("Отмена") } }) {
            DatePicker(state, title = null, headline = null, showModeToggle = false, modifier = Modifier.verticalScroll(rememberScrollState()))
        }
    }
}

@Composable fun Editor(form: String, car: Car?, completing: Int?, today: LocalDate,
                       close: () -> Unit, save: (Car) -> Unit) {
    val previous = completing?.let { car?.log?.getOrNull(it) }
    var name by rememberSaveable { mutableStateOf(previous?.title.orEmpty()) }
    var km by rememberSaveable { mutableStateOf(if (form == "car") "" else car?.km?.toString().orEmpty()) }
    var day by rememberSaveable { mutableLongStateOf(today.toEpochDay()) }
    var plan by rememberSaveable { mutableStateOf(false) }
    var nextDay by rememberSaveable { mutableStateOf<Long?>(null) }
    var nextKm by rememberSaveable { mutableStateOf("") }
    var nextEstimate by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }
    var submitted by rememberSaveable { mutableStateOf(false) }
    val draft = rememberDraft()
    var showBill by rememberSaveable { mutableStateOf(false) }
    val distance = km.trim().toIntOrNull()
    val targetKm = if (plan) nextKm.trim().toIntOrNull() else null
    val targetDay = if (plan) nextDay else null
    val targetEstimate = if (plan) nextEstimate.kopecks() else null
    val last = remember(name, day, distance, car) {
        if (form == "service") car?.lastBill(name, day, distance) else null
    }
    val error = when {
        draft.invalid -> "Проверь суммы в разделе расходов"
        form == "car" && name.isBlank() -> "Введи марку и модель"
        form == "service" && name.isBlank() -> "Укажи, что сделали"
        distance == null || distance < 0 -> "Укажи пробег целым числом от нуля"
        form == "km" && distance < requireNotNull(car).km -> "Пробег меньше текущего"
        form == "km" && car?.validManualOdometer(day, distance) == false -> "Пробег противоречит более поздней записи"
        day > today.toEpochDay() -> "Дата работы не может быть в будущем"
        form == "service" && car?.validServiceOdometer(day, distance) == false -> "Пробег противоречит заправке или сохранённому показанию"
        completing != null && previous?.canBeCompletedAt(day, distance) != true -> "Напоминание уже закрыто или дата и пробег раньше исходной работы"
        targetDay != null && targetDay <= day -> "Следующая дата должна быть позже даты работы"
        plan && nextKm.isNotBlank() && (targetKm == null || targetKm <= distance) -> "Показание одометра должно быть больше пробега при обслуживании"
        plan && targetDay == null && targetKm == null -> "Выбери дату или укажи пробег для напоминания"
        plan && nextEstimate.isNotBlank() && targetEstimate == null -> "Проверь сумму оценки в рублях"
        else -> null
    }
    Column(Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState())
        .padding(horizontal = 20.dp).padding(bottom = 26.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Title(when (form) {
                "car" -> "Добавить автомобиль"
                "km" -> "Обновить пробег"
                else -> if (previous == null) "Новая запись" else "Выполненная работа"
            }, 23, Modifier.weight(1f))
            IconButton(close) { Glyph(R.drawable.i_close, "Закрыть", Muted) }
        }
        if (form == "car") Input("Марка и модель", name, R.drawable.i_car) { name = it }
        else Detail(requireNotNull(car).name + "  ·  " + car.km.distance(), Gold)
        if (form == "service") {
            Input("Что сделали", name, symbol(name)) { name = it }
            if (previous == null) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                listOf("Масло" to "Замена масла", "Фильтр" to "Замена фильтра",
                    "Шины" to "Шиномонтаж", "Осмотр" to "Осмотр автомобиля").forEach { (label, task) ->
                    val active = task == name
                    Column(Modifier.weight(1f).clip(Small).background(if (active) Gold.copy(.14f) else Line)
                        .clickable { name = task }.padding(vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Glyph(if (label == "Осмотр") R.drawable.i_search else symbol(task), color = Gold, size = 20)
                        Text(label, fontSize = 12.sp, lineHeight = 16.sp, color = if (active) Gold else Paper,
                            textAlign = TextAlign.Center)
                    }
                }
            }
            if (last != null) LastReceipt(last, draft) {
                draft.fill(last.bill)
                showBill = true
            }
            DayField("Дата работы", day, day) { if (it != null) day = it }
        }
        Input("Пробег, км", km, R.drawable.i_speed, numeric = true) { km = it }
        if (form == "km") Detail("Показание сохранится за ${day.date()} и поможет посчитать цену километра.")
        if (form == "service") {
            Row(Modifier.fillMaxWidth().clip(Small).background(Gold.copy(.08f)).clickable { showBill = !showBill }
                .padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Glyph(R.drawable.i_wallet, color = Gold)
                Column(Modifier.weight(1f)) {
                    Title("Работа и запчасти", 17)
                    val bill = draft.bill()
                    Detail(when {
                        draft.invalid -> "Проверь суммы"
                        bill.hasPrice -> bill.total.rubles()
                        bill.parts.isNotEmpty() -> "Без цены"
                        else -> "Добавить расходы"
                    }, Gold)
                }
                Glyph(if (showBill) R.drawable.i_down else R.drawable.i_next, color = Gold)
            }
            if (showBill) BillFields(draft)
            Input("Заметка о работе", note, R.drawable.i_note, multi = true) { note = it }
            HorizontalDivider(color = Line)
            Row(Modifier.fillMaxWidth().toggleable(plan) { plan = it },
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Title("Напомнить о ТО", 17)
                    Detail("По дате или пробегу")
                }
                Switch(checked = plan, onCheckedChange = null)
            }
            AnimatedVisibility(plan) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    DayField("Следующая дата", nextDay, maxOf(day + 1, today.toEpochDay()), true) { nextDay = it }
                    Input("На пробеге, км", nextKm, R.drawable.i_speed, numeric = true) { nextKm = it }
                    Detail("Если указать оба значения, напоминание сработает по первому из них.")
                    OutlinedTextField(nextEstimate, { nextEstimate = it }, Modifier.fillMaxWidth(), shape = Small,
                        label = { Text("Оценка следующего ТО, ₽") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        supportingText = { Text("Необязательно. Это бюджет, а не фактический расход.") })
                }
            }
        }
        if (submitted && error != null) Detail(error, Rose)
        Action(if (form == "car") "Добавить в гараж" else "Сохранить", R.drawable.i_check) {
            submitted = true
            if (error == null && distance != null) save(when (form) {
                "car" -> Car(name.trim(), distance).recordOdometer(day, distance)
                "km" -> requireNotNull(car).recordOdometer(day, distance)
                else -> requireNotNull(car).add(Service(name.trim(), day, distance, note.trim(), targetDay, targetKm,
                    bill = draft.bill(), nextEstimate = targetEstimate), completing)
            })
        }
    }
}
