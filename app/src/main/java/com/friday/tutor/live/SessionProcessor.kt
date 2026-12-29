package com.friday.tutor.live

import android.content.Context
import com.friday.tutor.data.MemoryStore
import com.friday.tutor.data.Prefs
import com.friday.tutor.data.Profile
import com.friday.tutor.data.ProfileStore
import com.friday.tutor.data.Prompts
import com.friday.tutor.data.Report
import com.friday.tutor.data.SessionRecord
import com.friday.tutor.data.SessionStore
import org.json.JSONObject

/**
 * After every call/chat: saves the transcript, updates long-term memory and (if English was used)
 * creates the English report. The transcript is saved FIRST so nothing is lost even if the AI fails.
 */
object SessionProcessor {

    fun textModels(prefs: Prefs) = (listOf("gemini-helium", prefs.textModel) + Prefs.TEXT_MODELS).distinct()

    /** Blocking. Returns the report (null if nothing to analyse). Throws on AI errors (transcript is still saved). */
    fun run(ctx: Context, lines: List<Line>, minutes: Int, mode: String, existing: SessionRecord? = null): Report? {
        val id = existing?.id ?: System.currentTimeMillis().toString()
        val ls = lines.filter { it.text.isNotBlank() }.map { it.fromUser to it.text.trim() }
        if (ls.none { it.first }) return null
        val record = SessionRecord(id, existing?.date ?: System.currentTimeMillis(), mode, minutes, ls)
        SessionStore.save(ctx, record)

        val prefs = Prefs(ctx)
        val profile = ProfileStore.load(ctx)
        val transcript = ls.joinToString("\n") { (if (it.first) "User: " else "Friday: ") + it.second }.takeLast(80_000)
        val raw = GeminiText.generateSmart(
            prefs.apiKey, textModels(prefs),
            "You analyse conversations and reply with JSON only.",
            listOf(ChatMsg(true, Prompts.sessionAnalysis(profile, MemoryStore.promptBlock(ctx, 6000), transcript))),
            json = true,
        ).text
        val o = JSONObject(clean(raw))

        // 1) long-term memory
        val saved = mutableListOf<String>()
        o.optJSONArray("memories")?.let { a ->
            for (i in 0 until a.length()) {
                val m = a.optJSONObject(i) ?: continue
                val text = m.optString("text")
                if (text.isNotBlank()) {
                    MemoryStore.remember(ctx, m.optString("category"), text)
                    saved.add(text)
                }
            }
        }

        // 2) English report
        val now = System.currentTimeMillis()
        fun strs(k: String) = o.optJSONArray(k)?.let { a -> (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() } } ?: emptyList()
        val englishUsed = o.optBoolean("english_used", true)
        val report = Report(
            summary = o.optString("summary"),
            title = o.optString("title"),
            memoriesSaved = saved,
            sessionId = id,
            scores = if (englishUsed) ProfileStore.scoresFrom(o.optJSONObject("scores")) else null,
            mistakes = ProfileStore.mistakesFrom(o.optJSONArray("mistakes"), now),
            vocab = ProfileStore.vocabFrom(o.optJSONArray("vocabulary"), now),
            pronunciation = ProfileStore.pronFrom(o.optJSONArray("pronunciation")),
            interests = strs("interests"),
            facts = strs("facts"),
            weakAreas = strs("weakAreas"),
            practice = strs("practice"),
            nextFocus = o.optString("nextFocus"),
            level = o.optString("level"),
        )
        if (existing == null) {
            var updated: Profile = ProfileStore.merge(profile, report, minutes, mode, onboardedNow = true)
            val name = o.optString("name")
            if (updated.name.isBlank() && name.isNotBlank()) updated = updated.copy(name = name)
            ProfileStore.save(ctx, updated)
        }

        SessionStore.save(ctx, record.copy(summary = report.summary, reportJson = o.toString()))
        return report
    }

    /** Rebuilds a Report from a saved session. */
    fun reportOf(s: SessionRecord): Report? {
        if (s.reportJson.isBlank()) return null
        return try {
            val o = JSONObject(s.reportJson)
            fun strs(k: String) = o.optJSONArray(k)?.let { a -> (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() } } ?: emptyList()
            Report(
                summary = o.optString("summary"), title = o.optString("title"), sessionId = s.id,
                memoriesSaved = o.optJSONArray("memories")?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it)?.optString("text") } } ?: emptyList(),
                scores = if (o.optBoolean("english_used", true)) ProfileStore.scoresFrom(o.optJSONObject("scores")) else null,
                mistakes = ProfileStore.mistakesFrom(o.optJSONArray("mistakes"), s.date),
                vocab = ProfileStore.vocabFrom(o.optJSONArray("vocabulary"), s.date),
                pronunciation = ProfileStore.pronFrom(o.optJSONArray("pronunciation")),
                interests = strs("interests"), facts = strs("facts"), weakAreas = strs("weakAreas"),
                practice = strs("practice"), nextFocus = o.optString("nextFocus"), level = o.optString("level"),
            )
        } catch (e: Exception) { null }
    }

    private fun clean(raw: String): String {
        val s = raw.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        val a = s.indexOf('{'); val b = s.lastIndexOf('}')
        return if (a >= 0 && b > a) s.substring(a, b + 1) else s
    }
}
