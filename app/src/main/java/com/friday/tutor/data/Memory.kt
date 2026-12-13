package com.friday.tutor.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** One long-term memory Friday keeps about the user. */
data class MemoryItem(
    val id: String = UUID.randomUUID().toString(),
    val category: String,
    val text: String,
    val created: Long = System.currentTimeMillis(),
    val updated: Long = System.currentTimeMillis(),
    val pinned: Boolean = false,
)

object MemoryCategories {
    const val ABOUT = "About me"
    const val PREFERENCE = "Preferences"
    const val GOAL = "Goals"
    const val PROJECT = "Projects"
    const val DECISION = "Decisions & instructions"
    const val TASK = "Follow-ups"
    const val ENGLISH = "English learning"
    const val HEALTH = "Health & fitness"
    const val OTHER = "Other"

    val all = listOf(ABOUT, PREFERENCE, GOAL, PROJECT, DECISION, TASK, ENGLISH, HEALTH, OTHER)

    /** Maps loose names used by the AI to a category. */
    fun normalize(c: String?): String {
        val s = (c ?: "").lowercase()
        return when {
            "about" in s || "personal" in s || "profile" in s || "family" in s || "work" in s -> ABOUT
            "prefer" in s || "style" in s || "like" in s -> PREFERENCE
            "goal" in s || "plan" in s -> GOAL
            "project" in s -> PROJECT
            "decision" in s || "instruction" in s || "rule" in s -> DECISION
            "task" in s || "follow" in s || "pending" in s || "todo" in s -> TASK
            "english" in s || "learning" in s || "grammar" in s -> ENGLISH
            "health" in s || "fitness" in s || "diet" in s || "weight" in s -> HEALTH
            else -> all.firstOrNull { it.equals(c, true) } ?: OTHER
        }
    }
}

/** Persistent memory (JSON in the app's private storage) with simple keyword retrieval. */
object MemoryStore {
    private fun file(ctx: Context) = File(ctx.filesDir, "memory.json")

    @Synchronized
    fun all(ctx: Context): List<MemoryItem> = try {
        val f = file(ctx)
        if (!f.exists()) emptyList() else {
            val a = JSONArray(f.readText())
            (0 until a.length()).mapNotNull { i ->
                val o = a.optJSONObject(i) ?: return@mapNotNull null
                MemoryItem(o.optString("id"), o.optString("category"), o.optString("text"),
                    o.optLong("created"), o.optLong("updated"), o.optBoolean("pinned"))
            }
        }
    } catch (e: Exception) {
        emptyList()
    }

    @Synchronized
    private fun write(ctx: Context, list: List<MemoryItem>) {
        val a = JSONArray()
        list.forEach {
            a.put(JSONObject().put("id", it.id).put("category", it.category).put("text", it.text)
                .put("created", it.created).put("updated", it.updated).put("pinned", it.pinned))
        }
        try { file(ctx).writeText(a.toString()) } catch (_: Exception) {}
    }

    /** Adds a memory, or updates a very similar existing one. Returns the stored item. */
    @Synchronized
    fun remember(ctx: Context, category: String, text: String): MemoryItem {
        val cat = MemoryCategories.normalize(category)
        val t = text.trim()
        val list = all(ctx).toMutableList()
        val similar = list.indexOfFirst { it.category == cat && similarity(it.text, t) > 0.6 }
        val item = if (similar >= 0) {
            list[similar].copy(text = t, updated = System.currentTimeMillis()).also { list[similar] = it }
        } else {
            MemoryItem(category = cat, text = t).also { list.add(0, it) }
        }
        write(ctx, list.take(400))
        return item
    }

    @Synchronized
    fun update(ctx: Context, item: MemoryItem) {
        write(ctx, all(ctx).map { if (it.id == item.id) item.copy(updated = System.currentTimeMillis()) else it })
    }

    @Synchronized
    fun delete(ctx: Context, id: String) = write(ctx, all(ctx).filterNot { it.id == id })

    @Synchronized
    fun forget(ctx: Context, query: String): Int {
        val list = all(ctx)
        val hits = list.filter { score(it.text, query) >= 0.5 }
        write(ctx, list - hits.toSet())
        return hits.size
    }

    fun clear(ctx: Context) { try { file(ctx).delete() } catch (_: Exception) {} }

    private fun words(s: String) = s.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length > 2 }.toSet()

    private fun similarity(a: String, b: String): Double {
        val wa = words(a); val wb = words(b)
        if (wa.isEmpty() || wb.isEmpty()) return 0.0
        return (wa intersect wb).size.toDouble() / minOf(wa.size, wb.size)
    }

    private fun score(text: String, query: String): Double {
        val q = words(query)
        if (q.isEmpty()) return 0.0
        val t = words(text)
        return q.count { w -> t.any { it.startsWith(w.take(5)) || w.startsWith(it.take(5)) } }.toDouble() / q.size
    }

    /** Keyword search across memories. */
    fun search(ctx: Context, query: String, limit: Int = 12): List<MemoryItem> =
        all(ctx).map { it to score(it.text + " " + it.category, query) }
            .filter { it.second > 0.0 }
            .sortedByDescending { it.second }
            .take(limit).map { it.first }

    /** Compact memory block for system prompts (most important first, size-capped). */
    fun promptBlock(ctx: Context, maxChars: Int = 5000): String {
        val list = all(ctx)
        if (list.isEmpty()) return ""
        val order = listOf(MemoryCategories.ABOUT, MemoryCategories.PREFERENCE, MemoryCategories.DECISION,
            MemoryCategories.GOAL, MemoryCategories.PROJECT, MemoryCategories.TASK, MemoryCategories.ENGLISH,
            MemoryCategories.HEALTH, MemoryCategories.OTHER)
        val sb = StringBuilder()
        for (cat in order) {
            val items = list.filter { it.category == cat }
                .sortedWith(compareByDescending<MemoryItem> { it.pinned }.thenByDescending { it.updated })
            if (items.isEmpty()) continue
            val header = "[$cat]\n"
            if (sb.length + header.length > maxChars) break
            sb.append(header)
            for (m in items) {
                val line = "- ${m.text}\n"
                if (sb.length + line.length > maxChars) break
                sb.append(line)
            }
        }
        return sb.toString().trim()
    }
}
