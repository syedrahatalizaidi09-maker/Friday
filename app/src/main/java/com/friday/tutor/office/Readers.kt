package com.friday.tutor.office

import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream

/** Reads Word, Excel, PowerPoint, CSV and text files into plain text (with structure) for Friday. PDFs/images go to Gemini directly. */
object Readers {
    data class Read(val kind: String, val text: String, val sheets: List<Pair<String, List<List<String>>>> = emptyList())

    private fun unzip(bytes: ByteArray): Map<String, ByteArray> {
        val out = LinkedHashMap<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { z ->
            var e = z.nextEntry
            while (e != null) {
                if (!e.isDirectory && (e.name.endsWith(".xml") || e.name.endsWith(".rels"))) out[e.name] = z.readBytes()
                e = z.nextEntry
            }
        }
        return out
    }

    private fun unesc(s: String) = s.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'")
        .replace(Regex("&#(\\d+);")) { it.groupValues[1].toInt().toChar().toString() }.replace("&amp;", "&")

    fun kindOf(name: String, mime: String?): String {
        val n = name.lowercase()
        return when {
            n.endsWith(".docx") || mime?.contains("wordprocessingml") == true -> "docx"
            n.endsWith(".xlsx") || n.endsWith(".xlsm") || mime?.contains("spreadsheetml") == true -> "xlsx"
            n.endsWith(".pptx") || mime?.contains("presentationml") == true -> "pptx"
            n.endsWith(".pdf") || mime == "application/pdf" -> "pdf"
            n.endsWith(".csv") || mime == "text/csv" -> "csv"
            n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".png") || n.endsWith(".webp") || mime?.startsWith("image/") == true -> "image"
            n.endsWith(".doc") || n.endsWith(".xls") || n.endsWith(".ppt") -> "old"
            else -> "text"
        }
    }

    fun read(name: String, mime: String?, bytes: ByteArray): Read = when (kindOf(name, mime)) {
        "docx" -> Read("docx", docx(bytes))
        "xlsx" -> xlsx(bytes)
        "pptx" -> Read("pptx", pptx(bytes))
        "csv" -> csv(String(bytes, Charsets.UTF_8))
        "pdf" -> Read("pdf", "")
        "image" -> Read("image", "")
        "old" -> Read("old", "")
        else -> Read("text", String(bytes, Charsets.UTF_8))
    }

    // ---------- Word ----------
    fun docx(bytes: ByteArray): String {
        val xml = unzip(bytes)["word/document.xml"]?.toString(Charsets.UTF_8) ?: return ""
        val body = xml.substringAfter("<w:body>", xml)
        val sb = StringBuilder()
        // tables → rows with " | "
        val parts = Regex("<w:tbl>.*?</w:tbl>|<w:p[ >].*?</w:p>|<w:p/>", RegexOption.DOT_MATCHES_ALL).findAll(body)
        for (m in parts) {
            val s = m.value
            if (s.startsWith("<w:tbl>")) {
                Regex("<w:tr[ >].*?</w:tr>", RegexOption.DOT_MATCHES_ALL).findAll(s).forEach { tr ->
                    val cells = Regex("<w:tc>.*?</w:tc>", RegexOption.DOT_MATCHES_ALL).findAll(tr.value).map { tc -> para(tc.value).trim() }.toList()
                    sb.append("| ").append(cells.joinToString(" | ")).append(" |\n")
                }
                sb.append('\n')
            } else {
                val style = Regex("<w:pStyle w:val=\"([^\"]+)\"").find(s)?.groupValues?.get(1) ?: ""
                val t = para(s)
                if (t.isBlank()) { sb.append('\n'); continue }
                val head = Regex("(?i)heading\\s*([1-6])|^Title").find(style)
                when {
                    head != null -> sb.append("#".repeat(head.groupValues[1].toIntOrNull() ?: 1)).append(' ').append(t).append('\n')
                    s.contains("<w:numPr>") || style.contains("List", true) -> sb.append("- ").append(t).append('\n')
                    else -> sb.append(t).append('\n')
                }
            }
        }
        return sb.toString().replace(Regex("\n{3,}"), "\n\n").trim()
    }

    private fun para(x: String): String {
        val sb = StringBuilder()
        Regex("<w:t(?: [^>]*)?>(.*?)</w:t>|<w:tab/>|<w:br/>", RegexOption.DOT_MATCHES_ALL).findAll(x).forEach {
            when { it.value == "<w:tab/>" -> sb.append('\t'); it.value == "<w:br/>" -> sb.append('\n'); else -> sb.append(unesc(it.groupValues[1])) }
        }
        return sb.toString()
    }

    // ---------- Excel ----------
    fun xlsx(bytes: ByteArray): Read {
        val f = unzip(bytes)
        val shared = f["xl/sharedStrings.xml"]?.toString(Charsets.UTF_8)?.let { s ->
            Regex("<si>(.*?)</si>", RegexOption.DOT_MATCHES_ALL).findAll(s).map { si -> Regex("<t(?: [^>]*)?>(.*?)</t>", RegexOption.DOT_MATCHES_ALL).findAll(si.groupValues[1]).joinToString("") { unesc(it.groupValues[1]) } }.toList()
        } ?: emptyList()
        val wb = f["xl/workbook.xml"]?.toString(Charsets.UTF_8) ?: ""
        val rels = f["xl/_rels/workbook.xml.rels"]?.toString(Charsets.UTF_8) ?: ""
        val relMap = Regex("<Relationship [^>]*?Id=\"([^\"]+)\"[^>]*?Target=\"([^\"]+)\"").findAll(rels).associate { it.groupValues[1] to it.groupValues[2] } +
            Regex("<Relationship [^>]*?Target=\"([^\"]+)\"[^>]*?Id=\"([^\"]+)\"").findAll(rels).associate { it.groupValues[2] to it.groupValues[1] }
        val sheets = Regex("<sheet [^>]*?name=\"([^\"]+)\"[^>]*?r:id=\"([^\"]+)\"").findAll(wb).map { unesc(it.groupValues[1]) to it.groupValues[2] }.toList()
        val out = mutableListOf<Pair<String, List<List<String>>>>()
        val sb = StringBuilder()
        for ((name, rid) in sheets) {
            val target = relMap[rid]?.removePrefix("/xl/")?.removePrefix("/") ?: continue
            val xml = f["xl/$target"]?.toString(Charsets.UTF_8) ?: f[target]?.toString(Charsets.UTF_8) ?: continue
            val rows = mutableListOf<List<String>>()
            Regex("<row[^>]*>(.*?)</row>", RegexOption.DOT_MATCHES_ALL).findAll(xml).take(3000).forEach { row ->
                val cells = sortedMapOf<Int, String>()
                Regex("<c ([^>]*?)(?:/>|>(.*?)</c>)", RegexOption.DOT_MATCHES_ALL).findAll(row.groupValues[1]).forEach { c ->
                    val attrs = c.groupValues[1]; val inner = c.groupValues[2]
                    val ref = Regex("r=\"([A-Z]+)\\d+\"").find(attrs)?.groupValues?.get(1) ?: return@forEach
                    val t = Regex("t=\"([^\"]+)\"").find(attrs)?.groupValues?.get(1)
                    val v = Regex("<v>(.*?)</v>", RegexOption.DOT_MATCHES_ALL).find(inner)?.groupValues?.get(1)
                    val fml = Regex("<f[^>]*>(.*?)</f>", RegexOption.DOT_MATCHES_ALL).find(inner)?.groupValues?.get(1)
                    val text = when (t) {
                        "s" -> v?.toIntOrNull()?.let { shared.getOrNull(it) } ?: ""
                        "inlineStr" -> Regex("<t(?: [^>]*)?>(.*?)</t>", RegexOption.DOT_MATCHES_ALL).findAll(inner).joinToString("") { unesc(it.groupValues[1]) }
                        "b" -> if (v == "1") "TRUE" else "FALSE"
                        else -> unesc(v ?: "")
                    }
                    cells[Cells.colIndex(ref)] = if (fml != null) "$text {=${unesc(fml)}}" else text
                }
                if (cells.isNotEmpty()) { val n = cells.lastKey() + 1; rows += (0 until n).map { cells[it] ?: "" } }
            }
            out += name to rows
            sb.append("## Sheet: $name (${rows.size} rows)\n")
            rows.take(400).forEachIndexed { i, r -> sb.append("R${i + 1}: ").append(r.mapIndexed { ci, v -> "${Cells.col(ci)}=$v" }.filter { !it.endsWith("=") }.joinToString(" | ")).append('\n') }
            if (rows.size > 400) sb.append("… ${rows.size - 400} more rows\n")
            sb.append('\n')
        }
        return Read("xlsx", sb.toString().trim(), out)
    }

    // ---------- PowerPoint ----------
    fun pptx(bytes: ByteArray): String {
        val f = unzip(bytes)
        val slides = f.keys.filter { Regex("ppt/slides/slide\\d+\\.xml").matches(it) }.sortedBy { Regex("\\d+").find(it.substringAfterLast('/'))!!.value.toInt() }
        val sb = StringBuilder()
        slides.forEachIndexed { i, k ->
            val xml = f[k]!!.toString(Charsets.UTF_8)
            sb.append("## Slide ${i + 1}\n")
            Regex("<a:p>(.*?)</a:p>", RegexOption.DOT_MATCHES_ALL).findAll(xml).forEach { p ->
                val t = Regex("<a:t>(.*?)</a:t>", RegexOption.DOT_MATCHES_ALL).findAll(p.groupValues[1]).joinToString("") { unesc(it.groupValues[1]) }
                if (t.isNotBlank()) sb.append("- ").append(t).append('\n')
            }
            val notes = f["ppt/notesSlides/notesSlide${i + 1}.xml"]?.toString(Charsets.UTF_8)
            if (notes != null) {
                val nt = Regex("<a:t>(.*?)</a:t>").findAll(notes).joinToString(" ") { unesc(it.groupValues[1]) }.trim()
                if (nt.isNotBlank() && !nt.matches(Regex("\\d+"))) sb.append("Notes: ").append(nt).append('\n')
            }
            sb.append('\n')
        }
        return sb.toString().trim()
    }

    // ---------- CSV ----------
    fun csv(s: String): Read {
        val sep = if (s.lineSequence().take(5).sumOf { it.count { c -> c == ';' } } > s.lineSequence().take(5).sumOf { it.count { c -> c == ',' } }) ';' else ','
        val rows = s.lines().filter { it.isNotBlank() }.take(5000).map { line ->
            val out = mutableListOf<String>(); val cur = StringBuilder(); var q = false
            for (ch in line) { when { ch == '"' -> q = !q; ch == sep && !q -> { out += cur.toString(); cur.clear() }; else -> cur.append(ch) } }
            out += cur.toString(); out
        }
        val text = rows.take(400).mapIndexed { i, r -> "R${i + 1}: " + r.mapIndexed { ci, v -> "${Cells.col(ci)}=$v" }.joinToString(" | ") }.joinToString("\n")
        return Read("csv", "## Sheet: data (${rows.size} rows)\n$text", listOf("data" to rows))
    }
}
