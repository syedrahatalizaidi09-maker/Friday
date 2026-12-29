package com.friday.tutor.office

import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import com.friday.tutor.office.Cells.esc

/** Writes a real .xlsx (formulas, number formats, frozen header, filters, column widths) without libraries. */
object XlsxWriter {
    // style ids (cellXfs order below)
    private val fmtStyle = mapOf("text" to 1, "int" to 2, "dec" to 3, "money" to 4, "pct" to 5, "date" to 6)
    private const val HEADER = 7; private const val BOLD_OFFSET = 7   // bold versions = id + 7 (8..13), header = 7

    fun safeSheetName(n: String, used: MutableSet<String>): String {
        var s = n.replace(Regex("[\\[\\]:*?/\\\\]"), " ").trim().take(31).ifBlank { "Sheet" }
        var k = 2; val base = s
        while (!used.add(s.lowercase())) { s = (base.take(28) + " " + k++) }
        return s
    }

    private fun serial(d: LocalDate) = ChronoUnit.DAYS.between(LocalDate.of(1899, 12, 30), d).toDouble()

    private fun num(x: Double): String = if (x == Math.floor(x) && kotlin.math.abs(x) < 1e15) x.toLong().toString() else x.toString()

    private fun isTotalRow(r: List<Any?>) = r.take(2).any { (it as? String)?.let { s -> !s.startsWith("=") && Regex("(?i)\\b(total|grand total|sum|kul|majmooa)\\b").containsMatchIn(s) } == true }

    private fun sheetXml(s: XSheet): String {
        val ncol = maxOf(s.cols.size, s.rows.maxOfOrNull { it.size } ?: 0, 1)
        val sb = StringBuilder("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?><worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">""")
        val last = "${Cells.col(ncol - 1)}${s.rows.size + 1}"
        sb.append("<dimension ref=\"A1:$last\"/>")
        sb.append("<sheetViews><sheetView workbookViewId=\"0\"")
        if (s.freeze) sb.append("><pane ySplit=\"1\" topLeftCell=\"A2\" activePane=\"bottomLeft\" state=\"frozen\"/><selection pane=\"bottomLeft\" activeCell=\"A2\" sqref=\"A2\"/></sheetView></sheetViews>")
        else sb.append("/></sheetViews>")
        sb.append("<sheetFormatPr defaultRowHeight=\"15\"/>")
        sb.append("<cols>")
        for (i in 0 until ncol) {
            val c = s.cols.getOrNull(i)
            val auto = maxOf(c?.header?.length ?: 8, s.rows.take(200).maxOfOrNull { r -> (r.getOrNull(i)?.let { v -> if (v is String && v.startsWith("=")) 10 else v.toString().length } ?: 0) } ?: 0)
            val w = if ((c?.width ?: 0.0) > 0) c!!.width else (auto + 3).coerceIn(8, 60).toDouble()
            sb.append("<col min=\"${i + 1}\" max=\"${i + 1}\" width=\"$w\" customWidth=\"1\"/>")
        }
        sb.append("</cols><sheetData>")
        // header
        sb.append("<row r=\"1\" ht=\"22\" customHeight=\"1\">")
        for (i in 0 until ncol) {
            val h = s.cols.getOrNull(i)?.header ?: ""
            sb.append("<c r=\"${Cells.col(i)}1\" s=\"$HEADER\" t=\"inlineStr\"><is><t xml:space=\"preserve\">${esc(h)}</t></is></c>")
        }
        sb.append("</row>")
        s.rows.forEachIndexed { ri, row ->
            val r = ri + 2
            val bold = isTotalRow(row)
            sb.append("<row r=\"$r\">")
            for (i in 0 until ncol) {
                val v = row.getOrNull(i) ?: continue
                val fmt = s.cols.getOrNull(i)?.format ?: ""
                var st = fmtStyle[fmt] ?: 0
                val ref = "${Cells.col(i)}$r"
                when {
                    v is String && v.startsWith("=") && v.length > 1 -> {
                        if (st == 0) st = 3
                        sb.append("<c r=\"$ref\" s=\"${if (bold) st + BOLD_OFFSET else st}\"><f>${esc(v.substring(1))}</f></c>")
                    }
                    v is Boolean -> sb.append("<c r=\"$ref\" t=\"b\" s=\"${if (bold) 8 else 0}\"><v>${if (v) 1 else 0}</v></c>")
                    v is Number -> {
                        if (st == 0 || st == 1) st = if (v.toDouble() == Math.floor(v.toDouble())) 2 else 3
                        sb.append("<c r=\"$ref\" s=\"${if (bold) st + BOLD_OFFSET else st}\"><v>${num(v.toDouble())}</v></c>")
                    }
                    else -> {
                        val t = v.toString()
                        val d = if (fmt == "date") try { LocalDate.parse(t.take(10)) } catch (_: Exception) { null } else null
                        if (d != null) sb.append("<c r=\"$ref\" s=\"${if (bold) 13 else 6}\"><v>${num(serial(d))}</v></c>")
                        else {
                            val n = if (fmt in setOf("int", "dec", "money", "pct")) t.replace(",", "").replace("%", "").trim().toDoubleOrNull()?.let { if (fmt == "pct" && t.contains("%")) it / 100 else it } else null
                            if (n != null) sb.append("<c r=\"$ref\" s=\"${if (bold) st + BOLD_OFFSET else st}\"><v>${num(n)}</v></c>")
                            else sb.append("<c r=\"$ref\" s=\"${if (bold) 8 else 1}\" t=\"inlineStr\"><is><t xml:space=\"preserve\">${esc(t)}</t></is></c>")
                        }
                    }
                }
            }
            sb.append("</row>")
        }
        sb.append("</sheetData>")
        if (s.filter && s.rows.isNotEmpty()) sb.append("<autoFilter ref=\"A1:$last\"/>")
        sb.append("<pageMargins left=\"0.5\" right=\"0.5\" top=\"0.75\" bottom=\"0.75\" header=\"0.3\" footer=\"0.3\"/>")
        sb.append("<pageSetup orientation=\"landscape\" fitToWidth=\"1\" fitToHeight=\"0\"/>")
        sb.append("</worksheet>")
        return sb.toString()
    }

    private const val STYLES = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
<numFmts count="5"><numFmt numFmtId="164" formatCode="#,##0;[Red]\-#,##0"/><numFmt numFmtId="165" formatCode="#,##0.00;[Red]\-#,##0.00"/><numFmt numFmtId="166" formatCode="&quot;Rs &quot;#,##0;[Red]\-&quot;Rs &quot;#,##0"/><numFmt numFmtId="167" formatCode="0.0%;[Red]\-0.0%"/><numFmt numFmtId="168" formatCode="dd\-mmm\-yyyy"/></numFmts>
<fonts count="3"><font><sz val="11"/><name val="Calibri"/><family val="2"/></font><font><b/><sz val="11"/><color rgb="FFFFFFFF"/><name val="Calibri"/><family val="2"/></font><font><b/><sz val="11"/><name val="Calibri"/><family val="2"/></font></fonts>
<fills count="4"><fill><patternFill patternType="none"/></fill><fill><patternFill patternType="gray125"/></fill><fill><patternFill patternType="solid"><fgColor rgb="FF1F3A5F"/><bgColor indexed="64"/></patternFill></fill><fill><patternFill patternType="solid"><fgColor rgb="FFE8EEF6"/><bgColor indexed="64"/></patternFill></fill></fills>
<borders count="2"><border><left/><right/><top/><bottom/><diagonal/></border><border><left style="thin"><color rgb="FFC9D3E0"/></left><right style="thin"><color rgb="FFC9D3E0"/></right><top style="thin"><color rgb="FFC9D3E0"/></top><bottom style="thin"><color rgb="FFC9D3E0"/></bottom><diagonal/></border></borders>
<cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>
<cellXfs count="14">
<xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyBorder="1"/>
<xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyBorder="1" applyAlignment="1"><alignment vertical="top" wrapText="1"/></xf>
<xf numFmtId="164" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyBorder="1"/>
<xf numFmtId="165" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyBorder="1"/>
<xf numFmtId="166" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyBorder="1"/>
<xf numFmtId="167" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyBorder="1"/>
<xf numFmtId="168" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyBorder="1"/>
<xf numFmtId="0" fontId="1" fillId="2" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>
<xf numFmtId="0" fontId="2" fillId="3" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment vertical="top" wrapText="1"/></xf>
<xf numFmtId="164" fontId="2" fillId="3" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1"/>
<xf numFmtId="165" fontId="2" fillId="3" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1"/>
<xf numFmtId="166" fontId="2" fillId="3" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1"/>
<xf numFmtId="167" fontId="2" fillId="3" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1"/>
<xf numFmtId="168" fontId="2" fillId="3" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1"/>
</cellXfs>
<cellStyles count="1"><cellStyle name="Normal" xfId="0" builtinId="0"/></cellStyles>
</styleSheet>"""

    fun build(book: XBook): ByteArray {
        val used = mutableSetOf<String>()
        val sheets = book.sheets.ifEmpty { listOf(XSheet("Sheet1", listOf(XCol("A")), emptyList())) }
        val names = sheets.map { safeSheetName(it.name, used) }
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { z ->
            fun put(n: String, c: String) { z.putNextEntry(ZipEntry(n)); z.write(c.toByteArray(Charsets.UTF_8)); z.closeEntry() }
            put("[Content_Types].xml", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/><Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>""" +
                sheets.indices.joinToString("") { "<Override PartName=\"/xl/worksheets/sheet${it + 1}.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>" } +
                """<Override PartName="/docProps/core.xml" ContentType="application/vnd.openxmlformats-package.core-properties+xml"/><Override PartName="/docProps/app.xml" ContentType="application/vnd.openxmlformats-officedocument.extended-properties+xml"/></Types>""")
            put("_rels/.rels", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/><Relationship Id="rId2" Type="http://schemas.openxmlformats.org/package/2006/relationships/metadata/core-properties" Target="docProps/core.xml"/><Relationship Id="rId3" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/extended-properties" Target="docProps/app.xml"/></Relationships>""")
            put("docProps/core.xml", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><cp:coreProperties xmlns:cp="http://schemas.openxmlformats.org/package/2006/metadata/core-properties" xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:dcterms="http://purl.org/dc/terms/" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"><dc:creator>Friday</dc:creator></cp:coreProperties>""")
            put("docProps/app.xml", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Properties xmlns="http://schemas.openxmlformats.org/officeDocument/2006/extended-properties"><Application>Friday</Application></Properties>""")
            put("xl/workbook.xml", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><bookViews><workbookView/></bookViews><sheets>""" +
                names.mapIndexed { i, n -> "<sheet name=\"${esc(n)}\" sheetId=\"${i + 1}\" r:id=\"rId${i + 1}\"/>" }.joinToString("") +
                "</sheets>" + sheets.mapIndexedNotNull { i, s ->
                    if (s.filter && s.rows.isNotEmpty()) {
                        val nc = maxOf(s.cols.size, s.rows.maxOfOrNull { it.size } ?: 0, 1)
                        "<definedName name=\"_xlnm._FilterDatabase\" localSheetId=\"$i\" hidden=\"1\">'${esc(names[i].replace("'", "''"))}'!\$A\$1:\$${Cells.col(nc - 1)}\$${s.rows.size + 1}</definedName>"
                    } else null
                }.let { if (it.isEmpty()) "" else "<definedNames>${it.joinToString("")}</definedNames>" } +
                """<calcPr calcId="191029" fullCalcOnLoad="1"/></workbook>""")
            put("xl/_rels/workbook.xml.rels", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
                sheets.indices.joinToString("") { "<Relationship Id=\"rId${it + 1}\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet${it + 1}.xml\"/>" } +
                "<Relationship Id=\"rId${sheets.size + 1}\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/></Relationships>")
            put("xl/styles.xml", STYLES)
            sheets.forEachIndexed { i, s -> put("xl/worksheets/sheet${i + 1}.xml", sheetXml(s)) }
        }
        return bos.toByteArray()
    }
}
