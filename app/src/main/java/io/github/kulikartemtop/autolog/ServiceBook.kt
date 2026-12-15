package io.github.kulikartemtop.autolog

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import java.io.OutputStream

// Keep the report model physically separate from Car and Service. No renderer
// can accidentally add receipts, notes, photographs, or other journal content.
internal data class BookWork(val day: Long, val km: Int, val title: String)
internal data class ServiceBook(val vehicle: String, val entries: List<BookWork>)

internal fun Car.serviceBook() = ServiceBook(name, log
    .sortedWith(compareByDescending<Service> { it.day }.thenByDescending { it.km })
    .map { BookWork(it.day, it.km, it.title) })

private const val WIDTH = 595
private const val HEIGHT = 842
private const val INSET = 46f
private const val BODY_WIDTH = WIDTH - 2 * INSET.toInt()
private const val BODY_TOP = 164f
private const val BODY_END = 778f
private const val LINE_HEIGHT = 18f
private const val ROW_HEAD = 21f
private const val ROW_END = 13f
private val bookInk = 0xff202126.toInt()
private val bookMuted = 0xff52535a.toInt()
private val bookGold = 0xff745522.toInt()
private val bookRule = 0xffe6e3dc.toInt()

internal data class BookRow(val work: BookWork, val lines: List<String>, val continuation: Boolean)

/** A single long title can span pages without dropping or duplicating text. */
internal fun ServiceBook.bookPages(wrap: (String) -> List<String>): List<List<BookRow>> {
    val result = mutableListOf<List<BookRow>>()
    var page = mutableListOf<BookRow>()
    var y = BODY_TOP
    fun finish() {
        if (page.isNotEmpty()) result.add(page)
        page = mutableListOf()
        y = BODY_TOP
    }
    for (work in entries) {
        val lines = wrap(work.title)
        check(lines.isNotEmpty())
        var start = 0
        while (start < lines.size) {
            var capacity = ((BODY_END - y - ROW_HEAD - ROW_END) / LINE_HEIGHT).toInt()
            // Don't split a row that would fit intact on a fresh page.
            val remaining = lines.size - start
            val full = ((BODY_END - BODY_TOP - ROW_HEAD - ROW_END) / LINE_HEIGHT).toInt()
            if (capacity < 1 || (page.isNotEmpty() && remaining in (capacity + 1)..full)) {
                finish()
                capacity = full
            }
            val count = minOf(capacity, remaining)
            page.add(BookRow(work, lines.subList(start, start + count), start != 0))
            y += ROW_HEAD + count * LINE_HEIGHT + ROW_END
            start += count
            if (start < lines.size) finish()
        }
    }
    finish()
    return result
}

private fun bookPaint(size: Int, color: Int, bold: Boolean = false) =
    TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = size.toFloat()
        this.color = color
        typeface = Typeface.create("sans-serif", if (bold) Typeface.BOLD else Typeface.NORMAL)
    }

private fun layout(text: String, paint: TextPaint, limits: Int? = null): StaticLayout =
    StaticLayout.Builder.obtain(text, 0, text.length, paint, BODY_WIDTH)
        .setAlignment(Layout.Alignment.ALIGN_NORMAL).setIncludePad(false)
        .apply { if (limits != null) setMaxLines(limits).setEllipsize(TextUtils.TruncateAt.END) }
        .build()

private fun Canvas.drawLayout(text: String, paint: TextPaint, x: Float, y: Float, limits: Int? = null) {
    val line = layout(text, paint, limits)
    save()
    try {
        translate(x, y)
        line.draw(this)
    } finally { restore() }
}

internal fun ServiceBook.writePdf(output: OutputStream) {
    require(entries.isNotEmpty())
    val work = bookPaint(13, bookInk, true)
    val bookPages = bookPages { title ->
        val wrapped = layout(title, work)
        List(wrapped.lineCount) { i -> title.substring(wrapped.getLineStart(i), wrapped.getLineEnd(i)).trimEnd() }
    }
    val brand = bookPaint(10, bookGold, true)
    val heading = bookPaint(25, bookInk, true)
    val vehiclePaint = bookPaint(17, bookInk, true)
    val meta = bookPaint(11, bookMuted)
    val right = bookPaint(10, bookMuted).apply { textAlign = Paint.Align.RIGHT }
    val rule = Paint().apply { color = bookRule }
    val document = PdfDocument()
    try {
        bookPages.forEachIndexed { index, rows ->
            val page = document.startPage(PdfDocument.PageInfo.Builder(WIDTH, HEIGHT, index + 1).create())
            try {
                with(page.canvas) {
                    drawColor(android.graphics.Color.WHITE)
                    drawText("АВТОЖУРНАЛ  /  ИСТОРИЯ ОБСЛУЖИВАНИЯ", INSET, 56f, brand)
                    drawText("Сервисная книжка", INSET, 89f, heading)
                    drawLayout(vehicle, vehiclePaint, INSET, 99f, limits = 2)
                    drawRect(INSET, 149f, WIDTH - INSET, 150f, rule)
                    var y = BODY_TOP
                    for (row in rows) {
                        val subtitle = "${row.work.day.date()}   ·   ${row.work.km.distance()}" +
                            if (row.continuation) "   ·   Продолжение" else ""
                        drawText(subtitle, INSET, y + 11f, meta)
                        y += ROW_HEAD
                        for (line in row.lines) {
                            if (line.isNotEmpty()) drawLayout(line, work, INSET, y)
                            y += LINE_HEIGHT
                        }
                        drawRect(INSET, y + 4f, WIDTH - INSET, y + 5f, rule)
                        y += ROW_END
                    }
                    drawText("Записей в истории: ${entries.size}", INSET, 813f, meta)
                    drawText("${index + 1} / ${bookPages.size}", WIDTH - INSET, 813f, right)
                }
            } finally { document.finishPage(page) }
        }
        document.writeTo(output)
    } finally { document.close() }
}

