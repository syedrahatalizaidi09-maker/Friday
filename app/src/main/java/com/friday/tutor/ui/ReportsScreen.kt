package com.friday.tutor.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.friday.tutor.data.SessionStore
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** All saved sessions (calls/chats) with their reports. */
@Composable
fun ReportsScreen(onBack: () -> Unit, onOpen: (String) -> Unit) {
    val ctx = LocalContext.current
    val sessions by remember { mutableStateOf(SessionStore.all(ctx)) }
    val fmt = remember { SimpleDateFormat("EEE d MMM yyyy, HH:mm", Locale.ENGLISH) }
    Column(Modifier.fillMaxSize().systemBarsPadding()) {
        TopBar("Session reports", onBack)
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            if (sessions.isEmpty()) item { Text("No sessions yet. Call or chat with Friday first.", color = TextDim, modifier = Modifier.padding(16.dp)) }
            items(sessions, key = { it.id }) { s ->
                val title = try { JSONObject(s.reportJson).optString("title") } catch (e: Exception) { "" }
                SectionCard(modifier = Modifier.clickable { onOpen(s.id) }) {
                    Text(title.ifBlank { s.mode }, color = TextMain, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Text("${fmt.format(Date(s.date))} · ${s.mode} · ${s.minutes} min", color = TextDim, fontSize = 12.sp)
                    Text(s.summary.ifBlank { "Report not created yet — tap to create it." }, color = TextMain, fontSize = 13.sp,
                        maxLines = 3, modifier = Modifier.padding(top = 4.dp))
                }
            }
        }
    }
}

/** One saved session: report (created now if missing) + transcript. */
@Composable
fun SessionDetailScreen(id: String, state: ReportState, transcript: List<Pair<Boolean, String>>, onBack: () -> Unit, onPractice: () -> Unit) {
    var showTranscript by remember { mutableStateOf(false) }
    if (showTranscript) {
        Column(Modifier.fillMaxSize().systemBarsPadding()) {
            TopBar("Transcript", { showTranscript = false })
            LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
                items(transcript) { (u, t) ->
                    Text((if (u) "You: " else "Friday: ") + t, color = if (u) TextMain else Pink, fontSize = 14.sp,
                        modifier = Modifier.padding(vertical = 4.dp))
                }
                item { ExportBar("Transcript $id") { transcript.joinToString("\n") { (u, t) -> "- " + (if (u) "You: " else "Friday: ") + t } } }
            }
        }
    } else {
        Column(Modifier.fillMaxSize()) {
            ReportScreen(state, onPractice = onPractice, onDone = onBack, onTranscript = { showTranscript = true })
        }
    }
}
