package com.friday.tutor.office

/**
 * Self-check for Excel output: finds broken formulas (unknown function, bad brackets, references outside the
 * data, self-references, circular references) and calculates the common formulas so Friday can cross-check
 * totals against the source.
 */
object FormulaCheck {
    val KNOWN = setOf(
        "SUM", "SUMIF", "SUMIFS", "SUMPRODUCT", "AVERAGE", "AVERAGEIF", "AVERAGEIFS", "MIN", "MAX", "MINIFS", "MAXIFS", "COUNT", "COUNTA",
        "COUNTIF", "COUNTIFS", "COUNTBLANK", "ROUND", "ROUNDUP", "ROUNDDOWN", "INT", "ABS", "IF", "IFS", "IFERROR", "AND", "OR", "NOT",
        "VLOOKUP", "HLOOKUP", "XLOOKUP", "INDEX", "MATCH", "XMATCH", "LOOKUP", "CHOOSE", "TEXT", "LEFT", "RIGHT", "MID", "LEN", "TRIM",
        "UPPER", "LOWER", "PROPER", "CONCAT", "CONCATENATE", "TEXTJOIN", "VALUE", "TODAY", "NOW", "DATE", "YEAR", "MONTH", "DAY",
        "EOMONTH", "EDATE", "DATEDIF", "NETWORKDAYS", "WEEKDAY", "MEDIAN", "STDEV", "STDEV.S", "STDEV.P", "VAR", "LARGE", "SMALL", "RANK",
        "RANK.EQ", "PERCENTILE", "PERCENTRANK", "POWER", "SQRT", "MOD", "PMT", "FV", "PV", "NPV", "IRR", "RATE", "CEILING", "FLOOR",
        "SUBTOTAL", "AGGREGATE", "UNIQUE", "SORT", "FILTER", "SEQUENCE", "ISBLANK", "ISNUMBER", "ISERROR", "ISTEXT", "SWITCH", "LET",
        "TRANSPOSE", "OFFSET", "INDIRECT", "ROW", "ROWS", "COLUMN", "COLUMNS", "N", "EXACT", "FIND", "SEARCH", "SUBSTITUTE", "REPLACE",
        "GROWTH", "TREND", "FORECAST", "FORECAST.LINEAR", "CORREL", "SLOPE", "INTERCEPT", "PRODUCT", "MODE", "TRUE", "FALSE",
    )

    data class Issue(val sheet: String, val cell: String, val formula: String, val problem: String)
    data class Report(val formulas: Int, val issues: List<Issue>, val values: Map<String, Double?>)

    private val refRe = Regex("(?:(?:'([^']+)'|([A-Za-z0-9_]+))!)?\\$?([A-Z]{1,3})\\$?([0-9]{1,7})(?::\\$?([A-Z]{1,3})\\$?([0-9]{1,7}))?")
    private val funRe = Regex("([A-Z][A-Z0-9.]*)\\s*\\(")

    fun check(book: XBook): Report {
        val names = mutableSetOf<String>().let { used -> book.sheets.map { XlsxWriter.safeSheetName(it.name, used) } }
        val issues = mutableListOf<Issue>()
        var count = 0
        book.sheets.forEachIndexed { si, s ->
            val ncol = maxOf(s.cols.size, s.rows.maxOfOrNull { it.size } ?: 0)
            val nrow = s.rows.size + 1
            s.rows.forEachIndexed { ri, row ->
                row.forEachIndexed { ci, v ->
                    if (v !is String || !v.startsWith("=")) return@forEachIndexed
                    count++
                    val f = v.substring(1); val me = "${Cells.col(ci)}${ri + 2}"
                    fun bad(p: String) { issues += Issue(names[si], me, v, p) }
                    // brackets + quotes
                    var depth = 0; var inQ = false
                    for (ch in f) { if (ch == '"') inQ = !inQ; if (!inQ) { if (ch == '(') depth++; if (ch == ')') depth--; if (depth < 0) break } }
                    if (depth != 0) bad("brackets ( ) barabar nahi")
                    if (inQ) bad("quote \" band nahi hua")
                    val noStr = f.replace(Regex("\"[^\"]*\""), "\"\"")
                    funRe.findAll(noStr).forEach { m -> if (m.groupValues[1] !in KNOWN && !m.groupValues[1].startsWith("_XLFN")) bad("ghair-maloom function ${m.groupValues[1]}") }
                    if (noStr.contains("#REF") || noStr.contains("#NAME")) bad("formula mein #REF/#NAME")
                    refRe.findAll(noStr).forEach { m ->
                        val sheetName = m.groupValues[1].ifBlank { m.groupValues[2] }
                        val target = if (sheetName.isBlank()) si else names.indexOfFirst { it.equals(sheetName, true) }
                        if (sheetName.isNotBlank() && target < 0) { bad("sheet '$sheetName' mojood nahi"); return@forEach }
                        val ts = book.sheets[target]
                        val tc = maxOf(ts.cols.size, ts.rows.maxOfOrNull { it.size } ?: 0); val tr = ts.rows.size + 1
                        val c1 = Cells.colIndex(m.groupValues[3]); val r1 = m.groupValues[4].toInt()
                        val c2 = m.groupValues[5].ifBlank { null }?.let { Cells.colIndex(it) } ?: c1; val r2 = m.groupValues[6].ifBlank { null }?.toInt() ?: r1
                        if (maxOf(c1, c2) >= tc + 2 || maxOf(r1, r2) > tr + 2) bad("${m.value} data ke bahar hai (sheet mein $tr rows, $tc columns)")
                        if (target == si && ci in minOf(c1, c2)..maxOf(c1, c2) && (ri + 2) in minOf(r1, r2)..maxOf(r1, r2)) bad("cell khud ko hi count kar raha hai (circular)")
                    }
                    if (ncol == 0 || nrow == 0) bad("khali sheet")
                }
            }
        }
        val values = try { Eval(book, names).all() } catch (_: Exception) { emptyMap() }
        values.filterValues { it == null }.keys.forEach { } // not every formula can be calculated here; that's fine
        return Report(count, issues.distinct(), values)
    }

    /** Small evaluator for common formulas (SUM, AVERAGE, MIN, MAX, COUNT, ROUND, ABS, IF, IFERROR, + - * / ^). */
    private class Eval(val book: XBook, val names: List<String>) {
        private val memo = HashMap<String, Double?>(); private val busy = HashSet<String>()

        fun all(): Map<String, Double?> {
            val out = LinkedHashMap<String, Double?>()
            book.sheets.forEachIndexed { si, s -> s.rows.forEachIndexed { ri, r -> r.forEachIndexed { ci, v -> if (v is String && v.startsWith("=")) out["${names[si]}!${Cells.col(ci)}${ri + 2}"] = cell(si, ci, ri + 2) } } }
            return out
        }

        fun cell(si: Int, ci: Int, row: Int): Double? {
            val key = "$si:$ci:$row"
            memo[key]?.let { return it }; if (memo.containsKey(key)) return null
            if (!busy.add(key)) return null
            val v = book.sheets.getOrNull(si)?.rows?.getOrNull(row - 2)?.getOrNull(ci)
            val r: Double? = when {
                v == null -> 0.0
                v is Number -> v.toDouble()
                v is Boolean -> if (v) 1.0 else 0.0
                v is String && v.startsWith("=") -> try { P(this, si, v.substring(1)).parse() } catch (_: Exception) { null }
                else -> v.toString().replace(",", "").trim().toDoubleOrNull()
            }
            busy.remove(key); memo[key] = r; return r
        }

        fun isNumberCell(si: Int, ci: Int, row: Int): Boolean {
            val v = book.sheets.getOrNull(si)?.rows?.getOrNull(row - 2)?.getOrNull(ci) ?: return false
            return v is Number || (v is String && (v.startsWith("=") || v.replace(",", "").trim().toDoubleOrNull() != null))
        }
        fun sheetIndex(n: String) = names.indexOfFirst { it.equals(n, true) }
    }

    private class P(val e: Eval, val si: Int, val src: String) {
        var i = 0
        fun parse(): Double? { val v = cmp(); skip(); if (i < src.length) throw IllegalStateException("rest"); return v }
        fun skip() { while (i < src.length && src[i] == ' ') i++ }
        fun peek(s: String): Boolean { skip(); return src.startsWith(s, i) }
        fun cmp(): Double? {
            val a = add()
            for (op in listOf("<=", ">=", "<>", "=", "<", ">")) if (peek(op)) { i += op.length; val b = add() ?: return null; a ?: return null
                return if (when (op) { "<=" -> a <= b; ">=" -> a >= b; "<>" -> a != b; "=" -> a == b; "<" -> a < b; else -> a > b }) 1.0 else 0.0 }
            return a
        }
        fun add(): Double? { var a = mul(); while (true) { if (peek("+")) { i++; val b = mul(); a = if (a == null || b == null) null else a + b } else if (peek("-")) { i++; val b = mul(); a = if (a == null || b == null) null else a - b } else return a } }
        fun mul(): Double? { var a = pow(); while (true) { if (peek("*")) { i++; val b = pow(); a = if (a == null || b == null) null else a * b } else if (peek("/")) { i++; val b = pow(); a = if (a == null || b == null || b == 0.0) null else a / b } else return a } }
        fun pow(): Double? { val a = unary(); if (peek("^")) { i++; val b = pow(); return if (a == null || b == null) null else Math.pow(a, b) }; return a }
        fun unary(): Double? { if (peek("-")) { i++; return unary()?.let { -it } }; if (peek("+")) { i++; return unary() }; val v = atom(); if (peek("%")) { i++; return v?.div(100) }; return v }
        fun args(): List<String> {
            // raw argument texts (top-level commas)
            val out = mutableListOf<String>(); var depth = 0; var start = i; var inQ = false
            while (i < src.length) {
                val ch = src[i]
                if (ch == '"') inQ = !inQ
                if (!inQ) { if (ch == '(') depth++; if (ch == ')') { if (depth == 0) { out += src.substring(start, i); i++; return out.filter { it.isNotBlank() || out.size > 1 } }; depth-- }; if (ch == ',' && depth == 0) { out += src.substring(start, i); start = i + 1 } }
                i++
            }
            throw IllegalStateException("no )")
        }
        fun values(arg: String): List<Double>? {
            val m = Regex("^\\s*(?:(?:'([^']+)'|([A-Za-z0-9_]+))!)?\\$?([A-Z]{1,3})\\$?([0-9]+)(?::\\$?([A-Z]{1,3})\\$?([0-9]+))?\\s*$").find(arg)
            if (m != null) {
                val sn = m.groupValues[1].ifBlank { m.groupValues[2] }; val s = if (sn.isBlank()) si else e.sheetIndex(sn); if (s < 0) return null
                val c1 = Cells.colIndex(m.groupValues[3]); val r1 = m.groupValues[4].toInt()
                val c2 = m.groupValues[5].ifBlank { null }?.let { Cells.colIndex(it) } ?: c1; val r2 = m.groupValues[6].ifBlank { null }?.toInt() ?: r1
                val out = mutableListOf<Double>()
                for (c in minOf(c1, c2)..maxOf(c1, c2)) for (r in minOf(r1, r2)..maxOf(r1, r2)) if (e.isNumberCell(s, c, r)) out += (e.cell(s, c, r) ?: return null)
                return out
            }
            return P(e, si, arg).parse()?.let { listOf(it) }
        }
        fun atom(): Double? {
            skip()
            if (peek("(")) { i++; val v = cmp(); if (peek(")")) i++; return v }
            if (i < src.length && (src[i].isDigit() || src[i] == '.')) { val st = i; while (i < src.length && (src[i].isDigit() || src[i] == '.' || src[i] == 'E' || src[i] == 'e')) i++; return src.substring(st, i).toDoubleOrNull() }
            if (peek("\"")) { i++; while (i < src.length && src[i] != '"') i++; i++; return null }
            val m = Regex("^(?:(?:'([^']+)'|([A-Za-z0-9_]+))!)?\\$?([A-Z]{1,3})\\$?([0-9]+)(?![0-9(A-Za-z])").find(src.substring(i))
            if (m != null) {
                i += m.value.length
                val sn = m.groupValues[1].ifBlank { m.groupValues[2] }; val s = if (sn.isBlank()) si else e.sheetIndex(sn); if (s < 0) return null
                return e.cell(s, Cells.colIndex(m.groupValues[3]), m.groupValues[4].toInt())
            }
            val f = Regex("^([A-Z][A-Z0-9.]*)\\s*\\(").find(src.substring(i)) ?: run {
                val w = Regex("^(TRUE|FALSE)").find(src.substring(i)); if (w != null) { i += w.value.length; return if (w.value == "TRUE") 1.0 else 0.0 }
                throw IllegalStateException("?")
            }
            i += f.value.length
            val a = args()
            fun all(): List<Double>? { val o = mutableListOf<Double>(); for (x in a) o += (values(x) ?: return null); return o }
            return when (f.groupValues[1]) {
                "SUM" -> all()?.sum()
                "AVERAGE" -> all()?.let { if (it.isEmpty()) null else it.average() }
                "MIN" -> all()?.minOrNull(); "MAX" -> all()?.maxOrNull()
                "COUNT" -> all()?.size?.toDouble()
                "PRODUCT" -> all()?.fold(1.0) { x, y -> x * y }
                "ABS" -> values(a[0])?.firstOrNull()?.let { kotlin.math.abs(it) }
                "INT" -> values(a[0])?.firstOrNull()?.let { Math.floor(it) }
                "SQRT" -> values(a[0])?.firstOrNull()?.let { Math.sqrt(it) }
                "ROUND" -> { val x = values(a[0])?.firstOrNull(); val n = a.getOrNull(1)?.let { values(it)?.firstOrNull() } ?: 0.0; x?.let { val p = Math.pow(10.0, n); Math.round(it * p) / p } }
                "IF" -> { val c = values(a[0])?.firstOrNull() ?: return null; if (c != 0.0) a.getOrNull(1)?.let { values(it)?.firstOrNull() } ?: 1.0 else a.getOrNull(2)?.let { values(it)?.firstOrNull() } ?: 0.0 }
                "IFERROR" -> values(a[0])?.firstOrNull() ?: a.getOrNull(1)?.let { values(it)?.firstOrNull() }
                else -> null
            }
        }
    }
}
