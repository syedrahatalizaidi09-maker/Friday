package com.friday.tutor.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class Mistake(val said: String, val correct: String, val type: String, val tip: String, val date: Long,
                   val wrong: String = "", val avoid: String = "")
data class VocabItem(val word: String, val meaning: String, val example: String, val date: Long)
data class PronItem(val word: String, val tip: String)
data class Scores(val grammar: Int, val vocabulary: Int, val fluency: Int, val pronunciation: Int) {
    val average: Int get() = (grammar + vocabulary + fluency + pronunciation) / 4
}
data class SessionLog(val date: Long, val minutes: Int, val mode: String, val scores: Scores?, val mistakes: Int, val summary: String)

/** Everything Friday learns about the learner. Stored as JSON in the app's private folder. */
data class Profile(
    val name: String = "",
    val onboarded: Boolean = false,
    val level: String = "",
    val interests: List<String> = emptyList(),
    val facts: List<String> = emptyList(),
    val weakAreas: List<String> = emptyList(),
    val nextFocus: String = "",
    val mistakes: List<Mistake> = emptyList(),
    val vocab: List<VocabItem> = emptyList(),
    val pronunciation: List<PronItem> = emptyList(),
    val practice: List<String> = emptyList(),
    val sessions: List<SessionLog> = emptyList(),
)

/** One post-session report from the AI. */
data class Report(
    val summary: String,
    val title: String = "",
    val memoriesSaved: List<String> = emptyList(),
    val sessionId: String = "",
    val scores: Scores?,
    val mistakes: List<Mistake>,
    val vocab: List<VocabItem>,
    val pronunciation: List<PronItem>,
    val interests: List<String>,
    val facts: List<String>,
    val weakAreas: List<String>,
    val practice: List<String>,
    val nextFocus: String,
    val level: String,
)

object ProfileStore {
    private fun file(ctx: Context) = File(ctx.filesDir, "profile.json")

    @Synchronized
    fun load(ctx: Context): Profile = try {
        val f = file(ctx)
        if (f.exists()) fromJson(JSONObject(f.readText())) else Profile()
    } catch (e: Exception) {
        Profile()
    }

    @Synchronized
    fun save(ctx: Context, p: Profile) {
        try { file(ctx).writeText(toJson(p).toString()) } catch (_: Exception) {}
    }

    fun reset(ctx: Context) {
        try { file(ctx).delete() } catch (_: Exception) {}
    }

    /** Merges a new report into the profile (keeps lists short and de-duplicated). */
    fun merge(p: Profile, r: Report, minutes: Int, mode: String, onboardedNow: Boolean): Profile {
        val now = System.currentTimeMillis()
        fun mergeStrings(old: List<String>, new: List<String>, max: Int) =
            (new + old).map { it.trim() }.filter { it.isNotEmpty() }
                .distinctBy { it.lowercase() }.take(max)
        return p.copy(
            onboarded = p.onboarded || onboardedNow,
            level = r.level.ifBlank { p.level },
            interests = mergeStrings(p.interests, r.interests, 25),
            facts = mergeStrings(p.facts, r.facts, 30),
            weakAreas = mergeStrings(p.weakAreas, r.weakAreas, 10),
            nextFocus = r.nextFocus.ifBlank { p.nextFocus },
            mistakes = (r.mistakes + p.mistakes).distinctBy { it.said.lowercase() }.take(80),
            vocab = (r.vocab + p.vocab).distinctBy { it.word.lowercase() }.take(300),
            pronunciation = (r.pronunciation + p.pronunciation).distinctBy { it.word.lowercase() }.take(60),
            practice = mergeStrings(p.practice, r.practice, 60),
            sessions = (listOf(SessionLog(now, minutes, mode, r.scores, r.mistakes.size, r.summary)) + p.sessions).take(200),
        )
    }

    // ---------------------------------------------------------------- JSON

    private fun strings(a: JSONArray?): List<String> =
        if (a == null) emptyList() else (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() }

    private fun arr(list: List<String>) = JSONArray().apply { list.forEach { put(it) } }

    fun scoresFrom(o: JSONObject?): Scores? = o?.let {
        Scores(it.optInt("grammar"), it.optInt("vocabulary"), it.optInt("fluency"), it.optInt("pronunciation"))
    }

    private fun scoresJson(s: Scores?) = s?.let {
        JSONObject().put("grammar", it.grammar).put("vocabulary", it.vocabulary)
            .put("fluency", it.fluency).put("pronunciation", it.pronunciation)
    }

    fun mistakesFrom(a: JSONArray?, date: Long = 0): List<Mistake> =
        if (a == null) emptyList() else (0 until a.length()).mapNotNull { i ->
            val o = a.optJSONObject(i) ?: return@mapNotNull null
            val said = o.optString("said"); val correct = o.optString("correct")
            if (said.isBlank() || correct.isBlank()) null
            else Mistake(said, correct, o.optString("type"), o.optString("tip"), o.optLong("date", date),
                o.optString("wrong"), o.optString("avoid"))
        }

    fun vocabFrom(a: JSONArray?, date: Long = 0): List<VocabItem> =
        if (a == null) emptyList() else (0 until a.length()).mapNotNull { i ->
            val o = a.optJSONObject(i) ?: return@mapNotNull null
            val w = o.optString("word")
            if (w.isBlank()) null else VocabItem(w, o.optString("meaning"), o.optString("example"), o.optLong("date", date))
        }

    fun pronFrom(a: JSONArray?): List<PronItem> =
        if (a == null) emptyList() else (0 until a.length()).mapNotNull { i ->
            val o = a.optJSONObject(i) ?: return@mapNotNull null
            val w = o.optString("word")
            if (w.isBlank()) null else PronItem(w, o.optString("tip"))
        }

    fun toJson(p: Profile): JSONObject = JSONObject().apply {
        put("name", p.name); put("onboarded", p.onboarded); put("level", p.level)
        put("interests", arr(p.interests)); put("facts", arr(p.facts)); put("weakAreas", arr(p.weakAreas))
        put("nextFocus", p.nextFocus); put("practice", arr(p.practice))
        put("mistakes", JSONArray().apply {
            p.mistakes.forEach {
                put(JSONObject().put("said", it.said).put("correct", it.correct).put("type", it.type)
                    .put("tip", it.tip).put("date", it.date).put("wrong", it.wrong).put("avoid", it.avoid))
            }
        })
        put("vocab", JSONArray().apply {
            p.vocab.forEach {
                put(JSONObject().put("word", it.word).put("meaning", it.meaning)
                    .put("example", it.example).put("date", it.date))
            }
        })
        put("pronunciation", JSONArray().apply {
            p.pronunciation.forEach { put(JSONObject().put("word", it.word).put("tip", it.tip)) }
        })
        put("sessions", JSONArray().apply {
            p.sessions.forEach {
                put(JSONObject().put("date", it.date).put("minutes", it.minutes).put("mode", it.mode)
                    .put("scores", scoresJson(it.scores) ?: JSONObject.NULL)
                    .put("mistakes", it.mistakes).put("summary", it.summary))
            }
        })
    }

    fun fromJson(o: JSONObject): Profile {
        val sessions = o.optJSONArray("sessions")
        return Profile(
            name = o.optString("name"),
            onboarded = o.optBoolean("onboarded"),
            level = o.optString("level"),
            interests = strings(o.optJSONArray("interests")),
            facts = strings(o.optJSONArray("facts")),
            weakAreas = strings(o.optJSONArray("weakAreas")),
            nextFocus = o.optString("nextFocus"),
            mistakes = mistakesFrom(o.optJSONArray("mistakes")),
            vocab = vocabFrom(o.optJSONArray("vocab")),
            pronunciation = pronFrom(o.optJSONArray("pronunciation")),
            practice = strings(o.optJSONArray("practice")),
            sessions = if (sessions == null) emptyList() else (0 until sessions.length()).mapNotNull { i ->
                val s = sessions.optJSONObject(i) ?: return@mapNotNull null
                SessionLog(s.optLong("date"), s.optInt("minutes"), s.optString("mode"),
                    scoresFrom(s.optJSONObject("scores")), s.optInt("mistakes"), s.optString("summary"))
            },
        )
    }
}
