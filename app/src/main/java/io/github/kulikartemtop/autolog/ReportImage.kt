package io.github.kulikartemtop.autolog

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import java.io.OutputStream

private const val WIDTH = 1080
private const val MAX_HEIGHT = 2100
private const val START = 560
private val ivory = 0xfffaf7f1.toInt()
private val honey = 0xffebc891.toInt()
private val grey = 0xffbcbdc5.toInt()
private val green = 0xff97dbbf.toInt()

private data class LineItem(val name: String, val right: String, val height: Int, val title: Boolean, val header: Boolean)
private fun font(size: Int, bold: Boolean = false) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    textSize = size.toFloat()
    typeface = Typeface.create("sans-serif", if (bold) Typeface.BOLD else Typeface.NORMAL)
}

private fun wrap(text: String, paint: Paint, available: Float): List<String> {
    var rest = text.replace(Regex("\\s+"), " ").trim()
    val result = mutableListOf<String>()
    while (rest.isNotEmpty()) {
        val n = paint.breakText(rest, true, available, null).coerceAtLeast(1)
        val count = if (n == rest.length) n else rest.lastIndexOf(' ', n).takeIf { it > n / 2 } ?: n
        result.add(rest.take(count))
        rest = rest.drop(count).trimStart()
    }
    return result
}

class ImageReport(private val s: Statement) {
    private val pages = mutableListOf<List<LineItem>>()
    val count get() = pages.size
    private val vehicle = wrap(s.car, font(52, true), 950f)
    private val start = START + (vehicle.size.coerceAtMost(2) - 1) * 62

    init {
        var lines = mutableListOf<LineItem>()
        var y = start
        fun next() {
            if (lines.isNotEmpty()) pages.add(lines)
            lines = mutableListOf()
            y = start
        }
        s.entries.forEach { e ->
            val bill = e.bill
            val rows = mutableListOf<LineItem>()
            fun row(label: String, value: String, title: Boolean = false) {
                val face = font(if (title) 37 else 33, title)
                val space = 900f - face.measureText(value) - 30f
                wrap(label, face, space).forEachIndexed { i, line ->
                    rows.add(LineItem(line, if (i == 0) value else "", if (title) 56 else 50, title, false))
                }
            }
            val header = LineItem(e.day.date() + "   /   " + e.km.distance(), "", 93, false, true)
            row(e.title, if (bill.hasPrice) bill.total.rubles() else "Без цены", true)
            if (bill.labor != null) row("Работа", bill.labor.rubles())
            bill.parts.forEach { row(it.name, it.cost?.rubles() ?: "Без цены") }
            val height = rows.sumOf { it.height } + header.height
            if (y + height > MAX_HEIGHT) next()
            lines.add(header)
            y += header.height
            rows.forEach { item ->
                if (y + item.height > MAX_HEIGHT) {
                    next()
                    lines.add(header.copy(right = "Продолжение"))
                    y += header.height
                }
                lines.add(item)
                y += item.height
            }
        }
        next()
    }

    fun write(page: Int, stream: OutputStream) {
        val lines = pages[page]
        val h = start + lines.sumOf { it.height } + 126
        val bitmap = Bitmap.createBitmap(WIDTH, h, Bitmap.Config.ARGB_8888)
        try {
            val c = Canvas(bitmap)
            c.drawColor(0xff101114.toInt())
            val brush = Paint(Paint.ANTI_ALIAS_FLAG)
            fun label(text: String, x: Int, y: Int, size: Int, color: Int, bold: Boolean = false, right: Boolean = false) {
                val face = font(size, bold)
                face.color = color
                if (right) face.textAlign = Paint.Align.RIGHT
                c.drawText(text, x.toFloat(), y.toFloat(), face)
            }
            label("А В Т О Ж У Р Н А Л", 64, 82, 29, honey, true)
            label(s.period, 1016, 82, 31, grey, right = true)
            vehicle.take(2).forEachIndexed { i, line ->
                label(if (i == 1 && vehicle.size > 2) line.dropLast(2) + "…" else line, 64, 172 + i * 62, 52, ivory, true)
            }
            val y = start - 338
            brush.shader = LinearGradient(64f,y.toFloat(),1016f,start.toFloat(),0xff3d3326.toInt(),0xff1e2025.toInt(), Shader.TileMode.CLAMP)
            c.drawRoundRect(64f, y.toFloat(),1016f,start - 8f,42f,42f,brush)
            brush.shader = null
            label("Расходы за период", 110, y + 67, 34, honey)
            val total = s.total.rubles()
            label(total, 110, y + 157, if (total.length > 16) 56 else 76, ivory, true)
            brush.color = 0xff524b43.toInt()
            c.drawRect(110f,y + 190f,970f,y + 192f,brush)
            label("Работа", 110, y + 247, 32, grey)
            label("Запчасти", 110, y + 298, 32, grey)
            label(s.labor.rubles(), 968, y + 247, 35, honey, true, true)
            label(s.parts.rubles(), 968, y + 298, 35, green, true, true)
            var cursor = start
            lines.forEach { line ->
                if (line.header && cursor > start) {
                    brush.color = 0xff33353a.toInt()
                    c.drawRect(64f, cursor + 14f,1016f,cursor + 16f,brush)
                }
                val top = cursor + if (line.header) 70 else 34
                val size = if (line.header) 30 else if (line.title) 37 else 33
                label(line.name, if (line.header || line.title) 64 else 96, top, size,
                    if (line.header) honey else if (line.title) ivory else grey, line.title)
                label(line.right, 1016, top, size, if (line.title) honey else ivory, line.title, true)
                cursor += line.height
            }
            label(if (s.missing > 0) "Учтены только указанные суммы" else "История обслуживания", 64, h - 52, 29, grey)
            label("${page + 1} / $count", 1016, h - 52, 29, grey, right = true)
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream))
        } finally { bitmap.recycle() }
    }
}
