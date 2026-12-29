package com.friday.tutor.export

import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** A very small document model built from simple markdown. */
sealed class Block {
    data class Heading(val text: String, val level: Int) : Block()
    data class Bullet(val text: String) : Block()
    data class Para(val text: String) : Block()
    data class Table(val rows: List<List<String>>) : Block()
    object Space : Block()
}

object Markdown {
    private fun cells(t: String) = t.trim().trim('|').split('|').map { clean(it.trim()) }
    private fun isSep(t: String) = t.trim().matches(Regex("\\|?\\s*:?-{2,}:?\\s*(\\|\\s*:?-{2,}:?\\s*)*\\|?"))

    fun parse(md: String): List<Block> {
        val out = mutableListOf<Block>()
        val lines = md.lines()
        var i = 0
        while (i < lines.size) {
            val t = lines[i].trim()
            if (t.startsWith("|") && t.count { it == '|' } >= 2) {
                val rows = mutableListOf<List<String>>()
                while (i < lines.size && lines[i].trim().startsWith("|")) { val x = lines[i].trim(); if (!isSep(x)) rows += cells(x); i++ }
                out += Block.Table(rows); continue
            }
            out += line(lines[i]); i++
        }
        return out
    }

    private fun line(raw: String): Block {
        val l = raw.trimEnd()
        val t = l.trim()
        return when {
            t.isEmpty() -> Block.Space
            t.startsWith("### ") -> Block.Heading(clean(t.removePrefix("### ")), 3)
            t.startsWith("## ") -> Block.Heading(clean(t.removePrefix("## ")), 2)
            t.startsWith("# ") -> Block.Heading(clean(t.removePrefix("# ")), 1)
            t.startsWith("- ") || t.startsWith("* ") || t.startsWith("• ") -> Block.Bullet(clean(t.drop(2)))
            else -> Block.Para(clean(t))
        }
    }

    /** Blocks without a first heading that only repeats the document title. */
    fun body(title: String, md: String): List<Block> {
        val b = parse(md).dropWhile { it == Block.Space }
        val first = b.firstOrNull()
        return if (first is Block.Heading && first.text.trim().equals(title.trim(), true)) b.drop(1) else b
    }

    fun clean(s: String) = s.replace("**", "").replace("__", "").replace("`", "")

    fun plain(md: String): String = parse(md).joinToString("\n") {
        when (it) {
            is Block.Heading -> it.text.uppercase()
            is Block.Bullet -> "• ${it.text}"
            is Block.Para -> it.text
            is Block.Table -> it.rows.joinToString("\n") { r -> r.joinToString(" | ") }
            Block.Space -> ""
        }
    }
}

/** Writes a minimal, valid .docx (Word) file without external libraries. */
object DocxWriter {
    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
    private fun isRtl(s: String) = s.any { it in '؀'..'ۿ' || it in 'ݐ'..'ݿ' || it in 'ﭐ'..'﷿' }

    private fun para(text: String, size: Int, bold: Boolean, bullet: Boolean = false, color: String? = null): String {
        val rtl = isRtl(text)
        val pPr = StringBuilder("<w:pPr>")
        if (rtl) pPr.append("<w:bidi/>")
        pPr.append("<w:spacing w:after=\"${if (bold) 120 else 80}\"/>")
        if (bullet) pPr.append("<w:ind w:left=\"360\" w:hanging=\"240\"/>")
        pPr.append("</w:pPr>")
        val rPr = StringBuilder("<w:rPr><w:rFonts w:ascii=\"Calibri\" w:hAnsi=\"Calibri\" w:cs=\"Arial\"/>")
        if (bold) rPr.append("<w:b/><w:bCs/>")
        if (color != null) rPr.append("<w:color w:val=\"$color\"/>")
        if (rtl) rPr.append("<w:rtl/>")
        rPr.append("<w:sz w:val=\"$size\"/><w:szCs w:val=\"$size\"/></w:rPr>")
        val body = if (bullet) "• $text" else text
        return "<w:p>$pPr<w:r>$rPr<w:t xml:space=\"preserve\">${esc(body)}</w:t></w:r></w:p>"
    }

    private fun table(rows: List<List<String>>): String {
        if (rows.isEmpty()) return ""
        val n = rows.maxOf { it.size }.coerceAtLeast(1)
        val w = 9638 / n
        val sb = StringBuilder("<w:tbl><w:tblPr><w:tblW w:w=\"5000\" w:type=\"pct\"/><w:tblBorders>")
        for (side in listOf("top", "left", "bottom", "right", "insideH", "insideV")) sb.append("<w:$side w:val=\"single\" w:sz=\"4\" w:space=\"0\" w:color=\"B8C2D6\"/>")
        sb.append("</w:tblBorders><w:tblCellMar><w:left w:w=\"80\" w:type=\"dxa\"/><w:right w:w=\"80\" w:type=\"dxa\"/></w:tblCellMar></w:tblPr><w:tblGrid>")
        repeat(n) { sb.append("<w:gridCol w:w=\"$w\"/>") }
        sb.append("</w:tblGrid>")
        rows.forEachIndexed { ri, r ->
            sb.append("<w:tr>")
            for (c in 0 until n) {
                val head = ri == 0
                val txt = r.getOrNull(c) ?: ""
                val num = txt.replace(Regex("[,%Rs$ +\\-]"), "").toDoubleOrNull() != null
                sb.append("<w:tc><w:tcPr><w:tcW w:w=\"$w\" w:type=\"dxa\"/>")
                if (head) sb.append("<w:shd w:val=\"clear\" w:color=\"auto\" w:fill=\"1F3A5F\"/>") else if (ri % 2 == 0) sb.append("<w:shd w:val=\"clear\" w:color=\"auto\" w:fill=\"EEF2F8\"/>")
                sb.append("</w:tcPr><w:p><w:pPr><w:spacing w:before=\"40\" w:after=\"40\"/>${if (num && !head) "<w:jc w:val=\"right\"/>" else ""}</w:pPr><w:r><w:rPr><w:rFonts w:ascii=\"Calibri\" w:hAnsi=\"Calibri\" w:cs=\"Arial\"/>${if (head) "<w:b/><w:color w:val=\"FFFFFF\"/>" else ""}<w:sz w:val=\"20\"/></w:rPr><w:t xml:space=\"preserve\">${esc(txt)}</w:t></w:r></w:p></w:tc>")
            }
            sb.append("</w:tr>")
        }
        sb.append("</w:tbl><w:p/>")
        return sb.toString()
    }

    fun build(title: String, md: String): ByteArray {
        val sb = StringBuilder()
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>")
        sb.append("<w:document xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\"><w:body>")
        sb.append(para(title, 40, true, color = "5B2A86"))
        for (b in Markdown.body(title, md)) {
            sb.append(when (b) {
                is Block.Heading -> para(b.text, when (b.level) { 1 -> 32; 2 -> 28; else -> 24 }, true, color = "333333")
                is Block.Bullet -> para(b.text, 22, false, bullet = true)
                is Block.Para -> para(b.text, 22, false)
                is Block.Table -> table(b.rows)
                Block.Space -> "<w:p/>"
            })
        }
        sb.append("<w:sectPr><w:pgSz w:w=\"11906\" w:h=\"16838\"/><w:pgMar w:top=\"1134\" w:right=\"1134\" w:bottom=\"1134\" w:left=\"1134\" w:header=\"708\" w:footer=\"708\" w:gutter=\"0\"/></w:sectPr>")
        sb.append("</w:body></w:document>")

        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z ->
            fun put(name: String, content: String) {
                z.putNextEntry(ZipEntry(name)); z.write(content.toByteArray(Charsets.UTF_8)); z.closeEntry()
            }
            put("[Content_Types].xml", "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
                "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">" +
                "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>" +
                "<Default Extension=\"xml\" ContentType=\"application/xml\"/>" +
                "<Override PartName=\"/word/document.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml\"/>" +
                "</Types>")
            put("_rels/.rels", "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
                "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
                "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"word/document.xml\"/>" +
                "</Relationships>")
            put("word/document.xml", sb.toString())
        }
        return out.toByteArray()
    }
}
