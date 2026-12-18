package com.friday.tutor.mg

import android.content.Context
import com.friday.tutor.cloud.Firebase
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * READ-ONLY link to Metal Guardian Pro (the user's gold trading app).
 * Friday can read: the robot's market data, live gold price, the user's own synced data
 * (open trade, signals, journal – only after login with the same account), the robot's
 * signal report, and the app's public source code for reviews. Friday never writes anything there.
 */
object MetalGuardian {
    private const val SITE = "https://syedrahatalizaidi09-maker.github.io/metal-guardian/"
    private const val RAW = "https://raw.githubusercontent.com/syedrahatalizaidi09-maker/metal-guardian/"
    private const val TREE = "https://api.github.com/repos/syedrahatalizaidi09-maker/metal-guardian/git/trees/main?recursive=1"

    private val pkt = SimpleDateFormat("d MMM HH:mm", Locale.ENGLISH).apply { timeZone = TimeZone.getTimeZone("Asia/Karachi") }
    private fun t(ms: Long) = if (ms <= 0) "?" else pkt.format(Date(ms)) + " PKT"
    private fun ago(ms: Long): String {
        val m = (System.currentTimeMillis() - ms) / 60000
        return when { ms <= 0 -> "?"; m < 1 -> "just now"; m < 90 -> "$m min ago"; m < 48 * 60 -> "${m / 60} h ago"; else -> "${m / 1440} days ago" }
    }
    private fun n(x: Double, dp: Int = 2) = String.format(Locale.ENGLISH, "%.${dp}f", x)

    private fun fetch(url: String, max: Int = 3_000_000): String {
        val req = Request.Builder().url(url).header("User-Agent", "Mozilla/5.0 (Friday app)").get().build()
        Firebase.http.newCall(req).execute().use { r ->
            if (!r.isSuccessful) throw Exception("HTTP ${r.code} for ${url.substringAfter("://").take(60)}")
            val s = r.body?.string().orEmpty()
            return if (s.length > max) s.take(max) else s
        }
    }

    // ---------------- market ----------------

    /** Live gold price (Binance XAUUSDT, the feed Metal Guardian uses) + robot analysis, macro, calendar, news. */
    fun market(): String {
        val sb = StringBuilder("METAL GUARDIAN – GOLD MARKET (read at ${t(System.currentTimeMillis())})\n")
        try {
            val j = JSONObject(fetch("https://fapi.binance.com/fapi/v1/ticker/24hr?symbol=XAUUSDT"))
            sb.append("Live gold (XAUUSDT, same feed as the app; PMEX adds the user's offset): ${j.optString("lastPrice")} · 24h change ${j.optString("priceChange")} (${j.optString("priceChangePercent")}%) · 24h high ${j.optString("highPrice")} low ${j.optString("lowPrice")}\n")
        } catch (e: Exception) { sb.append("Live price: not available (${e.message})\n") }
        try {
            val m = JSONObject(fetch(SITE + "data/market.json?t=" + System.currentTimeMillis() / 60000))
            val robot = m.optJSONObject("robot") ?: JSONObject()
            sb.append("Robot (runs about hourly) last ran ${t(robot.optLong("ranAt"))} (${ago(robot.optLong("ranAt"))}).\n")
            robot.optJSONObject("results")?.let { res ->
                res.keys().forEach { k ->
                    if (k == "XAG") return@forEach   // the app is gold-only now
                    val r = res.optJSONObject(k) ?: return@forEach
                    sb.append("Robot view $k: price ${r.opt("price")} · state ${r.optString("state")} · composite ${n(r.optDouble("composite", 0.0) * 100, 0)} (−100 bearish … +100 bullish)\n")
                }
            }
            robot.optJSONArray("alerts")?.let { a -> if (a.length() > 0) sb.append("Robot alerts last run: ${(0 until a.length()).joinToString(" | ") { a.optString(it) }}\n") }
            m.optJSONObject("series")?.let { s ->
                val parts = mutableListOf<String>()
                s.keys().forEach { k ->
                    val arr = s.optJSONArray(k) ?: return@forEach
                    if (arr.length() == 0) return@forEach
                    val last = arr.optJSONArray(arr.length() - 1) ?: return@forEach
                    val lt = last.optLong(0); val lc = last.optDouble(1)
                    var prev = Double.NaN
                    for (i in arr.length() - 1 downTo 0) { val p = arr.optJSONArray(i) ?: continue; if (lt - p.optLong(0) >= 23 * 3600_000L) { prev = p.optDouble(1); break } }
                    parts += "$k ${n(lc)}" + if (!prev.isNaN() && prev != 0.0) " (${if (lc >= prev) "+" else ""}${n((lc - prev) / prev * 100)}% 24h)" else ""
                }
                if (parts.isNotEmpty()) sb.append("Macro series: ${parts.take(10).joinToString(" · ")}\n")
            }
            m.optJSONArray("calendar")?.let { c ->
                val now = System.currentTimeMillis()
                val iso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.ENGLISH)
                val ev = (0 until c.length()).mapNotNull { c.optJSONObject(it) }.mapNotNull { e ->
                    val tm = try { iso.parse(e.optString("date"))?.time ?: 0 } catch (_: Exception) { 0L }
                    if (e.optString("country") == "USD" && e.optString("impact") in setOf("High", "Medium") && tm > now - 3 * 3600_000 && tm < now + 3 * 86400_000L) tm to e else null
                }.sortedBy { it.first }.take(8)
                if (ev.isNotEmpty()) sb.append("USD news calendar:\n" + ev.joinToString("\n") { (tm, e) ->
                    "- ${t(tm)} ${e.optString("impact")}: ${e.optString("title")} (forecast ${e.optString("forecast").ifBlank { "–" }}, previous ${e.optString("previous").ifBlank { "–" }})"
                } + "\n")
            }
            m.optJSONArray("news")?.let { a ->
                val items = (0 until a.length()).mapNotNull { a.optJSONObject(it) }.sortedByDescending { it.optLong("t") }.take(6)
                if (items.isNotEmpty()) sb.append("Latest headlines:\n" + items.joinToString("\n") { "- ${it.optString("title")} (${it.optString("source")}, ${ago(it.optLong("t"))})" } + "\n")
            }
        } catch (e: Exception) { sb.append("Robot data: not available (${e.message})\n") }
        return sb.toString()
    }

    // ---------------- user's own data (needs login) ----------------

    fun myTrading(ctx: Context): String {
        if (!Firebase.loggedIn(ctx)) return "NOT LOGGED IN: the user must log in under Friday → Settings → Account with the same email/password as Metal Guardian to let Friday read their trade, signals and journal."
        val sb = StringBuilder("METAL GUARDIAN – USER'S OWN DATA (synced from the app, read ${t(System.currentTimeMillis())})\n")
        val keys = listOf(
            "mytrade" to "Open trade", "mytrades" to "Open trades", "sigs" to "Signals list (newest last)",
            "journal" to "Trade journal (newest last)", "closedP" to "Closed P/L", "pmex" to "PMEX price offset / calibration",
            "accPkr" to "Account size PKR", "riskPct" to "Risk % per trade",
        )
        var any = false
        for ((k, label) in keys) {
            val d = try { Firebase.getDoc(ctx, "kv", k) } catch (e: Exception) { sb.append("$label: error ${e.message}\n"); continue } ?: continue
            val v = d.v ?: continue
            if (v == "null" || v == "[]" || v == "{}" || v.isBlank()) continue
            any = true
            val shown = try {
                if (v.trimStart().startsWith("[")) { val a = JSONArray(v); val from = maxOf(0, a.length() - 10); JSONArray((from until a.length()).map { a.opt(it) }).toString() } else v
            } catch (_: Exception) { v }
            sb.append("$label (updated ${ago(d.at)}): ${shown.take(3500)}\n")
        }
        if (!any) sb.append("Nothing synced yet. In Metal Guardian open ☁ Account and log in with the same email so the data goes online.\n")
        return sb.toString()
    }

    // ---------------- robot signal report ----------------

    fun signalReport(): String {
        val sb = StringBuilder("METAL GUARDIAN – ROBOT SIGNAL REPORT (results judged by the app's own rules; past results, not a guarantee)\n")
        try {
            sb.append(fetch(RAW + "signal-log/README.md", 6000).lines().filter { it.isNotBlank() }.take(20).joinToString("\n")).append('\n')
        } catch (e: Exception) { sb.append("Summary not available (${e.message})\n") }
        try {
            val a = JSONObject(fetch(RAW + "signal-log/signals.json")).optJSONArray("signals") ?: JSONArray()
            val last = (0 until a.length()).mapNotNull { a.optJSONObject(it) }.filter { it.optString("sym") == "XAU" }.takeLast(10)
            if (last.isNotEmpty()) sb.append("Last gold signals:\n" + last.joinToString("\n") { s ->
                "- ${t(s.optLong("t"))} ${s.optString("kind")} ${s.optString("setup")} ${s.optString("side")} entry ${s.opt("entry")} SL ${s.opt("stop")} TP ${s.opt("t1")} → ${s.optString("status")}${if (s.has("R")) " (${s.opt("R")}R)" else ""}"
            } + "\n")
        } catch (e: Exception) { sb.append("Signal list not available (${e.message})\n") }
        return sb.toString()
    }

    // ---------------- code (for reviews) ----------------

    fun code(path: String): String {
        val p = path.trim().trimStart('/')
        if (p.isBlank() || p.equals("overview", true)) {
            val sb = StringBuilder("METAL GUARDIAN – PROJECT OVERVIEW (CLAUDE.md handoff file)\n")
            try { sb.append(fetch(RAW + "main/CLAUDE.md", 14000)).append('\n') } catch (e: Exception) { sb.append("Overview not available (${e.message})\n") }
            try {
                val tr = JSONObject(fetch(TREE)).optJSONArray("tree") ?: JSONArray()
                val files = (0 until tr.length()).mapNotNull { tr.optJSONObject(it) }.filter { it.optString("type") == "blob" }
                    .map { it.optString("path") to it.optInt("size") }
                    .filter { (f, _) -> !f.endsWith(".png") && !f.endsWith(".jks") && f != "index.html" && f != "robot.js" && !f.startsWith("research/data") }
                sb.append("Files (path · bytes) — call mg_app_code with a path to read one:\n" + files.take(120).joinToString("\n") { "${it.first} · ${it.second}" })
            } catch (e: Exception) { sb.append("File list not available (${e.message})") }
            return sb.toString()
        }
        if (p.contains("..") || p.endsWith(".jks") || p.endsWith(".keystore")) return "Not allowed."
        return try {
            val s = fetch(RAW + "main/" + p, 400_000)
            "FILE $p (${s.length} chars${if (s.length > 24000) ", first 24000 shown" else ""}):\n" + s.take(24000)
        } catch (e: Exception) { "Could not read $p (${e.message}). Use mg_app_code with an empty path to see the file list." }
    }

    // ---------------- text chat helper ----------------

    private val tradeWords = Regex("(?i)\\b(gold|sona|sone|xau|pmex|metal ?guardian|\\bmg\\b|signal|signals|trade|trades|trading|chart|market|tp|sl|entry|robot)\\b|گولڈ|سونا|ٹریڈ|سگنل")
    private val codeWords = Regex("(?i)\\b(code|feature|features|bug|bugs|review|improve|improvement|update|version|app)\\b")
    private val mgWords = Regex("(?i)metal ?guardian|\\bmg\\b")

    /** Extra context for a chat message that talks about gold / Metal Guardian (empty if not related). */
    fun contextFor(ctx: Context, message: String): String {
        if (!tradeWords.containsMatchIn(message)) return ""
        val parts = mutableListOf<String>()
        val aboutCode = mgWords.containsMatchIn(message) && codeWords.containsMatchIn(message)
        if (aboutCode) parts += code("")
        else {
            parts += market()
            if (Firebase.loggedIn(ctx)) parts += myTrading(ctx)
            if (Regex("(?i)report|result|accuracy|win|loss|performance|kitne|kaisa").containsMatchIn(message)) parts += signalReport()
        }
        return parts.joinToString("\n\n")
    }

}
