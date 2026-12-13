package com.friday.tutor.data

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** A document/note managed by Friday (content is simple markdown: "# heading", "- point"). */
data class Note(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val content: String,
    val created: Long = System.currentTimeMillis(),
    val updated: Long = System.currentTimeMillis(),
)

object NotesStore {
    private fun dir(ctx: Context) = File(ctx.filesDir, "notes").apply { mkdirs() }

    @Synchronized
    fun all(ctx: Context): List<Note> =
        (dir(ctx).listFiles() ?: emptyArray()).mapNotNull { f ->
            try {
                val o = JSONObject(f.readText())
                Note(o.optString("id"), o.optString("title"), o.optString("content"), o.optLong("created"), o.optLong("updated"))
            } catch (e: Exception) { null }
        }.sortedByDescending { it.updated }

    @Synchronized
    fun save(ctx: Context, n: Note): Note {
        val o = JSONObject().put("id", n.id).put("title", n.title).put("content", n.content)
            .put("created", n.created).put("updated", n.updated)
        File(dir(ctx), "${n.id}.json").writeText(o.toString())
        return n
    }

    fun get(ctx: Context, id: String): Note? = all(ctx).firstOrNull { it.id == id }

    @Synchronized
    fun delete(ctx: Context, id: String) { File(dir(ctx), "$id.json").delete() }

    private fun norm(s: String) = s.lowercase().replace(Regex("[^\\p{L}\\p{N} ]"), " ").replace(Regex("\\s+"), " ").trim()

    /** Finds a note by (approximate) title. */
    fun find(ctx: Context, title: String): Note? {
        val t = norm(title)
        if (t.isEmpty()) return null
        val list = all(ctx)
        list.firstOrNull { norm(it.title) == t }?.let { return it }
        list.firstOrNull { norm(it.title).contains(t) || t.contains(norm(it.title)) }?.let { return it }
        val tw = t.split(" ").filter { it.length > 2 }.toSet()
        return list.map { it to norm(it.title).split(" ").count { w -> w in tw } }
            .filter { it.second > 0 }.maxByOrNull { it.second }?.first
    }

    fun create(ctx: Context, title: String, content: String): Note =
        save(ctx, Note(title = title.trim().ifBlank { "Untitled note" }, content = content.trim()))

    fun append(ctx: Context, note: Note, content: String): Note =
        save(ctx, note.copy(content = (note.content.trimEnd() + "\n" + content.trim()).trim(), updated = System.currentTimeMillis()))
}
