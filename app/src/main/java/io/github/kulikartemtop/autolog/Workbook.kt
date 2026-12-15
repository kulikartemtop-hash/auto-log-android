package io.github.kulikartemtop.autolog

import java.io.OutputStream
import java.math.BigDecimal
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

private const val ns = "http://schemas.openxmlformats.org/spreadsheetml/2006/main"
private const val rel = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
private const val pkg = "http://schemas.openxmlformats.org/package/2006/relationships"

private fun String.xml() = filter { it >= ' ' || it == '\n' || it == '\t' }
    .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

private fun text(value: String, style: Int = 0) =
    """<c t="inlineStr" s="$style"><is><t xml:space="preserve">${value.xml()}</t></is></c>"""

private fun number(value: Number?, style: Int = 0) =
    if (value == null) "<c/>" else """<c s="$style"><v>$value</v></c>"""

private fun amount(value: Long?) = number(value?.let { BigDecimal.valueOf(it, 2) }, 2)

private fun sheet(s: Statement, details: Boolean): String = buildString {
    val widths = if (details) listOf(16, 16, 30, 18, 38, 20) else listOf(16, 16, 30, 18, 19, 20, 45)
    val end = if (details) "F" else "G"
    append("""<worksheet xmlns="$ns"><sheetViews><sheetView workbookViewId="0"><pane ySplit="4" topLeftCell="A5" activePane="bottomLeft" state="frozen"/></sheetView></sheetViews><cols>""")
    widths.forEachIndexed { index, w ->
        val i = index + 1
        append("""<col min="$i" max="$i" width="$w" customWidth="1"/>""")
    }
    append("</cols><sheetData>")
    var n = 0
    fun row(vararg cells: String) {
        n++
        append("""<row r="$n" ht="${if (n <= 4) 25 else 36}" customHeight="1">""")
        cells.forEach { append(it) }
        append("</row>")
    }
    row(text("Автожурнал   /   " + s.car + "   ·   " + s.period, 1))
    row(text("Работа"), amount(s.labor), text("Запчасти"), amount(s.parts), text("Итого"), amount(s.total))
    row(text(if (s.missing > 0) "В итог включены только указанные суммы. Пустая цена означает, что сумма неизвестна."
        else "Суммы указаны в рублях. Дата соответствует дню обслуживания."))
    val headers = if (details) listOf("Дата","Пробег, км","Обслуживание","Категория","Позиция","Сумма, ₽")
        else listOf("Дата","Пробег, км","Обслуживание","Работа, ₽","Запчасти, ₽","Итого, ₽","Заметка")
    row(*headers.map { text(it, 1) }.toTypedArray())
    for (e in s.entries) {
        val date = number(e.day + 25569L, 3)
        val km = number(e.km)
        val name = text(e.title)
        val b = e.bill
        if (!details) {
            row(date, km, name, amount(b.labor), amount(b.partsSum.takeIf { b.parts.any { part -> part.cost != null } }),
                amount(b.total.takeIf { b.hasPrice }), text(e.note))
        } else {
            if (b.labor != null || b.parts.isEmpty()) row(date, km, name, text("Работа"), name, amount(b.labor))
            b.parts.forEach { row(date, km, name, text("Запчасти"), text(it.name), amount(it.cost)) }
        }
    }
    append("""</sheetData><autoFilter ref="A4:$end$n"/><mergeCells count="2"><mergeCell ref="A1:${end}1"/><mergeCell ref="A3:${end}3"/></mergeCells></worksheet>""")
}

fun Statement.writeExcel(out: OutputStream) {
    val mime = "application/vnd.openxmlformats-officedocument.spreadsheetml"
    ZipOutputStream(out).use { zip ->
        fun put(path: String, content: String) {
            zip.putNextEntry(ZipEntry(path))
            zip.write(content.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
        put("[Content_Types].xml", """<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
            <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
            <Default Extension="xml" ContentType="application/xml"/>
            <Override PartName="/xl/workbook.xml" ContentType="$mime.sheet.main+xml"/>
            <Override PartName="/xl/styles.xml" ContentType="$mime.styles+xml"/>
            <Override PartName="/xl/worksheets/sheet1.xml" ContentType="$mime.worksheet+xml"/>
            <Override PartName="/xl/worksheets/sheet2.xml" ContentType="$mime.worksheet+xml"/></Types>""")
        put("_rels/.rels", """<Relationships xmlns="$pkg"><Relationship Id="rId1" Type="$rel/officeDocument" Target="xl/workbook.xml"/></Relationships>""")
        put("xl/workbook.xml", """<workbook xmlns="$ns" xmlns:r="$rel"><sheets>
            <sheet name="Обслуживание" sheetId="1" r:id="rId1"/><sheet name="Детализация" sheetId="2" r:id="rId2"/>
            </sheets></workbook>""")
        put("xl/_rels/workbook.xml.rels", """<Relationships xmlns="$pkg">
            <Relationship Id="rId1" Type="$rel/worksheet" Target="worksheets/sheet1.xml"/>
            <Relationship Id="rId2" Type="$rel/worksheet" Target="worksheets/sheet2.xml"/>
            <Relationship Id="rId3" Type="$rel/styles" Target="styles.xml"/></Relationships>""")
        put("xl/styles.xml", """<styleSheet xmlns="$ns">
            <numFmts count="1"><numFmt numFmtId="164" formatCode="dd.mm.yyyy"/></numFmts>
            <fonts count="2"><font><sz val="11"/><name val="Calibri"/></font>
            <font><b/><sz val="12"/><color rgb="FFEAC58E"/><name val="Calibri"/></font></fonts>
            <fills count="3"><fill><patternFill patternType="none"/></fill><fill><patternFill patternType="gray125"/></fill>
            <fill><patternFill patternType="solid"><fgColor rgb="FF1B1C20"/><bgColor indexed="64"/></patternFill></fill></fills>
            <borders count="1"><border/></borders>
            <cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>
            <cellXfs count="4">
            <xf xfId="0" applyAlignment="1"><alignment wrapText="1" vertical="center"/></xf>
            <xf xfId="0" fontId="1" fillId="2" applyFont="1" applyFill="1" applyAlignment="1"><alignment vertical="center"/></xf>
            <xf xfId="0" numFmtId="4" applyNumberFormat="1" applyAlignment="1"><alignment vertical="center"/></xf>
            <xf xfId="0" numFmtId="164" applyNumberFormat="1" applyAlignment="1"><alignment vertical="center"/></xf>
            </cellXfs><cellStyles count="1"><cellStyle name="Normal" xfId="0" builtinId="0"/></cellStyles></styleSheet>""")
        put("xl/worksheets/sheet1.xml", sheet(this, false))
        put("xl/worksheets/sheet2.xml", sheet(this, true))
    }
}
