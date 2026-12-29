package com.friday.tutor.cloud

import android.content.Context
import com.friday.tutor.data.Prefs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject
import java.io.File
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/**
 * Keeps Friday's memory, notes, tasks, reports, English progress, fitness history and settings
 * the same on every device (and backed up online) under users/{uid}/friday/… in the
 * Metal Guardian Firebase project. The Gemini API key and the avatar photo stay on each device.
 */
object CloudSync {
    data class Status(val running: Boolean = false, val last: Long = 0, val error: String = "", val info: String = "")

    private val _status = MutableStateFlow(Status())
    val status: StateFlow<Status> = _status
    /** Increases whenever data downloaded from the cloud changed something on this device. */
    private val _changed = MutableStateFlow(0)
    val changed: StateFlow<Int> = _changed

    private val exec = Executors.newSingleThreadScheduledExecutor()
    private var pending: ScheduledFuture<*>? = null
    private const val COL = "friday"

    private fun device(ctx: Context): String {
        val sp = ctx.getSharedPreferences("friday_cloud_dev", Context.MODE_PRIVATE)
        return sp.getString("dev", null) ?: UUID.randomUUID().toString().take(8).also { sp.edit().putString("dev", it).apply() }
    }

    /** Sync soon (debounced). */
    @Synchronized
    fun request(ctx: Context, delaySec: Long = 3) {
        val app = ctx.applicationContext
        if (!Firebase.loggedIn(app)) return
        pending?.cancel(false)
        pending = exec.schedule({ runSync(app) }, delaySec, TimeUnit.SECONDS)
    }

    // ---------------- local items ----------------

    private class Item(val read: () -> String?, val write: (String?) -> Unit, val localAt: () -> Long)

    private fun fileItem(f: File) = Item(
        read = { if (f.exists()) try { f.readText() } catch (_: Exception) { null } else null },
        write = { v -> if (v == null) f.delete() else { f.parentFile?.mkdirs(); f.writeText(v) } },
        localAt = { if (f.exists()) f.lastModified() else 0L },
    )

    private fun settingsJson(p: Prefs): String = JSONObject()
        .put("language", p.language).put("coaching", p.coaching).put("voice", p.voice).put("speed", p.speed)
        .put("liveModel", p.liveModel).put("textModel", p.textModel).put("captions", p.showCaptions)
        .put("search", p.searchEnabled).put("echo", p.echoGuard).toString()

    private fun applySettings(p: Prefs, s: String) = try {
        val o = JSONObject(s)
        p.language = o.optString("language", p.language); p.coaching = o.optString("coaching", p.coaching)
        p.voice = o.optString("voice", p.voice); p.speed = o.optString("speed", p.speed)
        p.liveModel = o.optString("liveModel", p.liveModel); p.textModel = o.optString("textModel", p.textModel)
        p.showCaptions = o.optBoolean("captions", p.showCaptions)
        p.searchEnabled = o.optBoolean("search", p.searchEnabled); p.echoGuard = o.optBoolean("echo", p.echoGuard)
    } catch (_: Exception) {}

    /** name → item for everything that exists locally, plus a resolver for names that only exist online. */
    private fun itemFor(ctx: Context, name: String): Item? {
        val d = ctx.filesDir
        return when {
            name == "memory" -> fileItem(File(d, "memory.json"))
            name == "tasks" -> fileItem(File(d, "tasks.json"))
            name == "profile" -> fileItem(File(d, "profile.json"))
            name == "fitness" -> fileItem(File(d, "fitness.json"))
            name == "agent" -> fileItem(File(d, "agent.json"))
            name == "inbox" -> fileItem(File(d, "inbox.json"))
            name == "style" -> fileItem(File(d, "style.json"))
            name.startsWith("doc_") -> fileItem(File(File(d, "docs"), name.removePrefix("doc_") + ".json"))
            name.startsWith("job_") -> fileItem(File(File(d, "jobs"), name.removePrefix("job_") + ".json"))
            name.startsWith("note_") -> fileItem(File(File(d, "notes"), name.removePrefix("note_") + ".json"))
            name.startsWith("session_") -> fileItem(File(File(d, "sessions"), name.removePrefix("session_") + ".json"))
            name == "settings" -> { val p = Prefs(ctx); Item({ settingsJson(p) }, { v -> if (v != null) applySettings(p, v) }, { 0L }) }
            else -> null
        }
    }

    private fun localNames(ctx: Context): Set<String> {
        val d = ctx.filesDir
        val out = mutableSetOf("settings")
        listOf("memory", "tasks", "profile", "fitness", "agent", "inbox", "style").forEach { if (File(d, "$it.json").exists()) out += it }
        File(d, "notes").listFiles()?.forEach { if (it.name.endsWith(".json")) out += "note_" + it.name.removeSuffix(".json") }
        File(d, "sessions").listFiles()?.forEach { if (it.name.endsWith(".json")) out += "session_" + it.name.removeSuffix(".json") }
        File(d, "docs").listFiles()?.forEach { if (it.name.endsWith(".json")) out += "doc_" + it.name.removeSuffix(".json") }
        File(d, "jobs").listFiles()?.forEach { if (it.name.endsWith(".json")) out += "job_" + it.name.removeSuffix(".json") }
        return out.filter { ok(it) }.toSet()
    }

    private fun ok(name: String) = name.matches(Regex("[A-Za-z0-9_.\\-]{1,140}"))

    private fun baseDir(ctx: Context) = File(ctx.filesDir, ".syncbase").apply { mkdirs() }
    private fun baseFile(ctx: Context, name: String) = File(baseDir(ctx), name)

    // ---------------- sync ----------------

    @Synchronized
    fun runSync(ctx: Context): Status {
        if (!Firebase.loggedIn(ctx)) return _status.value
        _status.value = _status.value.copy(running = true, error = "")
        try {
            val remote = Firebase.list(ctx, COL).filter { ok(it.id) }.associateBy { it.id }
            val names = LinkedHashSet<String>().apply {
                addAll(localNames(ctx)); addAll(remote.keys)
                baseDir(ctx).list()?.forEach { add(it) }
            }
            val uploads = mutableListOf<Pair<String, String?>>()
            var down = 0; var up = 0
            for (name in names) {
                val item = itemFor(ctx, name) ?: continue
                val bf = baseFile(ctx, name)
                val b = if (bf.exists()) bf.readText() else null
                val l = item.read()
                val rd = remote[name]
                val r = rd?.v
                fun setBase(v: String?) { if (v == null) bf.delete() else bf.writeText(v) }
                when {
                    l == null && r == null -> setBase(null)
                    l != null && r != null && l == r -> if (b != l) setBase(l)
                    l != null && r == null -> {
                        if (b != null && b == l && name != "settings") { item.write(null); setBase(null); down++ }   // deleted on another device
                        else if (l.length < 900_000) { uploads += name to l; setBase(l); up++ }
                    }
                    l == null && r != null -> {
                        if (b != null && b == r) { uploads += name to null; setBase(null); up++ }   // deleted here
                        else { item.write(r); setBase(r); down++ }
                    }
                    else -> {
                        l!!; r!!
                        when (b) {
                            l -> { item.write(r); setBase(r); down++ }
                            r -> { if (l.length < 900_000) { uploads += name to l; setBase(l); up++ } }
                            else -> {
                                val m = JsonMerge.merge(b, l, r, localNewer = item.localAt() > (rd?.at ?: 0))
                                if (m != l) { item.write(m); down++ }
                                if (m != r && m.length < 900_000) { uploads += name to m; up++ }
                                setBase(m)
                            }
                        }
                    }
                }
            }
            Firebase.commit(ctx, COL, uploads, device(ctx))
            if (down > 0) _changed.value = _changed.value + 1
            _status.value = Status(false, System.currentTimeMillis(), "",
                if (up + down == 0) "Sab kuch already same hai" else "⬆ $up · ⬇ $down")
        } catch (e: Exception) {
            _status.value = _status.value.copy(running = false, error = e.message ?: "Sync failed")
        }
        return _status.value
    }

    /** After a new login: forget the old sync base so data from both sides is merged, not deleted. */
    fun resetBase(ctx: Context) { baseDir(ctx).listFiles()?.forEach { it.delete() } }
}
