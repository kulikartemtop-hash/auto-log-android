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
import android.os.Bundle
import androidx.activity.*
import androidx.activity.compose.*
import androidx.compose.foundation.lazy.*
import androidx.compose.animation.*
import kotlinx.coroutines.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class MainActivity : ComponentActivity() {
    private val updates by viewModels<Updates>()
    override fun onResume() {
        super.onResume()
        updates.resume()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        val prefs = getSharedPreferences("journal", MODE_PRIVATE)
        val saved = runCatching { Json.decodeFromString<List<Car>>(prefs.getString("cars", null) ?: "[]") }
        setContent {
            AutoTheme {
                if (saved.isFailure) {
                    Text("Не удалось прочитать журнал. Данные сохранены без изменений.",
                        Modifier.safeDrawingPadding().padding(24.dp), color = Paper)
                } else {
                    Journal(saved.getOrThrow(), updates, prefs.getInt("current", 0)) { cars, selected ->
                        prefs.edit().putString("cars", Json.encodeToString(cars)).putInt("current", selected).apply()
                    }
                }
            }
        }
    }
}

private val sections = listOf("Гараж" to R.drawable.i_garage, "План ТО" to R.drawable.i_plan, "Журнал" to R.drawable.i_journal, "Расходы" to R.drawable.i_wallet, "Топливо" to R.drawable.i_fuel)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Journal(initial: List<Car>, updates: Updates?, current: Int = 0, save: (List<Car>, Int) -> Unit) {
    var cars by remember { mutableStateOf(initial) }
    var selected by rememberSaveable { mutableIntStateOf(if (current in initial.indices) current else 0) }
    var form by rememberSaveable { mutableStateOf("") }
    var completing by rememberSaveable { mutableStateOf<Int?>(null) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var insight by rememberSaveable { mutableStateOf("") }
    var search by rememberSaveable(selected) { mutableStateOf("") }
    var today by remember { mutableStateOf(LocalDate.now()) }
    val snack = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        while (true) {
            today = LocalDate.now()
            delay(60_000)
        }
    }
    val car = cars.getOrNull(selected)
    val scroll = rememberLazyListState()
    var period by rememberSaveable(selected) { mutableStateOf(Period.ALL) }
    var anchor by rememberSaveable(selected) { mutableStateOf<Long?>(null) }
    val chosen = anchor?.let { LocalDate.ofEpochDay(it) } ?: today
    var fuelPeriod by rememberSaveable(selected) { mutableStateOf(Period.MONTH) }
    var fuelAnchor by rememberSaveable(selected) { mutableStateOf<Long?>(null) }
    var editingFuel by rememberSaveable { mutableStateOf<Int?>(null) }
    val fuelDay = fuelAnchor?.let(LocalDate::ofEpochDay) ?: today
    val summary = remember(car, fuelPeriod, fuelDay) { car?.fuel?.fuelSummary(fuelPeriod, fuelDay) }
    val forecast = remember(car, today) { car?.fuel?.fuelForecast(today) }
    val orderedFuel = remember(car) {
        val fills = car?.fuel.orEmpty()
        fills.indices.sortedWith(compareBy<Int> { fills[it].day }.thenBy { fills[it].km })
    }
    val intervalByFill = remember(car) {
        java.util.IdentityHashMap<FuelFill, FuelInterval>().apply {
            car?.fuel.orEmpty().fuelIntervals().forEach { put(it.end, it) }
        }
    }
    val kmByIndex = remember(orderedFuel, car) {
        val fills = car?.fuel.orEmpty()
        orderedFuel.zipWithNext().associate { (prev, next) -> next to (fills[next].km - fills[prev].km) }
    }
    val statement = remember(car, period, chosen) { car?.statement(period, chosen) }
    fun close() { form = ""; completing = null; editingFuel = null }
    fun home() {
        tab = 0
        insight = ""
        search = ""
        close()
        scope.launch { scroll.scrollToItem(0) }
    }
    fun update(next: Car) {
        val stayOnInsight = (insight == "plan" && form == "service") || (insight == "cost" && form == "km")
        val message = when (form) {
            "car" -> "Автомобиль добавлен"
            "km" -> "Пробег обновлён"
            else -> "Запись сохранена"
        }
        if (form == "car") {
            cars = cars + next
            selected = cars.lastIndex
        } else {
            cars = cars.toMutableList().apply { set(selected, next) }
        }
        save(cars, selected)
        if (stayOnInsight) close() else home()
        scope.launch { snack.currentSnackbarData?.dismiss(); snack.showSnackbar(message) }
    }
    LaunchedEffect(tab, selected, insight) { scroll.scrollToItem(0) }
    BackHandler((tab != 0 || insight.isNotEmpty()) && form.isEmpty()) {
        if (insight.isNotEmpty()) insight = "" else home()
    }
    val upcoming = remember(car, today) { car?.upcoming(today).orEmpty() }
    val history = remember(car, search) {
        car?.log.orEmpty().asReversed().filter {
            it.title.contains(search.trim(), true) || it.note.contains(search.trim(), true) || it.bill.parts.any { part -> part.name.contains(search.trim(), true) }
        }.sortedByDescending { it.day }
    }
    Box(Modifier.fillMaxSize().background(Night).safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
        Scaffold(modifier = Modifier.widthIn(max = 620.dp).fillMaxSize(), containerColor = Night,
            snackbarHost = { SnackbarHost(snack) },
            bottomBar = {
                if (car != null) {
                    Column {
                        HorizontalDivider(color = Line)
                        NavigationBar(containerColor = Color(0xFF131417), windowInsets = WindowInsets(0)) {
                            sections.forEachIndexed { index, item ->
                                NavigationBarItem(selected = tab == index,
                                    onClick = { insight = ""; tab = index; scope.launch { scroll.scrollToItem(0) } },
                                    icon = { Glyph(item.second, size = 23) },
                                    label = { Text(item.first, fontSize = 12.sp, fontWeight = FontWeight.Medium) },
                                    colors = NavigationBarItemDefaults.colors(selectedIconColor = Gold,
                                        selectedTextColor = Gold, indicatorColor = Gold.copy(alpha = .11f),
                                        unselectedTextColor = Muted, unselectedIconColor = Muted))
                            }
                        }
                    }
                }
            }) { inset ->
            LazyColumn(Modifier.fillMaxSize().padding(inset), state = scroll,
                contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 6.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        if (insight.isNotEmpty()) IconButton({ insight = "" }) {
                            Glyph(R.drawable.i_back, "Назад", Gold)
                        } else {
                            Glyph(R.drawable.mark, color = Gold, size = 29)
                            Spacer(Modifier.width(9.dp))
                        }
                        Title("Автожурнал", 21, Modifier.weight(1f))
                        if (updates != null) UpdateButton(updates)
                        else IconButton({}) { Glyph(R.drawable.i_update, "Обновления", Muted) }
                        if (car != null) IconButton({ form = "garage" }) {
                            Glyph(R.drawable.i_car, "Мои автомобили", Gold)
                        }
                    }
                }
                if (car == null) {
                    item { Welcome { form = "car" } }
                } else {
                    item {
                        Row(Modifier.fillMaxWidth().clip(Small).clickable { form = "garage" }
                            .heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                            Title(car.name, if (tab == 0 && insight.isEmpty()) 27 else 19, Modifier.weight(1f, fill = false))
                            Spacer(Modifier.width(8.dp))
                            Glyph(R.drawable.i_down, "Выбрать автомобиль", Gold, 19)
                        }
                        if (tab == 0 && insight.isEmpty()) {
                            CarPicture(selected)
                            Row(Modifier.fillMaxWidth().clip(Small).clickable { form = "km" }.padding(vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Glyph(R.drawable.i_speed, color = Muted, size = 17)
                                        Spacer(Modifier.width(6.dp))
                                        Detail("Пробег")
                                    }
                                    Title(car.km.distance(), if (car.km >= 1000000) 24 else 30)
                                }
                                OutlinedButton({ form = "km" }, border = BorderStroke(1.dp, Line), shape = Small,
                                    contentPadding = PaddingValues(12.dp)) {
                                    Glyph(R.drawable.i_edit, size = 16)
                                    Spacer(Modifier.width(7.dp))
                                    Text("Изменить")
                                }
                            }
                        }
                    }
                    if (insight == "cost") item("insight-cost-$selected") {
                        CostPerKmScreen(car, today) { form = "km" }
                    }
                    if (insight == "plan") item("insight-plan-$selected") {
                        Plan90Screen(car, today, change = { next ->
                            cars = cars.toMutableList().apply { set(selected, next) }
                            save(cars, selected)
                        }, completeService = { index -> completing = index; form = "service" })
                    }
                    if (insight.isEmpty()) {
                        if (tab == 0) item {
                            Action("Новая запись", R.drawable.i_plus) { form = "service" }
                            TextButton({ editingFuel = null; form = "fuel" }) {
                                Glyph(R.drawable.i_fuel, size = 18)
                                Spacer(Modifier.width(8.dp))
                                Text("Добавить заправку")
                            }
                        }
                        if (tab == 4 && summary != null) {
                            item {
                                FuelOverview(summary, forecast, fuelPeriod, fuelDay, today, select = { range, date ->
                                    fuelPeriod = range
                                    fuelAnchor = date.toEpochDay().takeUnless { date == today }
                                }, add = { editingFuel = null; form = "fuel" })
                            }
                            item {
                                InsightEntry("Цена километра", "Топливо и все расходы на 1 км", R.drawable.i_speed) {
                                    insight = "cost"
                                }
                            }
                            if (summary.fills.isNotEmpty()) item { Title("История заправок", 21) }
                            items(orderedFuel.asReversed().filter { fuelPeriod.includes(fuelDay, car.fuel[it].day) }, key = { "fuel-$it" }) { index ->
                                val fill = car.fuel[index]
                                FuelRow(fill, intervalByFill[fill], kmByIndex[index]) {
                                    editingFuel = index
                                    form = "fuel"
                                }
                            }
                        }
                        if (tab == 3 && statement != null) {
                            item {
                                TextButton({ tab = 4 }) { Text("Расходы на топливо →") }
                                InsightEntry("Цена километра", "Топливо и все расходы на 1 км", R.drawable.i_speed) {
                                    insight = "cost"
                                }
                                Spacer(Modifier.height(12.dp))
                                ExpenseHeader(statement, period, chosen, today,
                                    select = { range, date ->
                                        period = range
                                        anchor = if (date == today) null else date.toEpochDay()
                                    })
                            }
                            if (statement.entries.isEmpty()) item {
                                Hint(R.drawable.i_wallet, "Нет записей за этот период", "Выбери другую дату или добавь работу в журнал.")
                                Spacer(Modifier.height(12.dp))
                                Action("Новая запись", R.drawable.i_plus) { form = "service" }
                            }
                            statement.entries.groupBy { it.day }.forEach { (day, entries) ->
                                item {
                                    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Title(day.date(), 17, Modifier.weight(1f))
                                        if (entries.any { it.bill.hasPrice }) Detail(entries.sumOf { it.bill.total }.rubles(), Gold)
                                    }
                                }
                                items(entries) { entry ->
                                    History(entry) {
                                        completing = car.log.indexOfFirst { it === entry }
                                        form = "bill"
                                    }
                                }
                            }
                        }
                        if (tab == 0 || tab == 1) {
                            item {
                                if (tab == 0) Section("Ближайшее ТО", upcoming.isNotEmpty()) { tab = 1 }
                                else AddSection("План ТО") { form = "service" }
                            }
                            item {
                                InsightEntry("План на 90 дней", "Что предстоит и сколько отложить", R.drawable.i_plan) {
                                    insight = "plan"
                                }
                            }
                            if (upcoming.isEmpty()) item {
                                Hint(R.drawable.i_bell, "Нет напоминаний", "В новой записи укажи дату или пробег следующего обслуживания.")
                            }
                            items(if (tab == 0) upcoming.take(1) else upcoming) { index ->
                                Reminder(car.log[index], today, car.km) { completing = index; form = "service" }
                            }
                        }
                        if (tab == 0 || tab == 2) {
                            item {
                                if (tab == 0) Section("Последние работы", history.isNotEmpty()) { tab = 2 }
                                else AddSection("Журнал работ") { form = "service" }
                            }
                            if (tab == 2 && car.log.isNotEmpty()) item {
                                OutlinedTextField(search, { search = it }, Modifier.fillMaxWidth(), shape = Small,
                                    placeholder = { Text("Работа, запчасть или заметка") }, singleLine = true,
                                    leadingIcon = { Glyph(R.drawable.i_search) },
                                    trailingIcon = { if (search.isNotEmpty()) IconButton({ search = "" }) { Glyph(R.drawable.i_close, "Очистить") } })
                            }
                            if (history.isEmpty()) item {
                                if (search.isNotBlank()) Hint(R.drawable.i_search, "Ничего не найдено", "Попробуй другое название работы.")
                                else Hint(R.drawable.i_journal, "Пока нет записей", "Начни с последней замены масла или ремонта.")
                            }
                            items(if (tab == 0) history.take(2) else history) { service ->
                                History(service) {
                                    completing = car.log.indexOfFirst { it === service }
                                    form = "bill"
                                }
                            }
                        }
                    }
                }
            }
        }
        if (updates != null && form.isEmpty()) UpdateStatus(updates)
        if (form.isNotEmpty()) {
            key(form) {
                ModalBottomSheet(onDismissRequest = { close() }, containerColor = Slate, contentColor = Paper,
                    sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                    shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                    dragHandle = { BottomSheetDefaults.DragHandle(color = Muted.copy(alpha = .45f)) }) {
                    if (form == "garage") {
                        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 22.dp)
                            .padding(bottom = 26.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            Title("Мои автомобили", 24)
                            cars.forEachIndexed { i, vehicle ->
                                Row(Modifier.fillMaxWidth().clip(Small).background(if (i == selected) Gold.copy(.09f) else Night)
                                    .clickable { selected = i; save(cars, i); home() }.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Glyph(R.drawable.i_car, color = Gold)
                                    Column(Modifier.weight(1f)) { Title(vehicle.name, 16); Detail(vehicle.km.distance()) }
                                    if (i == selected) Glyph(R.drawable.i_check, "Выбрано", Gold)
                                }
                            }
                            Action("Добавить автомобиль", R.drawable.i_plus) { form = "car" }
                        }
                    } else if (form == "fuel" && car != null) {
                        FuelEditor(car, editingFuel, today, { close() }) { next, savedDay ->
                            cars = cars.toMutableList().apply { set(selected, next) }
                            save(cars, selected)
                            tab = 4
                            fuelAnchor = fuelPeriod.anchorAfterFuelSave(fuelDay, savedDay, today)
                            close()
                            scope.launch {
                                scroll.scrollToItem(0)
                                snack.currentSnackbarData?.dismiss()
                                snack.showSnackbar("Журнал заправок обновлён")
                            }
                        }
                    } else if (form == "bill" && car != null) {
                        val index = requireNotNull(completing)
                        val entry = car.log[index]
                        EditBill(entry, { close() }) { bill ->
                            val updated = car.copy(log = car.log.toMutableList().apply { set(index, entry.copy(bill = bill)) })
                            cars = cars.toMutableList().apply { set(selected, updated) }
                            save(cars, selected)
                            close()
                            scope.launch { snack.showSnackbar("Расходы сохранены") }
                        }
                    } else Editor(form, car, completing, today, { close() }, { update(it) })
                }
            }
        }
    }
}

@Composable private fun InsightEntry(title: String, subtitle: String, icon: Int, open: () -> Unit) {
    Surface(onClick = open, modifier = Modifier.fillMaxWidth(), shape = Corners,
        color = Slate, contentColor = Paper, border = BorderStroke(1.dp, Line)) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Tile(icon)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Title(title, 16)
                Detail(subtitle)
            }
            Glyph(R.drawable.i_next, color = Gold, size = 18)
        }
    }
}
