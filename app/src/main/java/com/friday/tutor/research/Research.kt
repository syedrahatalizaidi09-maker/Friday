package com.friday.tutor.research

import com.friday.tutor.data.Prefs
import com.friday.tutor.live.ChatMsg
import com.friday.tutor.live.GeminiText
import com.friday.tutor.live.SessionProcessor
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Research with real sources: Google Search (always), plus PubMed studies and ClinicalTrials.gov trials for
 * medical / scientific questions. "deep" mode splits the question into parts and researches each one.
 */
object Research {
    data class Result(val title: String, val md: String, val sources: List<Pair<String, String>>)

    private val http = OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS).readTimeout(40, TimeUnit.SECONDS).build()
    private fun get(url: String): String = http.newCall(Request.Builder().url(url).header("User-Agent", "Friday/3 (personal research app)").build()).execute().use {
        if (!it.isSuccessful) throw Exception("HTTP ${it.code}"); it.body?.string().orEmpty()
    }
    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
    private fun today() = SimpleDateFormat("d MMMM yyyy", Locale.ENGLISH).format(Date())

    data class Ref(val title: String, val meta: String, val url: String, val abstract: String = "")

    fun pubmed(q: String, n: Int = 8): List<Ref> = try {
        val ids = JSONObject(get("https://eutils.ncbi.nlm.nih.gov/entrez/eutils/esearch.fcgi?db=pubmed&retmode=json&sort=relevance&retmax=$n&term=${enc(q)}"))
            .optJSONObject("esearchresult")?.optJSONArray("idlist") ?: JSONArray()
        val list = (0 until ids.length()).map { ids.getString(it) }
        if (list.isEmpty()) emptyList() else {
            val sum = JSONObject(get("https://eutils.ncbi.nlm.nih.gov/entrez/eutils/esummary.fcgi?db=pubmed&retmode=json&id=${list.joinToString(",")}")).optJSONObject("result") ?: JSONObject()
            val abs = try { get("https://eutils.ncbi.nlm.nih.gov/entrez/eutils/efetch.fcgi?db=pubmed&rettype=abstract&retmode=text&id=${list.take(5).joinToString(",")}") } catch (_: Exception) { "" }
            val blocks = abs.split(Regex("\n\\s*\n(?=\\d+\\. )"))
            list.mapIndexedNotNull { i, id ->
                val o = sum.optJSONObject(id) ?: return@mapIndexedNotNull null
                val au = o.optJSONArray("authors")?.optJSONObject(0)?.optString("name").orEmpty()
                Ref(o.optString("title").trimEnd('.'), "${o.optString("fulljournalname").ifBlank { o.optString("source") }} · ${o.optString("pubdate").take(4)}${if (au.isNotBlank()) " · $au et al." else ""}",
                    "https://pubmed.ncbi.nlm.nih.gov/$id/", blocks.getOrNull(i)?.take(2500).orEmpty())
            }
        }
    } catch (_: Exception) { emptyList() }

    fun trials(q: String, n: Int = 6): List<Ref> = try {
        val st = JSONObject(get("https://clinicaltrials.gov/api/v2/studies?format=json&pageSize=$n&query.term=${enc(q)}")).optJSONArray("studies") ?: JSONArray()
        (0 until st.length()).mapNotNull { st.optJSONObject(it)?.optJSONObject("protocolSection") }.map { p ->
            val id = p.optJSONObject("identificationModule"); val s = p.optJSONObject("statusModule"); val d = p.optJSONObject("designModule")
            val nct = id?.optString("nctId").orEmpty()
            val phases = d?.optJSONArray("phases")?.let { a -> (0 until a.length()).joinToString("/") { a.getString(it) } }.orEmpty()
            Ref(id?.optString("briefTitle").orEmpty(), "Trial $nct · ${s?.optString("overallStatus").orEmpty()}${if (phases.isNotBlank()) " · $phases" else ""} · start ${s?.optJSONObject("startDateStruct")?.optString("date").orEmpty()}",
                "https://clinicaltrials.gov/study/$nct", p.optJSONObject("descriptionModule")?.optString("briefSummary")?.take(1500).orEmpty())
        }
    } catch (_: Exception) { emptyList() }

    private fun ask(p: Prefs, system: String, user: String, json: Boolean = false, search: Boolean = true) =
        GeminiText.generateSmart(p.apiKey, SessionProcessor.textModels(p), system, listOf(ChatMsg(true, user)), json = json, search = search)

    private const val SYSTEM = "You are Friday, a careful researcher. Use only what you can support with sources; say clearly when evidence is weak, mixed or missing. No flattery, no filler. Write Urdu only in Roman letters."

    /** mode: general | medical | deep */
    fun run(p: Prefs, question: String, mode: String, step: (String) -> Unit = {}): Result {
        val sources = mutableListOf<Pair<String, String>>()
        val material = StringBuilder()
        val medical = mode == "medical"
        if (medical) {
            step("🔎 Studies dhoond rahi hun (PubMed, ClinicalTrials.gov)…")
            val q = try { ask(p, "Return only a short English search query.", "Turn this into a concise English PubMed search query (key terms only): $question", search = false).text.lines().first().trim('"', ' ') } catch (_: Exception) { question }
            val pm = pubmed(q); val ct = trials(q)
            if (pm.isNotEmpty()) material.append("PUBMED STUDIES:\n" + pm.mapIndexed { i, r -> "[P${i + 1}] ${r.title} — ${r.meta} — ${r.url}\n${r.abstract}" }.joinToString("\n\n") + "\n\n")
            if (ct.isNotEmpty()) material.append("CLINICAL TRIALS:\n" + ct.mapIndexed { i, r -> "[T${i + 1}] ${r.title} — ${r.meta} — ${r.url}\n${r.abstract}" }.joinToString("\n\n") + "\n\n")
            pm.forEach { sources += "${it.title} (${it.meta})" to it.url }; ct.forEach { sources += "${it.title} (${it.meta})" to it.url }
        }
        if (mode == "deep") {
            step("🧭 Sawal ke hisse bana rahi hun…")
            val parts = try {
                val o = JSONObject(ask(p, SYSTEM, "Split this research question into 4-6 focused sub-questions that together answer it fully. Return JSON {\"parts\":[\"...\"]}.\nQuestion: $question", json = true, search = false).text)
                o.optJSONArray("parts")?.let { a -> (0 until a.length()).map { a.getString(it) } } ?: emptyList()
            } catch (_: Exception) { emptyList() }
            parts.take(6).forEachIndexed { i, sub ->
                step("🌐 Research ${i + 1}/${parts.size.coerceAtMost(6)}: ${sub.take(60)}")
                try {
                    val r = ask(p, SYSTEM, "Today is ${today()}. Research on the web and answer with facts, numbers and dates: $sub")
                    material.append("PART ${i + 1}: $sub\n${r.text}\n\n"); sources += r.sources
                } catch (_: Exception) { }
            }
        }
        step("✍️ Summary likh rahi hun…")
        val prompt = """Today is ${today()}. Research question: $question

${if (material.isNotEmpty()) "MATERIAL ALREADY FOUND (cite as [P1], [T1] etc. where used):\n$material" else ""}
Also search the web for the latest information. Then write the answer in Markdown:
# <short title>
## Seedha jawab
(3-5 lines, plain words)
## Research kya kehti hai
(key findings with numbers, dates and the study/source behind each)
## Saboot kitna mazboot hai
(evidence quality: type of studies, size, consistency, conflicts of interest; be honest if weak)
## Abhi kya pata nahi
## Aasaan alfaaz mein (Roman Urdu)
${if (medical) "## Zaroori\nOne line: this is research information, not medical advice; for treatment decisions ask a qualified doctor." else ""}
Keep it accurate; never invent studies or numbers."""
        val r = ask(p, SYSTEM, prompt)
        sources += r.sources
        val title = r.text.lines().firstOrNull { it.startsWith("# ") }?.removePrefix("# ")?.trim() ?: question.take(60)
        return Result(title, r.text, sources.distinctBy { it.second })
    }
}
