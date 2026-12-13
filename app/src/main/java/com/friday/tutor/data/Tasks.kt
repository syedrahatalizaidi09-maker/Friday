package com.friday.tutor.data

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.friday.tutor.MainActivity
import com.friday.tutor.R
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.UUID

data class TaskItem(
    val id: String = UUID.randomUUID().toString(),
    val text: String,
    val due: Long = 0L,          // 0 = no reminder
    val done: Boolean = false,
    val created: Long = System.currentTimeMillis(),
)

object TaskStore {
    private fun file(ctx: Context) = File(ctx.filesDir, "tasks.json")

    @Synchronized
    fun all(ctx: Context): List<TaskItem> = try {
        val f = file(ctx)
        if (!f.exists()) emptyList() else {
            val a = JSONArray(f.readText())
            (0 until a.length()).mapNotNull { i ->
                val o = a.optJSONObject(i) ?: return@mapNotNull null
                TaskItem(o.optString("id"), o.optString("text"), o.optLong("due"), o.optBoolean("done"), o.optLong("created"))
            }
        }
    } catch (e: Exception) { emptyList() }

    @Synchronized
    private fun write(ctx: Context, list: List<TaskItem>) {
        val a = JSONArray()
        list.forEach { a.put(JSONObject().put("id", it.id).put("text", it.text).put("due", it.due).put("done", it.done).put("created", it.created)) }
        try { file(ctx).writeText(a.toString()) } catch (_: Exception) {}
    }

    fun add(ctx: Context, text: String, due: Long): TaskItem {
        val t = TaskItem(text = text.trim(), due = due)
        write(ctx, listOf(t) + all(ctx))
        if (due > System.currentTimeMillis()) Reminders.schedule(ctx, t)
        return t
    }

    fun setDone(ctx: Context, id: String, done: Boolean) {
        write(ctx, all(ctx).map { if (it.id == id) it.copy(done = done) else it })
        if (done) Reminders.cancel(ctx, id)
    }

    fun delete(ctx: Context, id: String) {
        write(ctx, all(ctx).filterNot { it.id == id })
        Reminders.cancel(ctx, id)
    }

    /** Finds an open task by words in its text. */
    fun find(ctx: Context, query: String): TaskItem? {
        val q = query.lowercase().split(Regex("\\W+")).filter { it.length > 2 }
        return all(ctx).filter { !it.done }
            .maxByOrNull { t -> q.count { t.text.lowercase().contains(it) } }
            ?.takeIf { t -> q.any { t.text.lowercase().contains(it) } }
    }

    /** Parses "2026-12-14 09:30", "2026-12-14T09:30" or "2026-12-14". */
    fun parseDue(s: String?): Long {
        if (s.isNullOrBlank()) return 0L
        val clean = s.trim().replace('T', ' ')
        for (p in listOf("yyyy-MM-dd HH:mm", "yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd")) {
            try {
                val f = SimpleDateFormat(p, Locale.US)
                f.isLenient = false
                val d = f.parse(clean.take(p.length)) ?: continue
                return if (p == "yyyy-MM-dd") d.time + 9 * 3600_000L else d.time
            } catch (_: Exception) {}
        }
        return 0L
    }
}

object Reminders {
    private const val CHANNEL = "friday_reminders"

    private fun intent(ctx: Context, t: TaskItem?, id: String): PendingIntent =
        PendingIntent.getBroadcast(
            ctx, id.hashCode(),
            Intent(ctx, ReminderReceiver::class.java).putExtra("id", id).putExtra("text", t?.text ?: ""),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

    fun schedule(ctx: Context, t: TaskItem) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        try {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t.due, intent(ctx, t, t.id))
        } catch (_: Exception) {}
    }

    fun cancel(ctx: Context, id: String) {
        try { ctx.getSystemService(AlarmManager::class.java)?.cancel(intent(ctx, null, id)) } catch (_: Exception) {}
    }

    fun notify(ctx: Context, text: String, id: Int) {
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Friday reminders", NotificationManager.IMPORTANCE_HIGH))
        }
        val open = PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_friday)
            .setContentTitle("Friday reminder")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        try { nm.notify(id, n) } catch (_: SecurityException) {}
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val text = intent.getStringExtra("text") ?: return
        Reminders.notify(context, text, (intent.getStringExtra("id") ?: text).hashCode())
    }
}
