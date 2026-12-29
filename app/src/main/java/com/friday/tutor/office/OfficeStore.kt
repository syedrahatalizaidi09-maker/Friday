package com.friday.tutor.office

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** Uploaded documents (text kept + synced; the original file stays on this phone). */
data class OfficeDoc(val id: String, val name: String, val kind: String, val text: String, val added: Long, val size: Long)

/** One thing Friday made (Word/Excel/PPT). The spec is synced, so the file can be rebuilt on any device. */
data class OfficeJob(
    val id: String, val title: String, val kind: String, val request: String, val docIds: List<String>,
    val spec: String, val check: String, val created: Long, val version: Int = 1,
)

object OfficeStore {
    private fun dir(ctx: Context, n: String) = File(ctx.filesDir, n).apply { mkdirs() }
    fun rawDir(ctx: Context) = dir(ctx, "docs_raw")
    fun outDir(ctx: Context) = dir(ctx, "office_out")

    // ---- docs ----
    fun saveDoc(ctx: Context, name: String, kind: String, text: String, size: Long, raw: ByteArray?): OfficeDoc {
        val d = OfficeDoc(UUID.randomUUID().toString().take(12), name, kind, text, System.currentTimeMillis(), size)
        File(dir(ctx, "docs"), "${d.id}.json").writeText(JSONObject().put("id", d.id).put("name", name).put("kind", kind)
            .put("text", text.take(800_000)).put("added", d.added).put("size", size).toString())
        if (raw != null) File(rawDir(ctx), d.id + "." + name.substringAfterLast('.', "bin")).writeBytes(raw)
        return d
    }

    fun docs(ctx: Context): List<OfficeDoc> = dir(ctx, "docs").listFiles()?.mapNotNull { f ->
        try { val o = JSONObject(f.readText()); OfficeDoc(o.getString("id"), o.optString("name"), o.optString("kind"), o.optString("text"), o.optLong("added"), o.optLong("size")) } catch (_: Exception) { null }
    }?.sortedByDescending { it.added } ?: emptyList()

    fun doc(ctx: Context, id: String) = docs(ctx).firstOrNull { it.id == id }
    fun raw(ctx: Context, id: String): File? = rawDir(ctx).listFiles()?.firstOrNull { it.name.startsWith("$id.") }

    fun deleteDoc(ctx: Context, id: String) { File(dir(ctx, "docs"), "$id.json").delete(); raw(ctx, id)?.delete() }

    // ---- jobs ----
    fun saveJob(ctx: Context, j: OfficeJob) {
        File(dir(ctx, "jobs"), "${j.id}.json").writeText(JSONObject().put("id", j.id).put("title", j.title).put("kind", j.kind)
            .put("request", j.request).put("docs", JSONArray(j.docIds)).put("spec", j.spec).put("check", j.check)
            .put("created", j.created).put("version", j.version).toString())
    }

    fun jobs(ctx: Context): List<OfficeJob> = dir(ctx, "jobs").listFiles()?.mapNotNull { f ->
        try {
            val o = JSONObject(f.readText()); val d = o.optJSONArray("docs") ?: JSONArray()
            OfficeJob(o.getString("id"), o.optString("title"), o.optString("kind"), o.optString("request"), (0 until d.length()).map { d.getString(it) },
                o.optString("spec"), o.optString("check"), o.optLong("created"), o.optInt("version", 1))
        } catch (_: Exception) { null }
    }?.sortedByDescending { it.created } ?: emptyList()

    fun deleteJob(ctx: Context, id: String) { File(dir(ctx, "jobs"), "$id.json").delete(); outDir(ctx).listFiles()?.filter { it.name.startsWith(id) }?.forEach { it.delete() } }

    // ---- work style (learned) ----
    fun style(ctx: Context): String = try { JSONObject(File(ctx.filesDir, "style.json").readText()).optString("guide") } catch (_: Exception) { "" }
    fun saveStyle(ctx: Context, guide: String) { File(ctx.filesDir, "style.json").writeText(JSONObject().put("guide", guide).put("updated", System.currentTimeMillis()).toString()) }
}
