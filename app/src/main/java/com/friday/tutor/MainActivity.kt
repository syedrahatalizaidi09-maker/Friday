package com.friday.tutor

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.friday.tutor.data.Prefs
import com.friday.tutor.data.ProfileStore
import com.friday.tutor.live.CallSession
import com.friday.tutor.live.Line
import com.friday.tutor.live.ReportGenerator
import com.friday.tutor.ui.Bg
import com.friday.tutor.ui.CallScreen
import com.friday.tutor.ui.ChatScreen
import com.friday.tutor.ui.FridayTheme
import com.friday.tutor.ui.HomeScreen
import com.friday.tutor.ui.PracticeScreen
import com.friday.tutor.ui.ProgressScreen
import com.friday.tutor.ui.ReportScreen
import com.friday.tutor.ui.ReportState
import com.friday.tutor.ui.SettingsScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class Screen { HOME, CALL, REPORT, CHAT, PRACTICE, PROGRESS, SETTINGS }

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { FridayTheme { App() } }
    }
}

@Composable
private fun App() {
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx) }
    val scope = rememberCoroutineScope()
    var screen by remember { mutableStateOf(if (prefs.apiKey.isBlank()) Screen.SETTINGS else Screen.HOME) }
    var profile by remember { mutableStateOf(ProfileStore.load(ctx)) }
    var call by remember { mutableStateOf<CallSession?>(null) }
    var report by remember { mutableStateOf(ReportState(loading = false)) }
    var pendingVideo by remember { mutableStateOf(false) }

    fun startCall(video: Boolean) {
        val s = CallSession(ctx.applicationContext, video)
        call = s
        screen = Screen.CALL
        s.start()
    }

    fun analyse(lines: List<Line>, minutes: Int, mode: String) {
        report = ReportState(loading = true, minutes = minutes)
        screen = Screen.REPORT
        scope.launch {
            val r = try {
                withContext(Dispatchers.IO) { ReportGenerator.run(ctx.applicationContext, lines, minutes, mode) }
            } catch (e: Exception) {
                report = ReportState(false, null, "Couldn't create feedback: ${e.message}", minutes)
                profile = ProfileStore.load(ctx)
                return@launch
            }
            report = ReportState(false, r, "", minutes)
            profile = ProfileStore.load(ctx)
        }
    }

    fun hangUp() {
        val s = call ?: return
        val minutes = (((System.currentTimeMillis() - s.ui.value.startedAt) / 60000).toInt()).coerceAtLeast(1)
        val lines = s.end()
        call = null
        if (lines.count { it.fromUser } >= 2) analyse(lines, minutes, if (s.video) "Video call" else "Voice call")
        else screen = Screen.HOME
    }

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        if (practiceOnlyRequest) { practiceOnlyRequest = false; return@rememberLauncherForActivityResult }
        val micOk = res[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (micOk) startCall(pendingVideo)
        else Toast.makeText(ctx, "Friday needs the microphone to talk with you.", Toast.LENGTH_LONG).show()
    }

    fun requestCall(video: Boolean) {
        if (prefs.apiKey.isBlank()) { screen = Screen.SETTINGS; return }
        pendingVideo = video
        val needed = buildList {
            if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
                add(Manifest.permission.RECORD_AUDIO)
            if (video && ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED)
                add(Manifest.permission.CAMERA)
        }
        if (needed.isEmpty()) startCall(video) else permLauncher.launch(needed.toTypedArray())
    }

    BackHandler(enabled = screen != Screen.HOME) {
        when (screen) {
            Screen.CALL -> hangUp()
            Screen.SETTINGS -> if (prefs.apiKey.isNotBlank()) screen = Screen.HOME
            else -> { profile = ProfileStore.load(ctx); screen = Screen.HOME }
        }
    }

    Box(Modifier.fillMaxSize().background(Bg)) {
        when (screen) {
            Screen.HOME -> HomeScreen(
                profile = profile,
                onVoice = { requestCall(false) },
                onVideo = { requestCall(true) },
                onChat = { if (prefs.apiKey.isBlank()) screen = Screen.SETTINGS else screen = Screen.CHAT },
                onPractice = {
                    if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                        micForPractice(permLauncher)
                    }
                    screen = Screen.PRACTICE
                },
                onProgress = { screen = Screen.PROGRESS },
                onSettings = { screen = Screen.SETTINGS },
            )
            Screen.CALL -> call?.let { CallScreen(it, prefs, onHangUp = { hangUp() }) } ?: run { screen = Screen.HOME }
            Screen.REPORT -> ReportScreen(
                report,
                onPractice = { screen = Screen.PRACTICE },
                onDone = { profile = ProfileStore.load(ctx); screen = Screen.HOME },
            )
            Screen.CHAT -> ChatScreen(
                onBack = { screen = Screen.HOME },
                onFeedback = { lines -> analyse(lines, 0, "Chat") },
            )
            Screen.PRACTICE -> PracticeScreen(onBack = { screen = Screen.HOME })
            Screen.PROGRESS -> ProgressScreen(onBack = { profile = ProfileStore.load(ctx); screen = Screen.HOME })
            Screen.SETTINGS -> SettingsScreen(firstRun = prefs.apiKey.isBlank()) {
                profile = ProfileStore.load(ctx)
                screen = Screen.HOME
            }
        }
    }
}

/** Ask for the microphone without starting a call (practice mode). */
private var practiceOnlyRequest = false
private fun micForPractice(launcher: androidx.activity.result.ActivityResultLauncher<Array<String>>) {
    practiceOnlyRequest = true
    launcher.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
}
