package com.friday.tutor.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** A saved conversation: transcript + AI summary + (optional) English report JSON. */
data class SessionRecord(
    val id: String,
    val date: Long,
    val mode: String,
    val minutes: Int,
    val lines: List<Pair<Boolean, String>>,   // fromUser, text
    val summary: String = "",
    val reportJson: String = "",
)

object SessionStore {
    private fun dir(ctx: Context) = File(ctx.filesDir, "sessions").apply { mkdirs() }

    fun save(ctx: Context, s: SessionRecord) {
        val a = JSONArray()
        s.lines.forEach { a.put(JSONObject().put("u", it.first).put("t", it.second)) }
        val o = JSONObject().put("id", s.id).put("date", s.date).put("mode", s.mode).put("minutes", s.minutes)
            .put("lines", a).put("summary", s.summary).put("report", s.reportJson)
        try { File(dir(ctx), "${s.id}.json").writeText(o.toString()) } catch (_: Exception) {}
    }

    fun load(ctx: Context, id: String): SessionRecord? = try {
        parse(JSONObject(File(dir(ctx), "$id.json").readText()))
    } catch (e: Exception) { null }

    private fun parse(o: JSONObject): SessionRecord {
        val a = o.optJSONArray("lines") ?: JSONArray()
        return SessionRecord(
            o.optString("id"), o.optLong("date"), o.optString("mode"), o.optInt("minutes"),
            (0 until a.length()).map { a.getJSONObject(it).let { l -> l.optBoolean("u") to l.optString("t") } },
            o.optString("summary"), o.optString("report"),
        )
    }

    /** All sessions, newest first (transcripts included). */
    fun all(ctx: Context): List<SessionRecord> =
        (dir(ctx).listFiles() ?: emptyArray()).mapNotNull { f ->
            try { parse(JSONObject(f.readText())) } catch (e: Exception) { null }
        }.sortedByDescending { it.date }

    fun delete(ctx: Context, id: String) { File(dir(ctx), "$id.json").delete() }

    /** Summaries of recent sessions for the system prompt. */
    fun recentSummaries(ctx: Context, n: Int = 5): String =
        all(ctx).filter { it.summary.isNotBlank() }.take(n).joinToString("\n") {
            "- ${java.text.SimpleDateFormat("d MMM", java.util.Locale.ENGLISH).format(java.util.Date(it.date))} (${it.mode}): ${it.summary}"
        }

    /** Keyword search in summaries and transcripts. */
    fun search(ctx: Context, query: String, limit: Int = 4): List<String> {
        val q = query.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length > 2 }
        if (q.isEmpty()) return emptyList()
        val fmt = java.text.SimpleDateFormat("d MMM yyyy", java.util.Locale.ENGLISH)
        return all(ctx).mapNotNull { s ->
            val text = (s.summary + "\n" + s.lines.joinToString("\n") { it.second }).lowercase()
            val hits = q.count { text.contains(it) }
            if (hits == 0) null else s to hits
        }.sortedByDescending { it.second }.take(limit).map { (s, _) ->
            val i = s.lines.indexOfFirst { l -> q.any { l.second.lowercase().contains(it) } }
            val excerpt = if (i < 0) "" else s.lines.subList((i - 1).coerceAtLeast(0), (i + 2).coerceAtMost(s.lines.size))
                .joinToString(" | ") { (if (it.first) "User: " else "Friday: ") + it.second.take(300) }
            "${fmt.format(java.util.Date(s.date))} (${s.mode}): ${s.summary}" + if (excerpt.isNotBlank()) "\nExcerpt: $excerpt" else ""
        }
    }
}
