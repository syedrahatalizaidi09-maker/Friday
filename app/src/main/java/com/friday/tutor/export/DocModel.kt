package com.friday.tutor.export

import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** A very small document model built from simple markdown. */
sealed class Block {
    data class Heading(val text: String, val level: Int) : Block()
    data class Bullet(val text: String) : Block()
    data class Para(val text: String) : Block()
    object Space : Block()
}

object Markdown {
    fun parse(md: String): List<Block> = md.lines().map { raw ->
        val l = raw.trimEnd()
        val t = l.trim()
        when {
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
