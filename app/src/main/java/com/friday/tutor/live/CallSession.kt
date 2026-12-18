package com.friday.tutor.live

import android.content.Context
import android.media.AudioManager
import com.friday.tutor.data.Prefs
import com.friday.tutor.data.ProfileStore
import com.friday.tutor.data.Prompts
import com.friday.tutor.tools.Tools
import org.json.JSONObject
import kotlin.concurrent.thread
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

enum class CallStatus { CONNECTING, LIVE, RECONNECTING, ENDED, ERROR }

data class Line(val fromUser: Boolean, val text: String)

data class CallUi(
    val status: CallStatus = CallStatus.CONNECTING,
    val error: String = "",
    val note: String = "",
    val startedAt: Long = 0L,
    val muted: Boolean = false,
    val lines: List<Line> = emptyList(),
    val routes: List<AudioRoute> = emptyList(),
    val route: AudioRoute = AudioRoute.SPEAKER,
    val phoneBanner: String = "",
    val endRequested: Boolean = false,
    val lastAction: String = "",
)

/**
 * One voice/video call with Friday: microphone -> Gemini Live -> speaker,
 * with live transcripts, automatic reconnection and session resumption.
 */
class CallSession(private val context: Context, val video: Boolean) {
    private val prefs = Prefs(context)
    private val _ui = MutableStateFlow(CallUi())
    val ui: StateFlow<CallUi> = _ui

    private val player = VoicePlayer()
    private var mic: MicStreamer? = null
    @Volatile private var live: GeminiLive? = null
    @Volatile private var setupDone = false
    @Volatile private var ended = false
    @Volatile private var greeted = false
    @Volatile private var resumeHandle: String? = null
    @Volatile private var searchOn = prefs.searchEnabled
    private var reconnects = 0
    private val lines = mutableListOf<Line>()
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val router = AudioRouter(audioManager) { routes, route -> _ui.update { it.copy(routes = routes, route = route) } }
    @Volatile private var onPhoneCall = false
    private val phone = PhoneCallMonitor(context,
        onRinging = { caller -> onPhoneRinging(caller) },
        onInCall = { onPhoneOffHook() },
        onIdle = { onPhoneIdle() })

    /** Friday's mouth level 0..1 (for the avatar) */
    val fridayLevel: Float get() = player.level
    val fridaySpeaking: Boolean get() = player.isSpeaking
    @Volatile var userLevel = 0f
        private set

    fun start() {
        _ui.value = CallUi(status = CallStatus.CONNECTING, startedAt = System.currentTimeMillis())
        router.start()
        phone.start()
        player.start()
        connect()
    }

    private fun connect() {
        setupDone = false
        val profile = ProfileStore.load(context)
        val cfg = LiveConfig(
            apiKey = prefs.apiKey,
            model = prefs.liveModel,
            voice = prefs.voice,
            systemPrompt = Prompts.call(context, profile, video, prefs, searchOn),
            search = searchOn,
            resumeHandle = resumeHandle,
            functions = Tools.declarations(),
        )
        val session = arrayOfNulls<GeminiLive>(1)
        val l = GeminiLive(cfg, object : LiveListener {
            fun mine() = live === session[0] && !ended

            override fun onSetupComplete() {
                if (!mine()) return
                setupDone = true
                reconnects = 0
                _ui.update { it.copy(status = CallStatus.LIVE, error = "") }
                if (!greeted) {
                    greeted = true
                    session[0]?.sendText(
                        "(System note: the call has just connected. Greet the user warmly now in one or two short " +
                            "sentences, in the conversation language, and ask how you can help or continue an open topic.)"
                    )
                }
                startMic()
            }

            override fun onAudio(pcm: ByteArray) { if (mine() && !onPhoneCall) player.enqueue(pcm) }

            override fun onToolCall(id: String, name: String, args: JSONObject) {
                if (!mine()) return
                val ws = session[0] ?: return
                thread(isDaemon = true) {
                    val r = Tools.run(context, name, args)
                    ws.sendToolResponse(id, name, r.json)
                    val label = when (name) {
                        "save_memory" -> "🧠 Remembered"
                        "create_note" -> "📝 Note created: ${args.optString("title")}"
                        "add_to_note" -> "📝 Added to: ${args.optString("title")}"
                        "rewrite_note" -> "📝 Note updated: ${args.optString("title")}"
                        "delete_note" -> "🗑 Note deleted"
                        "add_task" -> "⏰ Task saved"
                        "complete_task" -> "✅ Task done"
                        "search_memory" -> "🔎 Checking memory…"
                        "mg_market" -> "🥇 Metal Guardian: market"
                        "mg_my_trading" -> "🥇 Metal Guardian: your trade"
                        "mg_signal_report" -> "🥇 Metal Guardian: signal report"
                        "mg_app_code" -> "🥇 Metal Guardian: reading the app"
                        else -> ""
                    }
                    _ui.update { it.copy(lastAction = label, endRequested = it.endRequested || r.endCall) }
                }
            }

            override fun onInputText(text: String) { if (mine()) addText(true, text) }

            override fun onOutputText(text: String) { if (mine()) addText(false, text) }

            override fun onInterrupted() { if (mine()) player.flush() }

            override fun onResumeHandle(handle: String) { if (mine()) resumeHandle = handle }

            override fun onGoAway() { if (mine()) reconnect() }

            override fun onClosed(code: Int, reason: String, error: Throwable?) {
                if (!mine()) return
                val r = reason.lowercase()
                if (!setupDone) {
                    if (searchOn && ("quota" in r || "search" in r || "tool" in r || "grounding" in r)) {
                        // This API plan does not allow live search: continue without it.
                        searchOn = false
                        prefs.searchEnabled = false
                        _ui.update { it.copy(note = "Live Google Search is off (not allowed on your API plan).") }
                        connect()
                        return
                    }
                    if (resumeHandle != null && reconnects < 3) {
                        // resumption failed – start a fresh session
                        resumeHandle = null
                        reconnects++
                        connect()
                        return
                    }
                    fail(explain(code, reason))
                    return
                }
                reconnect()
            }
        })
        session[0] = l
        live = l
        l.connect()
    }

    private fun reconnect() {
        if (ended) return
        if (reconnects >= 4) {
            fail("Connection lost. Please check your internet and call again.")
            return
        }
        reconnects++
        _ui.update { it.copy(status = CallStatus.RECONNECTING) }
        val old = live
        live = null
        old?.close()
        connect()
    }

    private fun startMic() {
        if (mic != null) return
        val m = MicStreamer { buf, n, lvl ->
            userLevel = lvl
            val l = live
            if (ended || l == null || !setupDone || _ui.value.muted || onPhoneCall) return@MicStreamer
            if (prefs.echoGuard && player.isSpeaking && lvl < 0.45f) {
                // While Friday is talking through the loudspeaker, send silence so she
                // doesn't hear herself. Speaking loudly still interrupts her.
                l.sendAudio(ByteArray(n), n)
            } else {
                l.sendAudio(buf, n)
            }
        }
        if (!m.start()) {
            fail("Microphone could not be started. Please allow microphone permission.")
            return
        }
        mic = m
    }

    @Synchronized
    private fun addText(fromUser: Boolean, text: String) {
        val last = lines.lastOrNull()
        if (last != null && last.fromUser == fromUser) {
            lines[lines.size - 1] = Line(fromUser, (last.text + text).replace(Regex("\\s+"), " "))
        } else {
            lines.add(Line(fromUser, text.trimStart()))
        }
        val snapshot = lines.toList()
        _ui.update { it.copy(lines = snapshot) }
    }

    fun sendFrame(jpeg: ByteArray) {
        val l = live
        if (!ended && setupDone && l != null) l.sendVideoFrame(jpeg)
    }

    fun setMuted(m: Boolean) = _ui.update { it.copy(muted = m) }

    /** Ends the call and returns the transcript. */
    @Synchronized
    fun end(): List<Line> {
        if (!ended) {
            ended = true
            mic?.stop(); mic = null
            player.stop()
            live?.close(); live = null
            phone.stop()
            router.stop()
            if (_ui.value.status != CallStatus.ERROR) _ui.update { it.copy(status = CallStatus.ENDED) }
        }
        return lines.toList()
    }

    private fun fail(msg: String) {
        _ui.update { it.copy(status = CallStatus.ERROR, error = msg) }
        end()
    }

    private fun explain(code: Int, reason: String): String {
        val r = reason.lowercase()
        return when {
            "api key not valid" in r || "api_key_invalid" in r || code == 400 && "key" in r ->
                "Your Gemini API key is not valid. Please check it in Settings."
            "not found" in r || "not supported" in r || code == 404 ->
                "The voice model \"${prefs.liveModel}\" is not available for your key. Choose another Live model in Settings."
            "quota" in r || "exhausted" in r || code == 429 ->
                "Your API quota is used up for now. Try again later or choose another model in Settings."
            "permission" in r || code == 403 ->
                "Your API key doesn't have permission for this model. Choose another Live model in Settings."
            code == -1 -> "Could not connect. Please check your internet connection."
            else -> "Call failed ($code): ${reason.take(160)}"
        }
    }

    fun selectRoute(r: AudioRoute) = router.select(r)

    // ------------------------------------------------------------ phone calls

    private fun onPhoneRinging(caller: String?) {
        val who = caller ?: "someone"
        _ui.update { it.copy(phoneBanner = "📞 Incoming call from $who") }
        if (setupDone && !ended) {
            live?.sendText("(System note: the user's phone is ringing — incoming call from $who. " +
                "In one short sentence tell them who is calling and that you'll wait.)")
        }
    }

    private fun onPhoneOffHook() {
        onPhoneCall = true
        player.flush()
        _ui.update { it.copy(phoneBanner = "📞 On a phone call — Friday is waiting") }
    }

    private fun onPhoneIdle() {
        val wasOnCall = onPhoneCall
        onPhoneCall = false
        router.reapply()
        _ui.update { it.copy(phoneBanner = "") }
        if (setupDone && !ended) {
            live?.sendText(if (wasOnCall) "(System note: the user finished their phone call and is back. Welcome them back in one short sentence and continue where you stopped.)"
            else "(System note: the phone call was not answered / ended. Continue the conversation.)")
        }
    }
}
