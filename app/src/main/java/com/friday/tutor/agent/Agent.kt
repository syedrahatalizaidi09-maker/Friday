package com.friday.tutor.agent

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.friday.tutor.MainActivity
import com.friday.tutor.R
import com.friday.tutor.cloud.CloudSync
import com.friday.tutor.data.Prefs
import com.friday.tutor.live.ChatMsg
import com.friday.tutor.live.GeminiText
import com.friday.tutor.live.SessionProcessor
import com.friday.tutor.mg.MetalGuardian
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit

/** A job Friday keeps working on by herself (e.g. "track new research on X"). */
data class AgentTask(
    val id: String, val title: String, val instruction: String, val everyHours: Int = 3, val active: Boolean = true,
    val created: Long = System.currentTimeMillis(), val lastRun: Long = 0, val memory: String = "", val runs: Int = 0, val lastError: String = "",
)

data class InboxItem(
    val id: String, val taskId: String, val taskTitle: String, val headline: String, val md: String,
    val sources: List<Pair<String, String>>, val t: Long, val read: Boolean = false,
)

object AgentStore {
    private fun f(ctx: Context) = File(ctx.filesDir, "agent.json")
    private fun i(ctx: Context) = File(ctx.filesDir, "inbox.json")

    @Synchronized fun tasks(ctx: Context): List<AgentTask> = try {
        val a = JSONArray(f(ctx).readText())
        (0 until a.length()).map { val o = a.getJSONObject(it)
            AgentTask(o.getString("id"), o.optString("title"), o.optString("instruction"), o.optInt("everyHours", 3), o.optBoolean("active", true),
                o.optLong("created"), o.optLong("lastRun"), o.optString("memory"), o.optInt("runs"), o.optString("lastError")) }
    } catch (_: Exception) { emptyList() }

    @Synchronized fun saveTasks(ctx: Context, l: List<AgentTask>) {
        f(ctx).writeText(JSONArray().apply { l.forEach { t -> put(JSONObject().put("id", t.id).put("title", t.title).put("instruction", t.instruction)
            .put("everyHours", t.everyHours).put("active", t.active).put("created", t.created).put("lastRun", t.lastRun).put("memory", t.memory)
            .put("runs", t.runs).put("lastError", t.lastError)) } }.toString())
    }

    fun upsert(ctx: Context, t: AgentTask) = saveTasks(ctx, tasks(ctx).filter { it.id != t.id } + t)
    fun delete(ctx: Context, id: String) = saveTasks(ctx, tasks(ctx).filter { it.id != id })
    fun new(title: String, instruction: String, hours: Int) = AgentTask(UUID.randomUUID().toString().take(10), title, instruction, hours)

    @Synchronized fun inbox(ctx: Context): List<InboxItem> = try {
        val a = JSONArray(i(ctx).readText())
        (0 until a.length()).map { val o = a.getJSONObject(it); val s = o.optJSONArray("sources") ?: JSONArray()
            InboxItem(o.getString("id"), o.optString("taskId"), o.optString("taskTitle"), o.optString("headline"), o.optString("md"),
                (0 until s.length()).map { k -> s.getJSONArray(k).let { x -> x.optString(0) to x.optString(1) } }, o.optLong("t"), o.optBoolean("read")) }
            .sortedByDescending { it.t }
    } catch (_: Exception) { emptyList() }

    @Synchronized fun saveInbox(ctx: Context, l: List<InboxItem>) {
        i(ctx).writeText(JSONArray().apply { l.sortedByDescending { it.t }.take(300).forEach { x -> put(JSONObject().put("id", x.id).put("taskId", x.taskId)
            .put("taskTitle", x.taskTitle).put("headline", x.headline).put("md", x.md).put("t", x.t).put("read", x.read)
            .put("sources", JSONArray().apply { x.sources.forEach { put(JSONArray().put(it.first).put(it.second)) } })) } }.toString())
    }

    fun addInbox(ctx: Context, x: InboxItem) = saveInbox(ctx, listOf(x) + inbox(ctx))
    fun markRead(ctx: Context, id: String) = saveInbox(ctx, inbox(ctx).map { if (it.id == id) it.copy(read = true) else it })
    fun unread(ctx: Context) = inbox(ctx).count { !it.read }
}

object Agent {
    private const val CH = "friday_inbox"

    /** Every hour (when online) Friday checks which tasks are due. */
    fun schedule(ctx: Context) {
        val req = PeriodicWorkRequestBuilder<AgentWorker>(1, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
        WorkManager.getInstance(ctx).enqueueUniquePeriodicWork("friday-agent", ExistingPeriodicWorkPolicy.KEEP, req)
    }

    fun runNow(ctx: Context, taskId: String) {
        WorkManager.getInstance(ctx).enqueue(OneTimeWorkRequestBuilder<AgentWorker>().setInputData(workDataOf("task" to taskId))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build())
    }

    private fun today() = SimpleDateFormat("EEEE d MMMM yyyy, h:mm a", Locale.ENGLISH).format(Date())

    /** Runs one task once. Returns the new inbox item (or null when there was nothing new). */
    fun run(ctx: Context, t: AgentTask): InboxItem? {
        val p = Prefs(ctx)
        if (p.apiKey.isBlank()) throw Exception("Gemini key nahi hai")
        val mg = try { MetalGuardian.contextFor(ctx, t.instruction) } catch (_: Exception) { "" }
        val prompt = """Now: ${today()} (Pakistan time).
You are Friday working ON YOUR OWN on a standing task for the user. The user is not watching; report back only what is useful.

TASK: ${t.title}
INSTRUCTIONS: ${t.instruction}

WHAT YOU ALREADY REPORTED BEFORE (don't repeat it):
${t.memory.ifBlank { "(first run)" }}
${if (mg.isNotBlank()) "\nLIVE DATA FROM THE USER'S METAL GUARDIAN APP:\n$mg\n" else ""}
Search the web for the latest information. Compare with what you reported before.
Return JSON:
{"new": true|false, "headline": "one line, max 90 chars", "update": "Markdown report of what is NEW or changed (facts, numbers, dates, why it matters, what the user could do); empty if nothing new", "memory": "short running summary of everything important so far (max 1200 chars), to compare next time"}
Be honest: if nothing meaningful changed, set "new": false. Never invent. Write Urdu only in Roman letters."""
        val r = GeminiText.generateSmart(p.apiKey, SessionProcessor.textModels(p), "You are Friday, a reliable research assistant. Accurate, sourced, no flattery.",
            listOf(ChatMsg(true, prompt)), json = true, search = true)
        val o = try { JSONObject(r.text.trim().removePrefix("```json").removeSuffix("```")) } catch (_: Exception) { JSONObject().put("new", r.text.isNotBlank()).put("update", r.text).put("headline", t.title) }
        val now = System.currentTimeMillis()
        AgentStore.upsert(ctx, t.copy(lastRun = now, runs = t.runs + 1, memory = o.optString("memory", t.memory).ifBlank { t.memory }.take(1500), lastError = ""))
        if (!o.optBoolean("new") || o.optString("update").isBlank()) return null
        val item = InboxItem(UUID.randomUUID().toString().take(10), t.id, t.title, o.optString("headline").ifBlank { t.title }, o.optString("update"), r.sources, now)
        AgentStore.addInbox(ctx, item)
        notify(ctx, item)
        return item
    }

    fun notify(ctx: Context, x: InboxItem) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH, "Friday updates (Inbox)", NotificationManager.IMPORTANCE_DEFAULT))
        val pi = PendingIntent.getActivity(ctx, 5, Intent(ctx, MainActivity::class.java).putExtra("open", "inbox").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(ctx, CH).setSmallIcon(R.mipmap.ic_launcher).setContentTitle("📥 ${x.taskTitle}").setContentText(x.headline)
            .setStyle(NotificationCompat.BigTextStyle().bigText(x.headline)).setContentIntent(pi).setAutoCancel(true).build()
        try { NotificationManagerCompat.from(ctx).notify(x.id.hashCode(), n) } catch (_: SecurityException) { }
    }
}

class AgentWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val ctx = applicationContext
        try { CloudSync.runSync(ctx) } catch (_: Exception) { }
        val only = inputData.getString("task")
        val now = System.currentTimeMillis()
        val due = AgentStore.tasks(ctx).filter { t ->
            if (only != null) t.id == only else t.active && now - t.lastRun >= t.everyHours * 3600_000L - 10 * 60_000L
        }
        for (t in due) {
            try { Agent.run(ctx, t) } catch (e: Exception) {
                AgentStore.upsert(ctx, t.copy(lastRun = now, lastError = (e.message ?: "error").take(200)))
            }
        }
        if (due.isNotEmpty()) try { CloudSync.runSync(ctx) } catch (_: Exception) { }
        Result.success()
    }
}
