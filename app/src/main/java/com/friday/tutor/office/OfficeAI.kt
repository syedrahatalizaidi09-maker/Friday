package com.friday.tutor.office

import android.content.Context
import com.friday.tutor.data.Prefs
import com.friday.tutor.live.ChatMsg
import com.friday.tutor.live.GeminiText
import com.friday.tutor.live.SessionProcessor
import com.friday.tutor.export.DocxWriter
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * Office work: read uploaded files, make Word / Excel / PowerPoint in the user's style,
 * then RE-CHECK the result (local formula check + a second strict AI review that compares with the source)
 * and fix what it finds before the file is handed over.
 */
object OfficeAI {
    private fun models(p: Prefs) = SessionProcessor.textModels(p)

    private fun ask(p: Prefs, system: String, user: String, json: Boolean, file: Pair<ByteArray, String>? = null, search: Boolean = false): String =
        GeminiText.generateSmart(p.apiKey, models(p), system, listOf(ChatMsg(true, user, fileBytes = file?.first, fileMime = file?.second)), json = json, search = search).text

    private fun obj(s: String): JSONObject {
        val t = s.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        return try { JSONObject(t) } catch (e: Exception) { JSONObject(t.substring(t.indexOf('{'), t.lastIndexOf('}') + 1)) }
    }

    // ---------------- upload ----------------

    fun import(ctx: Context, p: Prefs, name: String, mime: String?, bytes: ByteArray): OfficeDoc {
        val r = Readers.read(name, mime, bytes)
        val text = when (r.kind) {
            "old" -> throw Exception("Purani .doc/.xls/.ppt file hai. Isko Word/Excel/PowerPoint mein 'Save as' .docx/.xlsx/.pptx kar ke dobara upload karein.")
            "pdf", "image" -> {
                val m = if (r.kind == "pdf") "application/pdf" else mime ?: "image/jpeg"
                ask(p, "You turn documents into faithful text. Never summarise, never add anything.",
                    "Write out ALL the content of this ${if (r.kind == "pdf") "PDF" else "image"} as Markdown: headings, paragraphs, bullet lists, and every table as a Markdown table with exact numbers. Keep the original language (Urdu in Roman letters).",
                    false, bytes to m)
            }
            else -> r.text
        }
        if (text.isBlank()) throw Exception("Is file mein parhne layak text nahi mila.")
        return OfficeStore.saveDoc(ctx, name, r.kind, text, bytes.size.toLong(), bytes.takeIf { it.size < 25_000_000 })
    }

    // ---------------- style learning ----------------

    /** Learns from a sample of the user's own work or from feedback, and keeps a short style guide. */
    fun learnStyle(ctx: Context, p: Prefs, material: String, what: String) {
        val old = OfficeStore.style(ctx)
        val g = ask(p, "You keep a short, practical style guide describing how ONE person likes office work done.",
            """Current style guide (may be empty):
$old

New $what:
${material.take(30000)}

Update the style guide: max 25 short bullet rules (structure, headings, tone, language mix, length, how numbers/currency/dates are written, table and chart habits, slide design and colours, what they dislike). Keep rules that still hold, change ones the new material contradicts. Only state what the material really shows. Return only the bullet list.""", false)
        if (g.isNotBlank()) OfficeStore.saveStyle(ctx, g.trim())
    }

    // ---------------- make ----------------

    private fun sources(docs: List<OfficeDoc>, max: Int = 90_000): String {
        if (docs.isEmpty()) return "(no files)"
        val each = max / docs.size
        return docs.joinToString("\n\n") { d -> "=== FILE: ${d.name} (${d.kind}) ===\n" + d.text.take(each) + if (d.text.length > each) "\n…(cut)" else "" }
    }

    private const val RULES_COMMON = """
- Use ONLY facts and numbers from the source files and the request. Never invent data. If something needed is missing, leave it out or mark it "?" and list it in "doubts".
- Write Urdu only in Roman Urdu. Match the user's style guide when given.
- Return ONLY JSON, no extra text."""

    private val EXCEL = """Create an Excel workbook spec as JSON:
{"kind":"excel","title":"...","sheets":[{"name":"<=31 chars","columns":[{"header":"...","format":"text|int|dec|money|pct|date","width":0}],"rows":[[cell,...],...]}],"summary":"what you built, 2-4 lines","doubts":["..."]}
Rules:
- Row 1 of each sheet = the column headers (written by the app). Your first row in "rows" is Excel row 2. Formulas must use these exact addresses.
- EVERY calculated value (totals, averages, %, growth, differences, ranks, lookups) must be a formula string starting with "=" that references cells, e.g. "=SUM(B2:B9)", "=IFERROR((D2-C2)/C2,0)", "=VLOOKUP(A2,'Price List'!A:B,2,FALSE)". Never type a calculated number by hand.
- Numbers as numbers (no commas, no "Rs"), percentages as fractions (0.12) with format "pct", dates as "YYYY-MM-DD" with format "date".
- Put a total row with the word "Total" in column A when it makes sense. Use IFERROR around divisions. Use advanced functions (SUMIFS, COUNTIFS, XLOOKUP/VLOOKUP, INDEX/MATCH, IF, ROUND, AVERAGEIFS, RANK) when they fit.
- Add a "Summary" sheet with the key results as formulas referencing the data sheets when there is more than one sheet of data.$RULES_COMMON"""

    private val PPT = """Create a PowerPoint deck spec as JSON:
{"kind":"ppt","title":"...","theme":"dark|light|corporate|green|royal","footer":"short footer","slides":[{"layout":"title|section|bullets|two|kpi|table|chart|quote|closing","title":"...","subtitle":"","bullets":[],"leftTitle":"","left":[],"rightTitle":"","right":[],"kpis":[{"label":"","value":"","note":""}],"table":[["header",...],["row",...]],"chart":{"type":"bar|line|pie","labels":[],"series":[{"name":"","values":[numbers]}],"unit":"Rs|%|"},"note":"one key takeaway"}],"summary":"...","doubts":["..."]}
Design like the best modern AI deck tools: one clear message per slide (the title says the insight, e.g. "Karachi grew 25% in Q4" not "Sales"), a story flow (title → key numbers (kpi) → insights → charts/tables → recommendations/next steps → closing), max 5-6 bullets of max ~14 words, use kpi slides for headline numbers, charts whenever there are numbers over time or between groups, tables for detail (max 12 rows), "two" for comparisons (before/after, strengths/gaps), "note" for the takeaway. Default 8-14 slides unless the user asks otherwise. Choose the theme from the user's request/style (default "dark" for pitches, "corporate" for company reports).$RULES_COMMON"""

    private val WORD = """Create a Word document spec as JSON:
{"kind":"word","title":"...","markdown":"full document in Markdown: # / ## / ### headings, paragraphs, - bullets, Markdown tables | a | b | with header row","summary":"...","doubts":["..."]}
Write a complete, well-structured, professional document (executive summary first when it is a report), with tables for any data, and exact numbers from the sources.$RULES_COMMON"""

    private fun guideFor(kind: String) = when (kind) { "excel" -> EXCEL; "ppt" -> PPT; else -> WORD }

    data class Made(val job: OfficeJob, val file: File)

    fun make(ctx: Context, p: Prefs, kind: String, request: String, docs: List<OfficeDoc>, previous: OfficeJob? = null, step: (String) -> Unit): Made {
        val style = OfficeStore.style(ctx)
        val system = "You are Friday, an expert analyst and office specialist (Excel modelling, reports, presentations). You are precise and honest: correctness beats looking good."
        val base = """USER REQUEST:
$request

USER'S STYLE GUIDE (follow it):
${style.ifBlank { "(not learned yet – use clean professional style)" }}

SOURCE FILES:
${sources(docs)}
"""
        step(if (previous == null) "✍️ Bana rahi hun…" else "✍️ Tabdeeli kar rahi hun…")
        val firstPrompt = if (previous == null) base + "\n" + guideFor(kind)
        else base + "\nPREVIOUS VERSION (JSON):\n${previous.spec.take(60000)}\n\nApply the user's new request to the previous version and return the COMPLETE updated JSON in the same format.\n" + guideFor(kind)
        var spec = obj(ask(p, system, firstPrompt, true))
        spec.put("kind", kind)

        // ---- recheck: local checks + strict reviewer, up to 2 rounds ----
        val log = mutableListOf<String>()
        var fixedCount = 0
        var remaining: List<String> = emptyList()
        var reviewDoubts: List<String> = emptyList()
        for (round in 1..2) {
            step("🔍 Recheck ${round}/2…")
            val local = localCheck(kind, spec)
            val review = obj(ask(p, "You are a strict senior reviewer. You find real mistakes; you do not praise.",
                """Check this ${kindName(kind)} carefully against the request and the source files.

REQUEST: $request
STYLE GUIDE: ${style.ifBlank { "-" }}
SOURCE FILES:
${sources(docs, 60_000)}

PRODUCED JSON:
${spec.toString().take(60000)}

AUTOMATIC CHECK RESULTS:
${local.text}

Find: numbers that differ from the source, invented data, missing things the user asked for, wrong formulas or wrong logic (e.g. growth direction, wrong range, totals that skip rows), totals that don't match, unclear titles, spelling, things against the style guide, slides overloaded with text.
Return JSON: {"issues":[{"where":"sheet/cell or slide no. or section","problem":"...","fix":"..."}],"fixed":<the COMPLETE corrected JSON in the same format, or null if there are no issues>,"doubts":["things you could not verify"]}""", true))
            val issues = review.optJSONArray("issues") ?: JSONArray()
            reviewDoubts = strings(review.optJSONArray("doubts"))
            val fixed = review.optJSONObject("fixed")
            if (issues.length() == 0 && local.problems.isEmpty()) { log += "Round $round: koi ghalti nahi mili"; remaining = emptyList(); break }
            for (i in 0 until issues.length()) issues.optJSONObject(i)?.let { log += "• ${it.optString("where")}: ${it.optString("problem")} → ${it.optString("fix")}" }
            local.problems.forEach { log += "• $it" }
            if (fixed != null) { fixed.put("kind", kind); spec = fixed; fixedCount += issues.length() + local.problems.size }
            remaining = localCheck(kind, spec).problems
            if (fixed == null) break
        }
        val final = localCheck(kind, spec)
        step("📄 File bana rahi hun…")
        val title = spec.optString("title").ifBlank { request.take(50) }
        val check = buildString {
            append("**Recheck report**\n")
            append(final.summary).append('\n')
            if (fixedCount > 0) append("🛠 Review mein ${fixedCount} cheezein pakri gayin aur theek ki gayin:\n")
            log.take(20).forEach { append(it).append('\n') }
            if (remaining.isNotEmpty()) { append("⚠️ Abhi bhi baqi (khud dekh lein):\n"); remaining.take(10).forEach { append("• ").append(it).append('\n') } }
            val doubts = (strings(spec.optJSONArray("doubts")) + reviewDoubts).distinct()
            if (doubts.isNotEmpty()) { append("❓ Jo main confirm nahi kar saki:\n"); doubts.take(8).forEach { append("• ").append(it).append('\n') } }
            if (remaining.isEmpty() && doubts.isEmpty()) append("✅ Sab check ho gaya.\n")
            append("\n_Note: AI review ghaltiyan kaafi kam karta hai, lekin zaroori numbers ek nazar khud bhi dekh lein._")
        }
        val job = OfficeJob(previous?.id ?: UUID.randomUUID().toString().take(12), title, kind,
            if (previous == null) request else previous.request + "\n→ " + request, docs.map { it.id }, spec.toString(), check,
            System.currentTimeMillis(), (previous?.version ?: 0) + 1)
        OfficeStore.saveJob(ctx, job)
        if (previous != null && request.length > 8) try { learnStyle(ctx, p, request, "feedback / change request from the user") } catch (_: Exception) { }
        return Made(job, buildFile(ctx, job))
    }

    private fun kindName(k: String) = when (k) { "excel" -> "Excel workbook"; "ppt" -> "PowerPoint deck"; else -> "Word document" }
    private fun strings(a: JSONArray?) = if (a == null) emptyList() else (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() }

    data class Local(val problems: List<String>, val summary: String, val text: String)

    private fun localCheck(kind: String, spec: JSONObject): Local = when (kind) {
        "excel" -> {
            val book = toBook(spec); val r = FormulaCheck.check(book)
            val p = r.issues.map { "${it.sheet}!${it.cell} ${it.formula}: ${it.problem}" }
            val calc = r.values.entries.take(60).joinToString("\n") { (k, v) -> "$k = ${v?.let { String.format("%.4f", it) } ?: "(app can't calculate this one)"}" }
            Local(p, "🧮 ${r.formulas} formulas check kiye, ${book.sheets.size} sheets, ${book.sheets.sumOf { it.rows.size }} rows · formula ghaltiyan: ${p.size}",
                "Formula problems: ${if (p.isEmpty()) "none" else p.joinToString("; ")}\nCalculated values (use them to cross-check totals with the source):\n$calc")
        }
        "ppt" -> {
            val d = toDeck(spec); val p = mutableListOf<String>()
            d.slides.forEachIndexed { i, s ->
                if (s.title.isBlank()) p += "Slide ${i + 1}: title khali"
                if (s.bullets.size > 8) p += "Slide ${i + 1}: ${s.bullets.size} bullets (zyada)"
                if (s.layout == "chart" && (s.chart == null || s.chart.labels.isEmpty() || s.chart.series.isEmpty())) p += "Slide ${i + 1}: chart ka data khali"
                s.chart?.let { c -> c.series.forEach { (n, v) -> if (v.size != c.labels.size) p += "Slide ${i + 1}: chart '$n' mein ${v.size} values, ${c.labels.size} labels" } }
                if (s.layout == "table" && s.table.size < 2) p += "Slide ${i + 1}: table khali"
            }
            Local(p, "🖼 ${d.slides.size} slides check kiye · design ghaltiyan: ${p.size}", "Problems: ${if (p.isEmpty()) "none" else p.joinToString("; ")}")
        }
        else -> {
            val md = spec.optString("markdown"); val p = mutableListOf<String>()
            if (md.length < 200) p += "Document bohat chhota hai"
            Regex("\\|[^\\n]*\\|").findAll(md).count().let { }
            Local(p, "📝 ${md.split(Regex("\\s+")).size} alfaaz, ${Regex("(?m)^#{1,3} ").findAll(md).count()} headings, ${Regex("(?m)^\\|").findAll(md).count()} table rows check kiye", "Problems: ${if (p.isEmpty()) "none" else p.joinToString("; ")}")
        }
    }

    // ---------------- JSON → model ----------------

    private fun cell(v: Any?): Any? = when (v) { null, JSONObject.NULL -> null; is Number -> v.toDouble(); is Boolean -> v; else -> v.toString() }

    fun toBook(o: JSONObject): XBook {
        val sh = o.optJSONArray("sheets") ?: JSONArray()
        return XBook((0 until sh.length()).mapNotNull { sh.optJSONObject(it) }.map { s ->
            val cols = s.optJSONArray("columns") ?: JSONArray()
            val rows = s.optJSONArray("rows") ?: JSONArray()
            XSheet(s.optString("name", "Sheet"),
                (0 until cols.length()).map { i -> val c = cols.opt(i); if (c is JSONObject) XCol(c.optString("header"), c.optDouble("width", 0.0).let { if (it.isNaN()) 0.0 else it }, c.optString("format")) else XCol(c.toString()) },
                (0 until rows.length()).map { i -> val r = rows.optJSONArray(i) ?: JSONArray(); (0 until r.length()).map { cell(r.opt(it)) } })
        })
    }

    private fun list(a: JSONArray?) = strings(a)

    fun toDeck(o: JSONObject): PDeck {
        val sl = o.optJSONArray("slides") ?: JSONArray()
        return PDeck(o.optString("title"), o.optString("theme", "dark"), (0 until sl.length()).mapNotNull { sl.optJSONObject(it) }.map { s ->
            val k = s.optJSONArray("kpis") ?: JSONArray()
            val t = s.optJSONArray("table") ?: JSONArray()
            val c = s.optJSONObject("chart")
            PSlide(s.optString("layout", "bullets"), s.optString("title"), s.optString("subtitle"), list(s.optJSONArray("bullets")),
                s.optString("leftTitle"), list(s.optJSONArray("left")), s.optString("rightTitle"), list(s.optJSONArray("right")),
                (0 until k.length()).mapNotNull { k.optJSONObject(it) }.map { PKpi(it.optString("label"), it.optString("value"), it.optString("note")) },
                (0 until t.length()).map { i -> val r = t.optJSONArray(i) ?: JSONArray(); (0 until r.length()).map { r.opt(it)?.toString() ?: "" } },
                c?.let { ch ->
                    val ser = ch.optJSONArray("series") ?: JSONArray()
                    PChart(ch.optString("type", "bar"), list(ch.optJSONArray("labels")),
                        (0 until ser.length()).mapNotNull { ser.optJSONObject(it) }.map { x -> val v = x.optJSONArray("values") ?: JSONArray(); x.optString("name") to (0 until v.length()).map { v.optDouble(it, 0.0) } },
                        ch.optString("unit"))
                }, s.optString("note"))
        }, o.optString("footer"))
    }

    fun ext(kind: String) = when (kind) { "excel" -> "xlsx"; "ppt" -> "pptx"; else -> "docx" }
    fun mime(kind: String) = when (kind) {
        "excel" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        "ppt" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
        else -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
    }

    fun buildFile(ctx: Context, job: OfficeJob): File {
        val o = JSONObject(job.spec)
        val bytes = when (job.kind) {
            "excel" -> XlsxWriter.build(toBook(o))
            "ppt" -> PptxWriter.build(toDeck(o))
            else -> DocxWriter.build(job.title, o.optString("markdown"))
        }
        val safe = job.title.replace(Regex("[^\\p{L}\\p{N} _.-]"), " ").replace(Regex("\\s+"), " ").trim().take(50).ifBlank { "Friday" }
        OfficeStore.outDir(ctx).listFiles()?.filter { it.name.startsWith(job.id) }?.forEach { it.delete() }
        val f = File(OfficeStore.outDir(ctx), "${job.id} $safe v${job.version}.${ext(job.kind)}")
        f.writeBytes(bytes)
        return f
    }
}
