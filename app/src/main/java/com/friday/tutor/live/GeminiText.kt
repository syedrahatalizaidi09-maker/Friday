package com.friday.tutor.live

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

data class ChatMsg(
    val fromUser: Boolean,
    val text: String,
    val imageJpeg: ByteArray? = null,
    val sources: List<Pair<String, String>> = emptyList(),   // title, url
    val fileBytes: ByteArray? = null,      // e.g. a PDF sent to Gemini as it is
    val fileMime: String? = null,
)

data class GenResult(val text: String, val sources: List<Pair<String, String>>)

class GeminiError(msg: String, val code: Int) : IOException(msg)

/** Simple REST client for text generation (chat + reports). */
object GeminiText {
    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .build()

    /** Blocking call – run on Dispatchers.IO. Returns only the text. */
    fun generate(
        apiKey: String, model: String, system: String, history: List<ChatMsg>,
        json: Boolean = false, search: Boolean = false,
    ): String = generateFull(apiKey, model, system, history, json, search).text

    /** Set once Google tells us this key must use the Interactions API (new accounts). */
    @Volatile private var useInteractions = false

    private fun needsInteractions(e: GeminiError): Boolean {
        val m = (e.message ?: "").lowercase()
        return "interactions api" in m || "no longer available to new users" in m || e.code == 429 || "quota" in m
    }

    /** Blocking call – text plus web sources. Uses generateContent, or the Interactions API for new accounts. */
    fun generateFull(
        apiKey: String, model: String, system: String, history: List<ChatMsg>,
        json: Boolean = false, search: Boolean = false,
    ): GenResult {
        if (useInteractions) return interact(apiKey, model, system, history, json, search)
        return try {
            generateClassic(apiKey, model, system, history, json, search)
        } catch (e: GeminiError) {
            if (!needsInteractions(e)) throw e
            try {
                val r = interact(apiKey, model, system, history, json, search)
                useInteractions = true
                r
            } catch (e2: GeminiError) {
                // keep the clearer of the two errors
                throw if (e2.code == 400) e else e2
            }
        }
    }

    /** Key test: which models this key can see, and what each request method answers. */
    fun diagnose(apiKey: String, models: List<String>): String {
        val out = StringBuilder()
        val k = apiKey.trim()
        out.append("Key: ${k.take(6)}…${k.takeLast(4)} (${k.length} chars)\n")
        try {
            val req = Request.Builder().url("https://generativelanguage.googleapis.com/v1beta/models?pageSize=200").header("x-goog-api-key", k).get().build()
            http.newCall(req).execute().use { r ->
                val t = r.body?.string().orEmpty()
                if (!r.isSuccessful) out.append("Models list: ❌ HTTP ${r.code} ${try { JSONObject(t).optJSONObject("error")?.optString("message") } catch (_: Exception) { "" }}\n")
                else {
                    val a = JSONObject(t).optJSONArray("models") ?: JSONArray()
                    val names = (0 until a.length()).mapNotNull { a.optJSONObject(it) }.filter { m ->
                        val g = m.optJSONArray("supportedGenerationMethods"); g == null || (0 until g.length()).any { g.optString(it) == "generateContent" }
                    }.map { it.optString("name").removePrefix("models/") }
                    out.append("Models list: ✅ ${names.size} models · ${names.filter { "flash" in it || "pro" in it }.take(12).joinToString(", ")}\n")
                }
            }
        } catch (e: Exception) { out.append("Models list: ❌ ${e.message}\n") }
        val hi = listOf(ChatMsg(true, "Reply with the single word OK"))
        for (m in models.distinct().take(5)) {
            val a = try { generateClassic(k, m, "Be brief.", hi, false, false).text.take(20).let { "✅ $it" } } catch (e: Exception) { "❌ ${(e as? GeminiError)?.code ?: ""} ${e.message?.take(110)}" }
            val b = try { interact(k, m, "Be brief.", hi, false, false).text.take(20).let { "✅ $it" } } catch (e: Exception) { "❌ ${(e as? GeminiError)?.code ?: ""} ${e.message?.take(110)}" }
            out.append("\n$m\n  A (purana): $a\n  B (naya): $b\n")
        }
        return out.toString()
    }

    private fun b64(b: ByteArray) = android.util.Base64.encodeToString(b, android.util.Base64.NO_WRAP)

    /** Interactions API (POST /v1beta/interactions). History is sent as one text block (stateless). */
    private fun interact(apiKey: String, model: String, system: String, history: List<ChatMsg>, json: Boolean, search: Boolean): GenResult {
        val last = history.lastOrNull()
        val past = history.dropLast(1).filter { it.text.isNotBlank() }
        val text = buildString {
            if (past.isNotEmpty()) {
                append("CONVERSATION SO FAR:\n")
                past.takeLast(30).forEach { append(if (it.fromUser) "User: " else "Friday: ").append(it.text.take(4000)).append("\n") }
                append("\nUSER'S NEW MESSAGE:\n")
            }
            append(last?.text?.ifBlank { "(see the attached file)" } ?: "")
        }
        fun content(withSystemInText: Boolean): JSONArray {
            val a = JSONArray()
            history.forEach { m -> if (m.fromUser && m.imageJpeg != null && m === last) a.put(JSONObject().put("type", "image").put("mime_type", "image/jpeg").put("data", b64(m.imageJpeg))) }
            if (last?.fileBytes != null && last.fileMime != null) {
                val t = if (last.fileMime.startsWith("image/")) "image" else "document"
                a.put(JSONObject().put("type", t).put("mime_type", last.fileMime).put("data", b64(last.fileBytes)))
            }
            val full = if (withSystemInText) "SYSTEM INSTRUCTIONS:\n$system\n\n$text" + (if (json) "\n\nReturn ONLY valid JSON." else "") else text
            a.put(JSONObject().put("type", "text").put("text", full))
            return a
        }
        fun body(simple: Boolean): JSONObject {
            val b = JSONObject().put("model", model.removePrefix("models/")).put("store", false).put("input", content(simple))
            if (!simple) {
                b.put("system_instruction", system)
                if (json) b.put("response_format", JSONObject().put("type", "text").put("mime_type", "application/json"))
            }
            if (search) b.put("tools", JSONArray().put(JSONObject().put("type", "google_search")))
            return b
        }
        fun post(b: JSONObject): JSONObject {
            val req = Request.Builder().url("https://generativelanguage.googleapis.com/v1beta/interactions")
                .header("x-goog-api-key", apiKey.trim())
                .post(b.toString().toRequestBody("application/json".toMediaType())).build()
            http.newCall(req).execute().use { resp ->
                val txt = resp.body?.string() ?: ""
                if (!resp.isSuccessful) {
                    val err = try { JSONObject(txt).optJSONObject("error")?.optString("message") } catch (_: Exception) { null }
                    throw GeminiError(err ?: "HTTP ${resp.code}", resp.code)
                }
                return JSONObject(txt)
            }
        }
        val o = try { post(body(false)) } catch (e: GeminiError) { if (e.code == 400) post(body(true)) else throw e }
        // output text = text items of model_output steps; sources = any {uri,title}
        val sb = StringBuilder()
        val sources = mutableListOf<Pair<String, String>>()
        fun walkSources(v: Any?) {
            when (v) {
                is JSONObject -> {
                    val u = v.optString("uri", v.optString("url", ""))
                    if (u.startsWith("http")) sources += v.optString("title").ifBlank { u } to u
                    v.keys().forEach { walkSources(v.opt(it)) }
                }
                is JSONArray -> for (i in 0 until v.length()) walkSources(v.opt(i))
            }
        }
        val steps = o.optJSONArray("steps") ?: JSONArray()
        for (i in 0 until steps.length()) {
            val st = steps.optJSONObject(i) ?: continue
            val type = st.optString("type")
            if (type == "model_output") {
                val c = st.optJSONArray("content") ?: JSONArray()
                for (k in 0 until c.length()) { val it = c.optJSONObject(k) ?: continue; if (it.optString("type") == "text") sb.append(it.optString("text")) }
            }
            if (type == "model_output" || type.contains("search")) walkSources(st)
        }
        if (sb.isBlank()) o.optString("output_text").takeIf { it.isNotBlank() }?.let { sb.append(it) }
        if (sb.isBlank() && o.optString("status") == "failed") throw GeminiError(o.optJSONObject("error")?.optString("message") ?: "Interaction failed", 500)
        return GenResult(com.friday.tutor.data.Translit.toRoman(sb.toString().trim()), sources.filter { !it.second.contains("googleapis.com") }.distinctBy { it.second })
    }

    private fun generateClassic(
        apiKey: String,
        model: String,
        system: String,
        history: List<ChatMsg>,
        json: Boolean = false,
        search: Boolean = false,
    ): GenResult {
        val contents = JSONArray()
        for (m in history) {
            val parts = JSONArray()
            if (m.imageJpeg != null) {
                parts.put(JSONObject().put("inlineData", JSONObject().put("mimeType", "image/jpeg")
                    .put("data", android.util.Base64.encodeToString(m.imageJpeg, android.util.Base64.NO_WRAP))))
            }
            if (m.fileBytes != null && m.fileMime != null) {
                parts.put(JSONObject().put("inlineData", JSONObject().put("mimeType", m.fileMime)
                    .put("data", android.util.Base64.encodeToString(m.fileBytes, android.util.Base64.NO_WRAP))))
            }
            parts.put(JSONObject().put("text", m.text.ifBlank { "(file)" }))
            contents.put(JSONObject().put("role", if (m.fromUser) "user" else "model").put("parts", parts))
        }
        val body = JSONObject()
            .put("contents", contents)
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system))))
        if (json) body.put("generationConfig", JSONObject().put("responseMimeType", "application/json"))
        if (search) body.put("tools", JSONArray().put(JSONObject().put("googleSearch", JSONObject())))

        val m = model.removePrefix("models/")
        val req = Request.Builder()
            .url("https://generativelanguage.googleapis.com/v1beta/models/$m:generateContent")
            .header("x-goog-api-key", apiKey.trim())
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .build()
        http.newCall(req).execute().use { resp ->
            val txt = resp.body?.string() ?: ""
            if (!resp.isSuccessful) {
                val err = try { JSONObject(txt).optJSONObject("error")?.optString("message") } catch (_: Exception) { null }
                throw GeminiError(err ?: "HTTP ${resp.code}", resp.code)
            }
            val o = JSONObject(txt)
            val cand = o.optJSONArray("candidates")?.optJSONObject(0)
            val parts = cand?.optJSONObject("content")?.optJSONArray("parts")
            val sb = StringBuilder()
            if (parts != null) for (i in 0 until parts.length()) {
                val p = parts.optJSONObject(i) ?: continue
                if (p.optBoolean("thought")) continue
                sb.append(p.optString("text"))
            }
            val sources = mutableListOf<Pair<String, String>>()
            cand?.optJSONObject("groundingMetadata")?.optJSONArray("groundingChunks")?.let { ch ->
                for (i in 0 until ch.length()) {
                    val web = ch.optJSONObject(i)?.optJSONObject("web") ?: continue
                    val uri = web.optString("uri")
                    if (uri.isNotBlank()) sources.add(web.optString("title").ifBlank { uri } to uri)
                }
            }
            return GenResult(com.friday.tutor.data.Translit.toRoman(sb.toString().trim()), sources.distinctBy { it.second })
        }
    }

    fun isQuota(e: Exception): Boolean {
        val m = (e.message ?: "").lowercase()
        return (e as? GeminiError)?.code == 429 || "quota" in m || "rate limit" in m || "resource_exhausted" in m || "resource has been exhausted" in m
    }

    /** Short, clear message for the user instead of Google's long error text. */
    fun friendly(e: Exception): String = when {
        isQuota(e) -> "Aap ki Gemini key ki had (quota) khatam ho gayi hai — Friday ne saare models try kiye. Kuch der/kal dobara try karein, ya aistudio.google.com/rate-limit par dekhein kaunsa model chal raha hai, ya billing on karein."
        (e.message ?: "").contains("API key not valid", true) || (e as? GeminiError)?.code == 400 && (e.message ?: "").contains("key", true) -> "Gemini key sahi nahi — Settings mein dobara paste karein."
        (e as? GeminiError)?.code == 403 -> "Is key ko is model ki ijazat nahi (403)."
        else -> e.message ?: "Error"
    } + ((e.message ?: "").substringAfter("[Sab models:", "").let { if (it.isBlank()) "" else "\n\nDetail: " + it.trimEnd(']').take(500) + "\n(Settings → 🔧 Key test se poori jaanch karein)" })

    private fun isModelMissing(e: GeminiError): Boolean {
        val m = (e.message ?: "").lowercase()
        return e.code == 404 || "not found" in m || "not supported" in m || "is not available" in m
    }

    /**
     * Tries the preferred model, then the other known models if it doesn't exist for this key,
     * and retries without Google Search if the plan doesn't allow it.
     */
    fun generateSmart(
        apiKey: String, models: List<String>, system: String, history: List<ChatMsg>,
        json: Boolean = false, search: Boolean = false, onSearchDisabled: () -> Unit = {},
    ): GenResult {
        var last: Exception? = null
        val errs = mutableListOf<String>()
        var useSearch = search
        for (model in models.distinct().filter { it.isNotBlank() }) {
            var attempts = 0
            while (attempts < 3) {
                attempts++
                try {
                    return generateFull(apiKey, model, system, history, json, useSearch)
                } catch (e: GeminiError) {
                    last = e
                    val m = (e.message ?: "").lowercase()
                    // free tier may not include Google Search grounding: try once without it
                    if (useSearch && ("search" in m || "grounding" in m || "tool" in m || isQuota(e))) {
                        useSearch = false
                        onSearchDisabled()
                        continue
                    }
                    errs += "$model: ${e.code} ${(e.message ?: "").take(90)}"
                    if (isQuota(e) && attempts <= 2 && model == "gemini-helium") { Thread.sleep(13_000); continue }   // free tier = 5 requests/minute
                    if (isModelMissing(e) || isQuota(e)) break   // try the next model (each model has its own free quota)
                    throw e
                }
            }
        }
        val first = last as? GeminiError
        throw GeminiError((first?.message ?: "No model available") + if (errs.size > 1) "\n\n[Sab models: " + errs.joinToString(" | ") + "]" else "", first?.code ?: -1)
    }

    /** Old helper kept for compatibility. */
    fun generateWithFallback(
        apiKey: String, model: String, system: String, history: List<ChatMsg>,
        json: Boolean = false, search: Boolean = false, onSearchDisabled: () -> Unit = {},
    ): String = generateSmart(apiKey, listOf(model), system, history, json, search, onSearchDisabled).text
}
