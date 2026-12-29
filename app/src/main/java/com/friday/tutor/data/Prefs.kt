package com.friday.tutor.data

import android.content.Context

class Prefs(context: Context) {
    private val sp = context.applicationContext.getSharedPreferences("friday", Context.MODE_PRIVATE)

    var apiKey: String
        get() = sp.getString("api_key", "") ?: ""
        set(v) = sp.edit().putString("api_key", v.trim()).apply()

    var liveModel: String
        get() = sp.getString("live_model", DEFAULT_LIVE_MODEL) ?: DEFAULT_LIVE_MODEL
        set(v) = sp.edit().putString("live_model", v.trim()).apply()

    var textModel: String
        get() = sp.getString("text_model", DEFAULT_TEXT_MODEL) ?: DEFAULT_TEXT_MODEL
        set(v) = sp.edit().putString("text_model", v.trim()).apply()

    var voice: String
        get() = sp.getString("voice", "Leda") ?: "Leda"
        set(v) = sp.edit().putString("voice", v).apply()

    /** "slow", "normal" or "fast" */
    var speed: String
        get() = sp.getString("speed", "normal") ?: "normal"
        set(v) = sp.edit().putString("speed", v).apply()

    /** Live Google Search during calls (turned off automatically if the key's plan doesn't allow it) */
    var searchEnabled: Boolean
        get() = true            // v3: live internet search is always on
        set(@Suppress("UNUSED_PARAMETER") v) { }

    /** Stops Friday from hearing her own voice through the loudspeaker */
    var echoGuard: Boolean
        get() = sp.getBoolean("echo_guard", true)
        set(v) = sp.edit().putBoolean("echo_guard", v).apply()

    /** Conversation language: "mixed" (Urdu + English), "urdu" or "english" */
    var language: String
        get() = sp.getString("language", "mixed") ?: "mixed"
        set(v) = sp.edit().putString("language", v).apply()

    /** English coaching: "off", "light" (only important mistakes, mostly after the conversation) or "active" */
    var coaching: String
        get() = sp.getString("coaching", "light") ?: "light"
        set(v) = sp.edit().putString("coaching", v).apply()

    /** Tell the user who is calling (needs phone permissions) */
    var callerAnnounce: Boolean
        get() = sp.getBoolean("caller_announce", false)
        set(v) = sp.edit().putBoolean("caller_announce", v).apply()

    /** Optional photo used as Friday's picture (path inside app storage) */
    var avatarPath: String
        get() = sp.getString("avatar", "") ?: ""
        set(v) = sp.edit().putString("avatar", v).apply()

    var showCaptions: Boolean
        get() = sp.getBoolean("captions", true)
        set(v) = sp.edit().putBoolean("captions", v).apply()

    companion object {
        const val DEFAULT_LIVE_MODEL = "gemini-3.8-live"
        const val DEFAULT_TEXT_MODEL = "gemini-helium"

        val LIVE_MODELS = listOf(
            "gemini-3.8-live",
            "gemini-4-live",
            "gemini-3.1-flash-live-preview",
            "gemini-2.5-flash-native-audio-preview-12-2025",
        )
        val TEXT_MODELS = listOf(
            "gemini-helium",          // Dec 2026: the model new free-tier projects get
            "gemini-3.5-flash-lite",
            "gemini-3.1-flash-lite",
            "gemini-3.6-flash",
            "gemini-3.8-flash",
            "gemini-flash-lite-latest",
            "gemini-flash-latest",
            "gemini-2.5-flash-lite",
            "gemini-2.5-flash",
        )
        /** Female voices; Leda is described by Google as "youthful" */
        val VOICES = listOf(
            "Leda" to "Youthful",
            "Zephyr" to "Bright",
            "Autonoe" to "Bright",
            "Aoede" to "Breezy",
            "Laomedeia" to "Upbeat",
            "Kore" to "Firm",
        )
    }
}
