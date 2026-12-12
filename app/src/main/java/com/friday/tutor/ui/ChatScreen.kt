package com.friday.tutor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.friday.tutor.data.Prefs
import com.friday.tutor.data.ProfileStore
import com.friday.tutor.data.Prompts
import com.friday.tutor.live.ChatMsg
import com.friday.tutor.live.GeminiText
import com.friday.tutor.live.Line
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Text chat with Friday (corrections shown as "✏️ Better: …"). */
@Composable
fun ChatScreen(onBack: () -> Unit, onFeedback: (List<Line>) -> Unit) {
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx) }
    val messages = remember { mutableStateListOf<ChatMsg>() }
    var input by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    fun ask() {
        busy = true
        scope.launch {
            val reply = try {
                withContext(Dispatchers.IO) {
                    val profile = ProfileStore.load(ctx)
                    val opener = ChatMsg(true, "(System note: the chat just opened. Greet the learner warmly and ask a question.)")
                    val history = listOf(opener) + messages.takeLast(30)
                    GeminiText.generateWithFallback(
                        prefs.apiKey, prefs.textModel, Prompts.chat(profile, prefs.searchEnabled), history,
                        search = prefs.searchEnabled, onSearchDisabled = { prefs.searchEnabled = false }
                    )
                }
            } catch (e: Exception) {
                "⚠️ ${e.message ?: "Something went wrong"}"
            }
            messages.add(ChatMsg(false, reply.ifBlank { "…" }))
            busy = false
        }
    }

    LaunchedEffect(Unit) { if (messages.isEmpty() && prefs.apiKey.isNotBlank()) ask() }
    LaunchedEffect(messages.size) { if (messages.isNotEmpty()) listState.animateScrollToItem(messages.size - 1) }

    Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
        TopBar("Chat with Friday", onBack) {
            TextButton(onClick = {
                onFeedback(messages.map { Line(it.fromUser, it.text) })
            }, enabled = messages.count { it.fromUser } >= 2) { Text("Feedback") }
        }
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp),
            state = listState,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(messages) { m -> Bubble(m) }
            if (busy) item {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(8.dp)) {
                    CircularProgressIndicator(Modifier.size(18.dp), color = Pink, strokeWidth = 2.dp)
                    Text("  Friday is typing…", color = TextDim, fontSize = 13.sp)
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = input, onValueChange = { input = it },
                modifier = Modifier.weight(1f),
                placeholder = { Text("Type in English (or ask how to say something)…") },
                shape = RoundedCornerShape(20.dp), maxLines = 4,
            )
            IconButton(
                onClick = {
                    val t = input.trim()
                    if (t.isNotEmpty() && !busy) {
                        messages.add(ChatMsg(true, t))
                        input = ""
                        ask()
                    }
                }
            ) { Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send", tint = Pink) }
        }
    }
}

@Composable
private fun Bubble(m: ChatMsg) {
    Box(Modifier.fillMaxWidth(), contentAlignment = if (m.fromUser) Alignment.CenterEnd else Alignment.CenterStart) {
        Text(
            m.text,
            color = if (m.fromUser) Bg else TextMain,
            fontSize = 15.sp,
            modifier = Modifier
                .widthIn(max = 300.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(if (m.fromUser) Pink else Card)
                .padding(horizontal = 14.dp, vertical = 10.dp)
        )
    }
}
