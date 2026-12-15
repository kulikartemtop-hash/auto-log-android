package io.github.kulikartemtop.autolog

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.time.LocalDate

@Composable
internal fun Plan90Screen(car: Car, today: LocalDate, change: (Car) -> Unit, completeService: (Int) -> Unit) {
    val plan = remember(car, today) { car.plan90(today) }
    val todayDay = today.toEpochDay()
    var editExpense by rememberSaveable(car.name) { mutableStateOf<Int?>(null) }
    var editService by rememberSaveable(car.name) { mutableStateOf<Int?>(null) }
    var showOther by rememberSaveable(car.name) { mutableStateOf(false) }
    var showCompleted by rememberSaveable(car.name) { mutableStateOf(false) }
    fun setDone(index: Int, done: Boolean) {
        change(car.copy(plans = car.plans.toMutableList().apply { set(index, get(index).copy(done = done)) }))
    }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Panel {
            Benefit(R.drawable.i_plan, "План на 90 дней", "До ${plan.through.date()} включительно")
            HorizontalDivider(color = Line)
            Detail("Отложить по известным оценкам")
            Title(plan.total?.rubles() ?: "Нет оценок", 28)
            if (plan.withoutEstimate != 0) Detail("Без оценки: ${plan.withoutEstimate}. Эти события не входят в сумму.")
            if (plan.upcoming.any { it.due(todayDay) }) Detail("Сумма включает события, срок которых уже наступил.")
        }
        Action("Добавить событие", R.drawable.i_plus) { editExpense = -1 }
        if (plan.upcoming.isEmpty()) Hint(R.drawable.i_bell, "На ближайшие 90 дней пусто",
            "Добавь страховку, замену шин или другую трату. Напоминания о ТО появятся здесь из журнала.")
        (plan.upcoming + (if (showOther) plan.other else emptyList())).forEachIndexed { index, entry ->
            if (index == plan.upcoming.size) Title("Позже или без даты", 18)
            val note = entry.expenseIndex?.let { car.plans[it].note }.orEmpty()
            Panel {
                Benefit(planIcon(car, entry), entry.title, planReason(entry, todayDay))
                if (note.isNotBlank()) Detail(note)
                Detail(entry.estimate?.let { "Оценка: ${it.rubles()}" } ?: "Оценка не указана", Gold)
                if (entry.serviceIndex != null) {
                    TextButton({ editService = entry.serviceIndex }) { Text("Указать оценку") }
                    OutlinedButton({ completeService(entry.serviceIndex) }, modifier = Modifier.fillMaxWidth(),
                        shape = Small) { Text("Отметить выполнение") }
                } else {
                    TextButton({ editExpense = entry.expenseIndex }) { Text("Изменить событие") }
                    entry.expenseIndex?.let { i ->
                        OutlinedButton({ setDone(i, true) }, modifier = Modifier.fillMaxWidth(), shape = Small) {
                            Text("Отметить выполненным")
                        }
                    }
                }
            }
        }
        if (plan.other.isNotEmpty()) {
            TextButton({ showOther = !showOther }) {
                Text(if (showOther) "Скрыть поздние события" else "Позже или без даты (${plan.other.size})")
            }
            if (!showOther) Detail("События с более поздней датой или только с будущим порогом пробега не включены в сумму.")
        }
        if (plan.completed.isNotEmpty()) {
            TextButton({ showCompleted = !showCompleted }) {
                Text(if (showCompleted) "Скрыть выполненные" else "Выполненные (${plan.completed.size})")
            }
            if (showCompleted) plan.completed.forEach { entry ->
                val i = checkNotNull(entry.expenseIndex)
                Panel {
                    Benefit(planIcon(car, entry), entry.title, "Выполнено · дата по плану: ${entry.day?.date().orEmpty()}")
                    if (car.plans[i].note.isNotBlank()) Detail(car.plans[i].note)
                    TextButton({ setDone(i, false) }) { Text("Вернуть в план") }
                    TextButton({ editExpense = i }) { Text("Изменить событие") }
                }
            }
        }
    }
    editExpense?.let { index ->
        val existing = car.plans.getOrNull(index)
        if (index < 0 || existing != null) key(index) {
            PlanExpenseEditor(existing, todayDay, dismiss = { editExpense = null },
                save = { expense ->
                    change(car.copy(plans = if (index < 0) car.plans + expense
                        else car.plans.toMutableList().apply { set(index, expense) }))
                    editExpense = null
                },
                remove = if (index < 0) null else ({
                    change(car.copy(plans = car.plans.filterIndexed { i, _ -> i != index }))
                    editExpense = null
                }))
        }
    }
    editService?.let { index ->
        car.log.getOrNull(index)?.let { service ->
            key(index) {
                var price by rememberSaveable { mutableStateOf(service.nextEstimate?.inputPrice().orEmpty()) }
                val estimate = price.kopecks()
                val valid = price.isBlank() || estimate != null
                AlertDialog(onDismissRequest = { editService = null }, title = { Text("Оценка: ${service.title}") },
                    text = { PlanPriceField(price, valid) { price = it } },
                    confirmButton = { TextButton(enabled = valid, onClick = {
                        change(car.copy(log = car.log.toMutableList().apply { set(index, service.copy(nextEstimate = estimate)) }))
                        editService = null
                    }) { Text("Сохранить") } },
                    dismissButton = { TextButton({ editService = null }) { Text("Отмена") } })
            }
        }
    }
}

private fun planIcon(car: Car, entry: Plan90Entry): Int = when (entry.expenseIndex?.let { car.plans[it].type }) {
    PlanExpenseType.INSURANCE -> R.drawable.i_note
    PlanExpenseType.TIRES -> R.drawable.i_wheel
    PlanExpenseType.OTHER -> R.drawable.i_wallet
    null -> symbol(entry.title)
}

private fun planReason(entry: Plan90Entry, today: Long): String {
    val day = entry.day
    return listOfNotNull(day?.let {
        when {
            it < today -> "Просрочено · ${it.date()}"
            it == today -> "Сегодня · ${it.date()}"
            else -> it.date()
        }
    }, entry.kmLeft?.let {
        when {
            it < 0 -> "сверх срока ${(-it).distance()}"
            it == 0 -> "достигнут срок по пробегу"
            else -> "ещё ${it.distance()}"
        }
    }).joinToString(" · ")
}

@Composable
private fun PlanPriceField(price: String, valid: Boolean, change: (String) -> Unit) {
    OutlinedTextField(price, change, Modifier.fillMaxWidth(), shape = Small,
        label = { Text("Оценка, ₽") }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        isError = !valid, supportingText = {
            Text(if (valid) "Оставь пустым, если цена пока неизвестна."
                else "Укажи сумму в рублях, например 2500,50.")
        })
}

@Composable
private fun PlanExpenseEditor(entry: PlannedExpense?, today: Long, dismiss: () -> Unit,
                              save: (PlannedExpense) -> Unit, remove: (() -> Unit)?) {
    var type by rememberSaveable { mutableStateOf(entry?.type ?: PlanExpenseType.INSURANCE) }
    var day by rememberSaveable { mutableLongStateOf(entry?.day ?: today) }
    var price by rememberSaveable { mutableStateOf(entry?.estimate?.inputPrice().orEmpty()) }
    var note by rememberSaveable { mutableStateOf(entry?.note.orEmpty()) }
    var removing by rememberSaveable { mutableStateOf(false) }
    val estimate = price.kopecks()
    val valid = price.isBlank() || estimate != null
    if (removing && remove != null) {
        AlertDialog(onDismissRequest = { removing = false }, title = { Text("Удалить событие?") },
            text = { Text("Оно исчезнет из плана. История работ и заправок не изменится.") },
            confirmButton = { TextButton(remove) { Text("Удалить") } },
            dismissButton = { TextButton({ removing = false }) { Text("Назад") } })
        return
    }
    AlertDialog(onDismissRequest = dismiss, title = { Text(if (entry == null) "Новое событие" else "Изменить событие") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PlanExpenseType.entries.forEach { option ->
                    FilterChip(selected = type == option, onClick = { type = option }, label = { Text(option.label) })
                }
                DayField("Когда", day, day) { if (it != null) day = it }
                PlanPriceField(price, valid) { price = it }
                OutlinedTextField(note, { note = it }, Modifier.fillMaxWidth(), shape = Small,
                    label = { Text("Заметка") }, minLines = 1, maxLines = 3)
                if (remove != null) TextButton({ removing = true }, Modifier.align(Alignment.Start)) {
                    Text("Удалить событие", color = Rose)
                }
            }
        }, confirmButton = {
            TextButton(enabled = valid, onClick = { save(PlannedExpense(type, day, estimate, note.trim(), entry?.done ?: false)) }) {
                Text("Сохранить")
            }
        }, dismissButton = { TextButton(dismiss) { Text("Отмена") } })
}
