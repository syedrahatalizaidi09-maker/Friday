package com.friday.tutor.office

/** Excel workbook. Row 1 of every sheet = headers, data from row 2 (formulas may reference cells, e.g. "=SUM(B2:B9)"). */
data class XCol(val header: String, val width: Double = 0.0, val format: String = "")   // format: text|int|dec|money|pct|date
data class XSheet(val name: String, val cols: List<XCol>, val rows: List<List<Any?>>, val freeze: Boolean = true, val filter: Boolean = true)
data class XBook(val sheets: List<XSheet>)

/** PowerPoint deck. layout: title|section|bullets|two|kpi|table|chart|quote|closing */
data class PKpi(val label: String, val value: String, val note: String = "")
data class PChart(val type: String, val labels: List<String>, val series: List<Pair<String, List<Double>>>, val unit: String = "")
data class PSlide(
    val layout: String, val title: String, val subtitle: String = "",
    val bullets: List<String> = emptyList(),
    val leftTitle: String = "", val left: List<String> = emptyList(),
    val rightTitle: String = "", val right: List<String> = emptyList(),
    val kpis: List<PKpi> = emptyList(), val table: List<List<String>> = emptyList(),
    val chart: PChart? = null, val note: String = "",
)
data class PDeck(val title: String, val theme: String, val slides: List<PSlide>, val footer: String = "")

object Cells {
    /** "A1" style column letters for a 0-based index */
    fun col(i: Int): String { var n = i + 1; val sb = StringBuilder(); while (n > 0) { val r = (n - 1) % 26; sb.insert(0, ('A' + r)); n = (n - 1) / 26 }; return sb.toString() }
    fun colIndex(letters: String): Int { var n = 0; for (ch in letters.uppercase()) n = n * 26 + (ch - 'A' + 1); return n - 1 }
    fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
        .filter { it == '\t' || it == '\n' || it == '\r' || it >= ' ' }
}
