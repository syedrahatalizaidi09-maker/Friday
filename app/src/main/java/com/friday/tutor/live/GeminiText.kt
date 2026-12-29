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

    /** Blocking call – text plus web sources (when Google Search was used). */
    fun generateFull(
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
    }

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
        var useSearch = search
        for (model in models.distinct().filter { it.isNotBlank() }) {
            var attempts = 0
            while (attempts < 2) {
                attempts++
                try {
                    return generateFull(apiKey, model, system, history, json, useSearch)
                } catch (e: GeminiError) {
                    last = e
                    val m = (e.message ?: "").lowercase()
                    if (useSearch && ("search" in m || "grounding" in m || "tool" in m)) {
                        useSearch = false
                        onSearchDisabled()
                        continue
                    }
                    if (isModelMissing(e) || isQuota(e)) break   // try the next model (each model has its own free quota)
                    throw e
                }
            }
        }
        throw last ?: GeminiError("No model available", -1)
    }

    /** Old helper kept for compatibility. */
    fun generateWithFallback(
        apiKey: String, model: String, system: String, history: List<ChatMsg>,
        json: Boolean = false, search: Boolean = false, onSearchDisabled: () -> Unit = {},
    ): String = generateSmart(apiKey, listOf(model), system, history, json, search, onSearchDisabled).text
}
