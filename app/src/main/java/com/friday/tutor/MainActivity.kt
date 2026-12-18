package com.friday.tutor

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.friday.tutor.data.NotesStore
import com.friday.tutor.data.Prefs
import com.friday.tutor.data.ProfileStore
import com.friday.tutor.data.SessionStore
import com.friday.tutor.data.TaskStore
import com.friday.tutor.live.CallSession
import com.friday.tutor.live.Line
import com.friday.tutor.live.SessionProcessor
import com.friday.tutor.ui.Bg
import com.friday.tutor.ui.CallScreen
import com.friday.tutor.ui.ChatScreen
import com.friday.tutor.ui.FitnessScreen
import com.friday.tutor.ui.FridayTheme
import com.friday.tutor.ui.HomeActions
import com.friday.tutor.ui.HomeScreen
import com.friday.tutor.ui.MemoryScreen
import com.friday.tutor.ui.NoteDetailScreen
import com.friday.tutor.ui.NotesScreen
import com.friday.tutor.ui.PracticeScreen
import com.friday.tutor.ui.ProgressScreen
import com.friday.tutor.ui.ReportScreen
import com.friday.tutor.ui.ReportState
import com.friday.tutor.ui.ReportsScreen
import com.friday.tutor.ui.SessionDetailScreen
import com.friday.tutor.ui.SettingsScreen
import com.friday.tutor.cloud.CloudSync
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class Screen { HOME, CALL, REPORT, CHAT, PRACTICE, PROGRESS, SETTINGS, NOTES, NOTE, MEMORY, REPORTS, SESSION, FITNESS }

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { FridayTheme { App() } }
    }

    override fun onResume() { super.onResume(); CloudSync.request(this, 1) }
    override fun onPause() { super.onPause(); CloudSync.request(this, 0) }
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
    var noteId by remember { mutableStateOf("") }
    var sessionId by remember { mutableStateOf("") }
    var chatSeed by remember { mutableStateOf<String?>(null) }
    var language by remember { mutableStateOf(prefs.language) }
    var refresh by remember { mutableStateOf(0) }

    fun home() { profile = ProfileStore.load(ctx); refresh++; screen = Screen.HOME; CloudSync.request(ctx, 5) }

    // online sync: every 2 minutes while the app is open; refresh the screen when another device changed data
    LaunchedEffect(Unit) { while (true) { delay(120_000); CloudSync.request(ctx, 0) } }
    val cloudChanged by CloudSync.changed.collectAsState()
    LaunchedEffect(cloudChanged) {
        if (cloudChanged > 0) { profile = ProfileStore.load(ctx); language = prefs.language; refresh++ }
    }

    val notifPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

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
                withContext(Dispatchers.IO) { SessionProcessor.run(ctx.applicationContext, lines, minutes, mode) }
            } catch (e: Exception) {
                report = ReportState(false, null,
                    "Your conversation was saved, but the report couldn't be created: ${e.message}\nYou can create it later in Reports.", minutes)
                profile = ProfileStore.load(ctx)
                return@launch
            }
            report = ReportState(false, r, "", minutes)
            profile = ProfileStore.load(ctx)
        }
    }

    fun openSession(id: String) {
        sessionId = id
        val s = SessionStore.load(ctx, id) ?: return
        val existing = SessionProcessor.reportOf(s)
        screen = Screen.SESSION
        if (existing != null) { report = ReportState(false, existing, "", s.minutes); return }
        report = ReportState(true, minutes = s.minutes)
        scope.launch {
            report = try {
                val r = withContext(Dispatchers.IO) {
                    SessionProcessor.run(ctx.applicationContext, s.lines.map { Line(it.first, it.second) }, s.minutes, s.mode, existing = s)
                }
                ReportState(false, r, "", s.minutes)
            } catch (e: Exception) {
                ReportState(false, null, "Couldn't create the report: ${e.message}", s.minutes)
            }
        }
    }

    fun hangUp() {
        val s = call ?: return
        val minutes = (((System.currentTimeMillis() - s.ui.value.startedAt) / 60000).toInt()).coerceAtLeast(1)
        val lines = s.end()
        call = null
        if (lines.any { it.fromUser && it.text.isNotBlank() }) analyse(lines, minutes, if (s.video) "Video call" else "Voice call")
        else home()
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
        fun missing(p: String) = ContextCompat.checkSelfPermission(ctx, p) != PackageManager.PERMISSION_GRANTED
        val needed = buildList {
            if (missing(Manifest.permission.RECORD_AUDIO)) add(Manifest.permission.RECORD_AUDIO)
            if (video && missing(Manifest.permission.CAMERA)) add(Manifest.permission.CAMERA)
            // optional: pause Friday during normal phone calls, Bluetooth headsets
            if (missing(Manifest.permission.READ_PHONE_STATE)) add(Manifest.permission.READ_PHONE_STATE)
            if (Build.VERSION.SDK_INT >= 31 && missing(Manifest.permission.BLUETOOTH_CONNECT)) add(Manifest.permission.BLUETOOTH_CONNECT)
        }
        if (needed.isEmpty()) startCall(video) else permLauncher.launch(needed.toTypedArray())
    }

    BackHandler(enabled = screen != Screen.HOME) {
        when (screen) {
            Screen.CALL -> hangUp()
            Screen.SETTINGS -> if (prefs.apiKey.isNotBlank()) home()
            Screen.NOTE -> screen = Screen.NOTES
            Screen.SESSION -> screen = Screen.REPORTS
            else -> home()
        }
    }

    Box(Modifier.fillMaxSize().background(Bg)) {
        when (screen) {
            Screen.HOME -> {
                val tasks = remember(refresh) { TaskStore.all(ctx).count { !it.done } }
                val notes = remember(refresh) { NotesStore.all(ctx).size }
                HomeScreen(
                    profile, prefs.avatarPath, language, tasks, notes,
                    HomeActions(
                        onVoice = { requestCall(false) },
                        onVideo = { requestCall(true) },
                        onChat = { if (prefs.apiKey.isBlank()) screen = Screen.SETTINGS else { chatSeed = null; screen = Screen.CHAT } },
                        onNotes = { screen = Screen.NOTES },
                        onMemory = { screen = Screen.MEMORY },
                        onReports = { screen = Screen.REPORTS },
                        onPractice = {
                            if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                                practiceOnlyRequest = true
                                permLauncher.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
                            }
                            screen = Screen.PRACTICE
                        },
                        onFitness = { screen = Screen.FITNESS },
                        onGold = {
                            if (prefs.apiKey.isBlank()) screen = Screen.SETTINGS
                            else { chatSeed = "Metal Guardian: gold market ka abhi kya haal hai? Mera trade aur signals bhi dekh kar samjhao."; screen = Screen.CHAT }
                        },
                        onProgress = { screen = Screen.PROGRESS },
                        onSettings = { screen = Screen.SETTINGS },
                        onLanguage = { language = it; prefs.language = it },
                    )
                )
            }
            Screen.CALL -> call?.let { CallScreen(it, prefs, onHangUp = { hangUp() }) } ?: home()
            Screen.REPORT -> ReportScreen(report, onPractice = { screen = Screen.PRACTICE }, onDone = { home() })
            Screen.CHAT -> ChatScreen(
                initialMessage = chatSeed,
                onBack = { home() },
                onFeedback = { lines -> analyse(lines, 0, "Chat") },
            )
            Screen.PRACTICE -> PracticeScreen(onBack = { home() })
            Screen.PROGRESS -> ProgressScreen(onBack = { home() })
            Screen.SETTINGS -> SettingsScreen(firstRun = prefs.apiKey.isBlank()) { language = prefs.language; home() }
            Screen.NOTES -> NotesScreen(onBack = { home() }, onOpen = { noteId = it; screen = Screen.NOTE })
            Screen.NOTE -> NoteDetailScreen(noteId, onBack = { screen = Screen.NOTES })
            Screen.MEMORY -> MemoryScreen(onBack = { home() })
            Screen.REPORTS -> ReportsScreen(onBack = { home() }, onOpen = { openSession(it) })
            Screen.SESSION -> SessionDetailScreen(
                sessionId, report,
                SessionStore.load(ctx, sessionId)?.lines ?: emptyList(),
                onBack = { screen = Screen.REPORTS },
                onPractice = { screen = Screen.PRACTICE },
            )
            Screen.FITNESS -> FitnessScreen(onBack = { home() }, onAskFriday = { msg -> chatSeed = msg; screen = Screen.CHAT })
        }
    }
}

/** Set when we only ask for the microphone for practice mode (not to start a call). */
private var practiceOnlyRequest = false
