package com.friday.tutor.live

import android.util.Base64
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** Callbacks from a Gemini Live session. All are called on OkHttp's thread. */
interface LiveListener {
    fun onSetupComplete() {}
    fun onAudio(pcm: ByteArray) {}
    fun onInputText(text: String) {}
    fun onOutputText(text: String) {}
    fun onInterrupted() {}
    fun onTurnComplete() {}
    fun onResumeHandle(handle: String) {}
    fun onGoAway() {}
    fun onToolCall(id: String, name: String, args: JSONObject) {}
    fun onClosed(code: Int, reason: String, error: Throwable?) {}
}

data class LiveConfig(
    val apiKey: String,
    val model: String,
    val voice: String,
    val systemPrompt: String,
    val search: Boolean,
    val resumeHandle: String? = null,
    val functions: JSONArray? = null,
)

/** Raw WebSocket client for the Gemini Live API (BidiGenerateContent). */
class GeminiLive(private val cfg: LiveConfig, private val listener: LiveListener) {

    private var ws: WebSocket? = null
    @Volatile var isOpen = false
        private set

    fun connect() {
        val url = "wss://generativelanguage.googleapis.com/ws/" +
            "google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent"
        // key in the header: works for old AIza keys and the new AQ. keys
        val req = Request.Builder().url(url).header("x-goog-api-key", cfg.apiKey.trim()).build()
        ws = client.newWebSocket(req, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                isOpen = true
                webSocket.send(setupMessage().toString())
            }

            override fun onMessage(webSocket: WebSocket, text: String) = handle(text)

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) = handle(bytes.utf8())

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                isOpen = false
                webSocket.close(1000, null)
                listener.onClosed(code, reason, null)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                isOpen = false
                val body = try { response?.body?.string() } catch (_: Exception) { null }
                listener.onClosed(response?.code ?: -1, body ?: (t.message ?: "connection failed"), t)
            }
        })
    }

    private fun setupMessage(): JSONObject {
        val setup = JSONObject()
        setup.put("model", if (cfg.model.startsWith("models/")) cfg.model else "models/${cfg.model}")
        setup.put("generationConfig", JSONObject()
            .put("responseModalities", JSONArray().put("AUDIO"))
            .put("speechConfig", JSONObject().put("voiceConfig",
                JSONObject().put("prebuiltVoiceConfig", JSONObject().put("voiceName", cfg.voice)))))
        setup.put("systemInstruction", JSONObject().put("parts",
            JSONArray().put(JSONObject().put("text", cfg.systemPrompt))))
        val tools = JSONArray()
        if (cfg.search) tools.put(JSONObject().put("googleSearch", JSONObject()))
        if (cfg.functions != null && cfg.functions.length() > 0) tools.put(JSONObject().put("functionDeclarations", cfg.functions))
        if (tools.length() > 0) setup.put("tools", tools)
        setup.put("inputAudioTranscription", JSONObject())
        setup.put("outputAudioTranscription", JSONObject())
        setup.put("contextWindowCompression", JSONObject().put("slidingWindow", JSONObject()))
        setup.put("sessionResumption", JSONObject().apply {
            if (!cfg.resumeHandle.isNullOrBlank()) put("handle", cfg.resumeHandle)
        })
        return JSONObject().put("setup", setup)
    }

    private fun handle(text: String) {
        val msg = try { JSONObject(text) } catch (e: Exception) { return }

        if (msg.has("setupComplete")) listener.onSetupComplete()

        msg.optJSONObject("serverContent")?.let { sc ->
            sc.optJSONObject("modelTurn")?.optJSONArray("parts")?.let { parts ->
                for (i in 0 until parts.length()) {
                    val inline = parts.optJSONObject(i)?.optJSONObject("inlineData") ?: continue
                    val data = inline.optString("data")
                    if (data.isNotEmpty()) {
                        try { listener.onAudio(Base64.decode(data, Base64.DEFAULT)) } catch (_: Exception) {}
                    }
                }
            }
            sc.optJSONObject("inputTranscription")?.optString("text")?.let { if (it.isNotEmpty()) listener.onInputText(com.friday.tutor.data.Translit.toRoman(it)) }
            sc.optJSONObject("outputTranscription")?.optString("text")?.let { if (it.isNotEmpty()) listener.onOutputText(com.friday.tutor.data.Translit.toRoman(it)) }
            if (sc.optBoolean("interrupted")) listener.onInterrupted()
            if (sc.optBoolean("turnComplete")) listener.onTurnComplete()
        }

        msg.optJSONObject("sessionResumptionUpdate")?.let { u ->
            val h = u.optString("newHandle")
            if (u.optBoolean("resumable", true) && h.isNotBlank()) listener.onResumeHandle(h)
        }
        if (msg.has("goAway")) listener.onGoAway()

        msg.optJSONObject("toolCall")?.optJSONArray("functionCalls")?.let { calls ->
            for (i in 0 until calls.length()) {
                val c = calls.optJSONObject(i) ?: continue
                listener.onToolCall(c.optString("id"), c.optString("name"), c.optJSONObject("args") ?: JSONObject())
            }
        }
    }

    fun sendAudio(pcm16k: ByteArray, len: Int) {
        val b64 = Base64.encodeToString(pcm16k, 0, len, Base64.NO_WRAP)
        ws?.send("""{"realtimeInput":{"audio":{"data":"$b64","mimeType":"audio/pcm;rate=16000"}}}""")
    }

    fun sendVideoFrame(jpeg: ByteArray) {
        val b64 = Base64.encodeToString(jpeg, Base64.NO_WRAP)
        ws?.send("""{"realtimeInput":{"video":{"data":"$b64","mimeType":"image/jpeg"}}}""")
    }

    /** Sends a hidden text turn (e.g. "the call just started, greet the learner"). */
    fun sendText(text: String) {
        val msg = JSONObject().put("clientContent", JSONObject()
            .put("turns", JSONArray().put(JSONObject().put("role", "user")
                .put("parts", JSONArray().put(JSONObject().put("text", text)))))
            .put("turnComplete", true))
        ws?.send(msg.toString())
    }

    fun sendToolResponse(id: String, name: String, response: JSONObject) {
        val msg = JSONObject().put("toolResponse", JSONObject().put("functionResponses",
            JSONArray().put(JSONObject().put("id", id).put("name", name).put("response", response))))
        ws?.send(msg.toString())
    }

    fun close() {
        isOpen = false
        try { ws?.close(1000, "bye") } catch (_: Exception) {}
        ws = null
    }

    companion object {
        val client: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .readTimeout(0, TimeUnit.MILLISECONDS)
                .pingInterval(20, TimeUnit.SECONDS)
                .build()
        }
    }
}
