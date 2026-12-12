package com.friday.tutor.live

import android.content.Context
import com.friday.tutor.data.Prefs
import com.friday.tutor.data.Profile
import com.friday.tutor.data.ProfileStore
import com.friday.tutor.data.Prompts
import com.friday.tutor.data.Report
import org.json.JSONObject

object ReportGenerator {

    /** Analyses a conversation, updates the learner profile and returns the report. Blocking. */
    fun run(ctx: Context, lines: List<Line>, minutes: Int, mode: String): Report? {
        val userLines = lines.count { it.fromUser && it.text.isNotBlank() }
        if (userLines < 2) return null
        val prefs = Prefs(ctx)
        val profile = ProfileStore.load(ctx)
        val transcript = lines.joinToString("\n") { (if (it.fromUser) "Learner: " else "Friday: ") + it.text.trim() }
            .takeLast(60_000)
        val raw = GeminiText.generate(
            prefs.apiKey, prefs.textModel,
            "You analyse English conversations and reply with JSON only.",
            listOf(ChatMsg(true, Prompts.report(profile, transcript))),
            json = true,
        )
        val report = parse(raw) ?: return null
        val name = try { JSONObject(clean(raw)).optString("name") } catch (_: Exception) { "" }
        var updated: Profile = ProfileStore.merge(profile, report, minutes, mode, onboardedNow = userLines >= 3)
        if (updated.name.isBlank() && name.isNotBlank()) updated = updated.copy(name = name)
        ProfileStore.save(ctx, updated)
        return report
    }

    private fun clean(raw: String): String {
        val s = raw.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        val a = s.indexOf('{'); val b = s.lastIndexOf('}')
        return if (a >= 0 && b > a) s.substring(a, b + 1) else s
    }

    fun parse(raw: String): Report? = try {
        val o = JSONObject(clean(raw))
        val now = System.currentTimeMillis()
        fun strs(k: String) = o.optJSONArray(k)?.let { a -> (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() } } ?: emptyList()
        Report(
            summary = o.optString("summary"),
            scores = ProfileStore.scoresFrom(o.optJSONObject("scores")),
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
    } catch (e: Exception) {
        null
    }
}
