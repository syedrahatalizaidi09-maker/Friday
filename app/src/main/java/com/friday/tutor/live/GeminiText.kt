package com.friday.tutor.live

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

data class ChatMsg(val fromUser: Boolean, val text: String)

class GeminiError(msg: String, val code: Int) : IOException(msg)

/** Simple REST client for text generation (chat + reports). */
object GeminiText {
    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .build()

    /** Blocking call – run on Dispatchers.IO. */
    fun generate(
        apiKey: String,
        model: String,
        system: String,
        history: List<ChatMsg>,
        json: Boolean = false,
        search: Boolean = false,
    ): String {
        val contents = JSONArray()
        for (m in history) {
            contents.put(JSONObject().put("role", if (m.fromUser) "user" else "model")
                .put("parts", JSONArray().put(JSONObject().put("text", m.text))))
        }
        val body = JSONObject()
            .put("contents", contents)
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system))))
        if (json) body.put("generationConfig", JSONObject().put("responseMimeType", "application/json"))
        if (search) body.put("tools", JSONArray().put(JSONObject().put("googleSearch", JSONObject())))

        val m = model.removePrefix("models/")
        val req = Request.Builder()
            .url("https://generativelanguage.googleapis.com/v1beta/models/$m:generateContent")
            .header("x-goog-api-key", apiKey)
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .build()
        http.newCall(req).execute().use { resp ->
            val txt = resp.body?.string() ?: ""
            if (!resp.isSuccessful) {
                val err = try { JSONObject(txt).optJSONObject("error")?.optString("message") } catch (_: Exception) { null }
                throw GeminiError(err ?: "HTTP ${resp.code}", resp.code)
            }
            val o = JSONObject(txt)
            val parts = o.optJSONArray("candidates")?.optJSONObject(0)
                ?.optJSONObject("content")?.optJSONArray("parts") ?: return ""
            val sb = StringBuilder()
            for (i in 0 until parts.length()) sb.append(parts.optJSONObject(i)?.optString("text") ?: "")
            return sb.toString().trim()
        }
    }

    /** Same as [generate] but retries once without search if the plan doesn't allow it. */
    fun generateWithFallback(
        apiKey: String, model: String, system: String, history: List<ChatMsg>,
        json: Boolean = false, search: Boolean = false, onSearchDisabled: () -> Unit = {},
    ): String = try {
        generate(apiKey, model, system, history, json, search)
    } catch (e: GeminiError) {
        val m = (e.message ?: "").lowercase()
        if (search && ("search" in m || "quota" in m || "tool" in m || "grounding" in m)) {
            onSearchDisabled()
            generate(apiKey, model, system, history, json, false)
        } else throw e
    }
}
