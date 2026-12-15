package io.github.kulikartemtop.autolog

import android.os.Bundle
import androidx.activity.viewModels
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.util.Locale

val ink = Color(0xFF112C39)
val mint = Color(0xFF87EBBF)
val teal = Color(0xFF006852)
private val dateFormat = DateTimeFormatter.ofPattern("dd.MM.uuuu").withResolverStyle(ResolverStyle.STRICT)
private fun Long.date() = LocalDate.ofEpochDay(this).format(dateFormat)
private fun Int.distance() = "%,d км".format(Locale.forLanguageTag("ru-RU"), this)

class MainActivity : ComponentActivity() {
    private val updates by viewModels<Updates>()

    override fun onResume() {
        super.onResume()
        updates.resume()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val prefs = getSharedPreferences("journal", MODE_PRIVATE)
        val saved = runCatching { Json.decodeFromString<List<Car>>(prefs.getString("cars", null) ?: "[]") }
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(primary = teal, onSurface = ink,
                surface = Color.White, background = Color(0xFFF2F6F5), onBackground = ink)) {
                if (saved.isFailure) {
                    Text("Не удалось прочитать журнал. Данные сохранены без изменений.",
                        Modifier.safeDrawingPadding().padding(24.dp))
                } else {
                    Journal(saved.getOrThrow(), updates) { cars ->
                        prefs.edit().putString("cars", Json.encodeToString(cars)).apply()
                    }
                }
            }
        }
    }
}

@Composable
private fun Journal(initial: List<Car>, updates: Updates, save: (List<Car>) -> Unit) {
    var cars by remember { mutableStateOf(initial) }
    var selected by rememberSaveable { mutableIntStateOf(0) }
    var form by rememberSaveable { mutableStateOf("") }
    var completing by rememberSaveable { mutableStateOf<Int?>(null) }
    var today by remember { mutableStateOf(LocalDate.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            today = LocalDate.now()
            delay(60_000)
        }
    }
    val car = cars.getOrNull(selected)
    fun close() { form = ""; completing = null }
    fun update(next: Car) {
        if (form == "car") {
            cars = cars + next
            selected = cars.lastIndex
        } else {
            cars = cars.toMutableList().apply { set(selected, next) }
        }
        save(cars)
        close()
    }
    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        val scroll = androidx.compose.foundation.lazy.rememberLazyListState()
        LaunchedEffect(selected) { scroll.scrollToItem(0) }
        LazyColumn(Modifier.safeDrawingPadding(), state = scroll, contentPadding = PaddingValues(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Автожурнал", Modifier.weight(1f), fontSize = 25.sp, fontWeight = FontWeight.Bold)
                    if (car != null) TextButton(onClick = { form = "car" }) { Text("+ Авто") }
                }
            }
            item { UpdateStatus(updates) }
            if (car == null) {
                item {
                    Surface(color = ink, shape = RoundedCornerShape(24.dp)) {
                        Column(Modifier.fillMaxWidth().padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            Text("Мой гараж", color = mint, fontSize = 26.sp)
                            Text("Добавь автомобиль, чтобы записывать работы и видеть, когда пора на следующее ТО.",
                                color = Color.White)
                            Button(onClick = { form = "car" }, colors = ButtonDefaults.buttonColors(mint, ink)) {
                                Text("Добавить автомобиль")
                            }
                        }
                    }
                }
            } else {
                if (cars.size > 1) item {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        cars.forEachIndexed { index, vehicle ->
                            FilterChip(selected == index, onClick = { selected = index }, label = { Text(vehicle.name) })
                        }
                    }
                }
                item {
                    Surface(color = ink, shape = RoundedCornerShape(24.dp)) {
                        Column(Modifier.fillMaxWidth().padding(22.dp)) {
                            Text(car.name, color = mint, fontSize = 18.sp)
                            Text(car.km.distance(), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 34.sp,
                                modifier = Modifier.padding(vertical = 10.dp))
                            Button(onClick = { form = "km" }, colors = ButtonDefaults.buttonColors(mint, ink)) {
                                Text("Обновить пробег")
                            }
                        }
                    }
                }
                item {
                    Button(onClick = { form = "service" }, modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp)) {
                        Text("+ Записать обслуживание")
                    }
                }
                val upcoming = car.log.indices.filter { car.log[it].status(today, car.km) != Status.NONE }
                    .sortedBy { car.log[it].status(today, car.km) }
                item { Heading("Напоминания") }
                if (upcoming.isEmpty()) item { Text("При записи работы укажи дату или пробег следующего ТО.") }
                items(upcoming) { index ->
                    val entry = car.log[index]
                    val (label, color) = when (entry.status(today, car.km)) {
                        Status.DUE -> "Пора обслужить" to Color(0xFFAC3527)
                        Status.SOON -> "Скоро" to Color(0xFF925100)
                        else -> "В плане" to teal
                    }
                    Panel {
                        Text(label, color = color, fontWeight = FontWeight.Bold)
                        Text(entry.title, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
                        Text(listOfNotNull(entry.nextDay?.date(), entry.nextKm?.distance()).joinToString(" или "))
                        TextButton(onClick = { completing = index; form = "service" }) { Text("Отметить выполнение") }
                    }
                }
                item { Heading("История работ") }
                if (car.log.isEmpty()) item { Text("Здесь появятся записи по этому автомобилю.") }
                items(car.log.asReversed().sortedByDescending { it.day }) { entry ->
                    Panel {
                        Text(entry.title, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                        Text(entry.day.date() + "  ·  " + entry.km.distance(), color = teal)
                        if (entry.note.isNotBlank()) Text(entry.note)
                    }
                }
            }
        }
    }
    if (form.isNotEmpty()) {
        Editor(form, car, completing, today, { close() }, { update(it) })
    }
}

@Composable private fun Heading(title: String) {
    Text(title, Modifier.padding(top = 8.dp), fontSize = 20.sp, fontWeight = FontWeight.Bold)
}

@Composable private fun Panel(content: @Composable ColumnScope.() -> Unit) {
    Surface(shape = RoundedCornerShape(18.dp), color = Color.White) {
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp), content = content)
    }
}

@Composable
private fun Field(label: String, value: String, numeric: Boolean = false, change: (String) -> Unit) {
    OutlinedTextField(value, change, shape = RoundedCornerShape(16.dp), label = { Text(label) }, modifier = Modifier.fillMaxWidth(),
        singleLine = true, keyboardOptions = KeyboardOptions(
            keyboardType = if (numeric) KeyboardType.Number else KeyboardType.Text
        ))
}

private fun String.parseDay() = runCatching { LocalDate.parse(trim(), dateFormat).toEpochDay() }.getOrNull()
private fun String.parseKm() = trim().toIntOrNull()?.takeIf { it >= 0 }

@Composable
private fun Editor(form: String, car: Car?, completing: Int?, today: LocalDate,
                   close: () -> Unit, save: (Car) -> Unit) {
    val previous = completing?.let { car?.log?.getOrNull(it) }
    var name by rememberSaveable { mutableStateOf(previous?.title.orEmpty()) }
    var km by rememberSaveable { mutableStateOf(if (form == "car") "" else car?.km?.toString().orEmpty()) }
    var date by rememberSaveable { mutableStateOf(today.format(dateFormat)) }
    var nextDate by rememberSaveable { mutableStateOf("") }
    var nextKm by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }
    val distance = km.parseKm()
    val day = date.parseDay()
    val targetDay = nextDate.parseDay()
    val targetKm = nextKm.parseKm()
    val error = when {
        form != "km" && name.isBlank() -> "Введи название"
        distance == null -> "Укажи пробег целым числом"
        form == "km" && distance < requireNotNull(car).km -> "Пробег меньше текущего"
        day == null || day > today.toEpochDay() -> "Введи дату работы не позднее сегодняшней"
        previous != null && (previous.km > distance || previous.day > day) -> "Проверь дату и пробег предыдущей работы"
        nextDate.isNotBlank() && (targetDay == null || targetDay <= day) -> "Следующая дата должна быть позже даты работы"
        nextKm.isNotBlank() && (targetKm == null || targetKm <= distance) -> "Следующий пробег должен быть больше пробега при обслуживании"
        else -> null
    }
    JournalDialog(
        onDismissRequest = close,
        title = { Text(when (form) {
            "car" -> "Новое авто"
            "km" -> "Текущий пробег"
            else -> "Запись о работе"
        }) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (form == "car") Field("Марка и модель", name) { name = it }
                if (form == "service") {
                    Field("Что сделали", name) { name = it }
                    Field("Дата, дд.мм.гггг", date) { date = it }
                }
                Field("Пробег, км", km, true) { km = it }
                if (form == "service") {
                    Field("Заметка о состоянии", note) { note = it }
                    Text("Следующее ТО", fontWeight = FontWeight.Bold)
                    Text("Можно указать одно условие, оба или оставить поля пустыми.")
                    Field("Дата, дд.мм.гггг", nextDate) { nextDate = it }
                    Field("Показание одометра, км", nextKm, true) { nextKm = it }
                }
                if (error != null) Text(error, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            Button(enabled = error == null, onClick = {
                val value = requireNotNull(distance)
                save(when (form) {
                    "car" -> Car(name.trim(), value)
                    "km" -> requireNotNull(car).copy(km = value)
                    else -> requireNotNull(car).add(
                        Service(name.trim(), requireNotNull(day), value, note.trim(), targetDay, targetKm), completing
                    )
                })
            }) { Text("Сохранить") }
        },
        dismissButton = { TextButton(onClick = close) { Text("Отмена") } }
    )
}
