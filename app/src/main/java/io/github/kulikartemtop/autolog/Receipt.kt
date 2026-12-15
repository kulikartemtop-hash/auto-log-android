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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.ImeAction

@Composable fun PriceLine(label: String, price: String, tint: Color = Paper) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Detail(label, mod = Modifier.weight(1f))
        Text(price, color = tint, textAlign = TextAlign.End, fontWeight = FontWeight.Medium,
            fontSize = 15.sp, modifier = Modifier.weight(1f, fill = false))
    }
}

@Composable fun Breakdown(bill: Bill) {
    if (bill.labor != null) PriceLine("Работа", bill.labor.rubles())
    bill.parts.forEach { PriceLine(it.name, it.cost?.rubles() ?: "Без цены") }
    if (bill.hasPrice) {
        HorizontalDivider(color = Line)
        PriceLine("Итого", bill.total.rubles(), Gold)
    }
}

class Draft(initial: Bill) {
    var labor by mutableStateOf(initial.labor?.inputPrice().orEmpty())
    val names = mutableStateListOf<String>().apply { addAll(initial.parts.map { it.name }) }
    val prices = mutableStateListOf<String>().apply { addAll(initial.parts.map { it.cost?.inputPrice().orEmpty() }) }
    val blank get() = labor.isBlank() && names.all { it.isBlank() } && prices.all { it.isBlank() }
    fun add() { names.add(""); prices.add("") }
    fun remove(i: Int) { names.removeAt(i); prices.removeAt(i) }
    fun fill(bill: Bill) {
        labor = bill.labor?.inputPrice().orEmpty()
        names.clear()
        prices.clear()
        bill.parts.forEach { names.add(it.name); prices.add(it.cost?.inputPrice().orEmpty()) }
    }
    fun bill() = Bill(labor.kopecks(), names.indices.mapNotNull { i ->
        val price = prices[i].kopecks()
        if (names[i].isBlank() && price == null) null else Part(names[i].trim().ifBlank { "Запчасти" }, price)
    })
    val invalid get() = (prices + labor).any { it.isNotBlank() && it.kopecks() == null }
}

@Composable fun rememberDraft(initial: Bill = Bill()) = rememberSaveable(
    saver = androidx.compose.runtime.saveable.listSaver<Draft, String>(
        save = { listOf(it.labor) + it.names + it.prices },
        restore = { values ->
            Draft(Bill()).apply {
                labor = values.first()
                names.addAll(values.drop(1).take(values.size / 2))
                prices.addAll(values.takeLast(values.size / 2))
            }
        }
    )
) { Draft(initial) }

@Composable fun LastReceipt(entry: Service, draft: Draft, copy: () -> Unit) {
    Column(Modifier.fillMaxWidth().background(Gold.copy(.07f), Small).border(1.dp, Gold.copy(.26f), Small)
        .padding(15.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Glyph(R.drawable.i_journal, color = Gold, size = 18)
            Title("В прошлый раз", 17)
        }
        Detail(entry.day.date() + "  ·  " + entry.km.distance())
        Breakdown(entry.bill)
        if (draft.blank) OutlinedButton(copy, Modifier.fillMaxWidth(), shape = Small, border = BorderStroke(1.dp, Gold.copy(.45f))) {
            Text("Перенести в запись")
        }
    }
}

@Composable private fun PriceField(label: String, value: String, mod: Modifier = Modifier, onChange: (String) -> Unit) {
    OutlinedTextField(value, onChange, mod, singleLine = true, shape = Small,
        isError = value.isNotBlank() && value.kopecks() == null,
        label = { Text(label, maxLines = 1) }, suffix = { Text("₽") },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done))
}

@Composable fun BillFields(draft: Draft) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PriceField("Стоимость работы", draft.labor, Modifier.fillMaxWidth()) { draft.labor = it }
        draft.names.indices.forEach { i ->
            Column(Modifier.background(Night, Small).padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Detail("Запчасть " + (i + 1), Gold, Modifier.weight(1f))
                    IconButton(onClick = { draft.remove(i) }) { Glyph(R.drawable.i_close, "Убрать позицию " + (i + 1), Muted, 19) }
                }
                OutlinedTextField(draft.names[i], { draft.names[i] = it }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("Название или артикул") }, shape = Small)
                PriceField("Сумма за позицию", draft.prices[i], Modifier.fillMaxWidth()) { draft.prices[i] = it }
            }
        }
        OutlinedButton({ draft.add() }, Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = Small) {
            Glyph(R.drawable.i_plus, size = 18)
            Spacer(Modifier.width(6.dp))
            Text("Добавить запчасть")
        }
        if (draft.invalid) Detail("Укажи сумму от 0 до 999 999 999,99 ₽, до двух знаков после запятой.", Rose)
        else if (!draft.blank) {
            val bill = draft.bill()
            if (bill.parts.isNotEmpty()) PriceLine("Запчасти", bill.partsSum.rubles(), Sage)
            if (bill.parts.any { it.cost == null }) Detail("Позиции без цены в сумму не входят.")
            if (bill.hasPrice) PriceLine("Итого за обслуживание", bill.total.rubles(), Gold)
        }
    }
}

@Composable fun EditBill(entry: Service, close: () -> Unit, save: (Bill) -> Unit) {
    val draft = rememberDraft(entry.bill)
    Column(Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)
        .padding(bottom = 26.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Title(entry.title, 22, Modifier.weight(1f))
            IconButton(close) { Glyph(R.drawable.i_close, "Закрыть", Muted) }
        }
        Detail(entry.day.date() + "  ·  " + entry.km.distance(), Gold)
        BillFields(draft)
        if (!draft.invalid) Action("Сохранить расходы", R.drawable.i_check) { save(draft.bill()) }
    }
}
