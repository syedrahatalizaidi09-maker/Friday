package com.friday.tutor.ui

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.friday.tutor.data.NotesStore
import com.friday.tutor.data.Prefs
import com.friday.tutor.data.ProfileStore
import com.friday.tutor.data.Prompts
import com.friday.tutor.export.ExportFormat
import com.friday.tutor.export.Exporter
import com.friday.tutor.live.ChatMsg
import com.friday.tutor.live.GeminiText
import com.friday.tutor.live.Line
import com.friday.tutor.live.SessionProcessor
import kotlinx.coroutines.Dispatchers
import com.friday.tutor.mg.MetalGuardian
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

/** "Ask Friday": chat with photos, web search with sources, deep research, save/export answers. */
@Composable
fun ChatScreen(initialMessage: String?, onBack: () -> Unit, onFeedback: (List<Line>) -> Unit, title: String = "Ask Friday", extraSystem: String = "") {
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx) }
    val messages = remember { mutableStateListOf<ChatMsg>() }
    var input by remember { mutableStateOf(initialMessage ?: "") }
    var busy by remember { mutableStateOf(false) }
    var research by remember { mutableStateOf(false) }
    var image by remember { mutableStateOf<ByteArray?>(null) }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    fun toJpeg(b: Bitmap): ByteArray {
        val scale = minOf(1f, 1280f / maxOf(b.width, b.height))
        val s = if (scale < 1f) Bitmap.createScaledBitmap(b, (b.width * scale).toInt(), (b.height * scale).toInt(), true) else b
        return ByteArrayOutputStream().also { s.compress(Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray()
    }
    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) try {
            ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }?.let { image = toJpeg(it) }
        } catch (e: Exception) { Toast.makeText(ctx, "Couldn't open the photo", Toast.LENGTH_SHORT).show() }
    }
    val takePhoto = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { b: Bitmap? ->
        if (b != null) image = toJpeg(b)
    }

    fun ask(deep: Boolean) {
        busy = true
        scope.launch {
            val reply = try {
                withContext(Dispatchers.IO) {
                    val profile = ProfileStore.load(ctx)
                    val opener = ChatMsg(true, "(System note: the chat just opened. Greet the user warmly in one or two sentences.)")
                    if (deep) {
                        val topic = messages.last { it.fromUser }.text
                        val r = GeminiText.generateSmart(prefs.apiKey, SessionProcessor.textModels(prefs),
                            Prompts.chat(ctx, profile, prefs, true), listOf(ChatMsg(true, Prompts.research(topic))),
                            search = true, onSearchDisabled = { prefs.searchEnabled = false })
                        ChatMsg(false, r.text, sources = r.sources)
                    } else {
                        val history = listOf(opener) + messages.takeLast(30)
                        val lastUser = messages.lastOrNull { it.fromUser }?.text.orEmpty()
                        val mg = try { MetalGuardian.contextFor(ctx, lastUser) } catch (e: Exception) { "" }
                        val system = Prompts.chat(ctx, profile, prefs, prefs.searchEnabled) + extraSystem + if (mg.isBlank()) "" else
                            "\n\nLIVE DATA FROM METAL GUARDIAN (the user's own gold app; fetched just now; read-only — you cannot place trades or change its settings)\n" +
                            mg + "\nUse this data in your answer and say how fresh it is. Tested win-rates and signals are past results, never a guarantee; mention the real risks honestly and leave the decision to the user."
                        val r = GeminiText.generateSmart(prefs.apiKey, SessionProcessor.textModels(prefs),
                            system, history,
                            search = prefs.searchEnabled, onSearchDisabled = { prefs.searchEnabled = false })
                        ChatMsg(false, r.text.ifBlank { "…" }, sources = r.sources)
                    }
                }
            } catch (e: Exception) {
                ChatMsg(false, "⚠️ ${e.message ?: "Something went wrong"}")
            }
            messages.add(reply)
            busy = false
        }
    }

    fun send() {
        val t = input.trim()
        if ((t.isEmpty() && image == null) || busy) return
        messages.add(ChatMsg(true, t.ifEmpty { "What do you think about this photo?" }, imageJpeg = image))
        input = ""; image = null
        val deep = research
        research = false
        ask(deep)
    }

    LaunchedEffect(Unit) {
        if (prefs.apiKey.isNotBlank()) {
            if (!initialMessage.isNullOrBlank()) send() else if (messages.isEmpty()) ask(false)
        }
    }
    LaunchedEffect(messages.size, busy) { if (messages.isNotEmpty()) listState.animateScrollToItem(messages.size - 1 + if (busy) 1 else 0) }

    Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
        TopBar(title, onBack) {
            TextButton(onClick = {
                onFeedback(messages.map { Line(it.fromUser, it.text) })
            }, enabled = messages.count { it.fromUser } >= 2) { Text("Save & report") }
        }
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp),
            state = listState,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            itemsIndexed(messages) { i, m ->
                Bubble(m, onSave = {
                    val prev = messages.getOrNull(i - 1)?.text ?: "Friday answer"
                    val title = prev.take(50).ifBlank { "Friday answer" }
                    NotesStore.create(ctx, title, m.text + sourcesMd(m))
                    Toast.makeText(ctx, "Saved to Notes: $title", Toast.LENGTH_SHORT).show()
                }, onPdf = {
                    val title = (messages.getOrNull(i - 1)?.text ?: "Friday answer").take(50)
                    try { Exporter.share(ctx, title, m.text + sourcesMd(m), ExportFormat.PDF) } catch (_: Exception) {}
                })
            }
            if (busy) item {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(8.dp)) {
                    CircularProgressIndicator(Modifier.size(18.dp), color = Pink, strokeWidth = 2.dp)
                    Text(if (research) "  Researching…" else "  Friday is thinking…", color = TextDim, fontSize = 13.sp)
                }
            }
        }
        image?.let { img ->
            Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                val bmp = remember(img) { BitmapFactory.decodeByteArray(img, 0, img.size)?.asImageBitmap() }
                if (bmp != null) Image(bmp, null, Modifier.size(64.dp).clip(RoundedCornerShape(10.dp)), contentScale = ContentScale.Crop)
                TextButton(onClick = { image = null }) { Text("Remove photo") }
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Chip2("🖼 Gallery") { pickImage.launch("image/*") }
            Chip2("📷 Camera") { takePhoto.launch(null) }
            Chip2(if (research) "🔬 Deep research: ON" else "🔬 Deep research", research) { research = !research }
        }
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = input, onValueChange = { input = it },
                modifier = Modifier.weight(1f),
                placeholder = { Text(if (research) "What should I research?" else "Ask anything — Urdu or English…") },
                shape = RoundedCornerShape(20.dp), maxLines = 5,
            )
            IconButton(onClick = { send() }) { Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send", tint = Pink) }
        }
    }
}

private fun sourcesMd(m: ChatMsg): String =
    if (m.sources.isEmpty()) "" else "\n\n## Sources\n" + m.sources.joinToString("\n") { "- ${it.first}: ${it.second}" }

@Composable
private fun Chip2(label: String, on: Boolean = false, onClick: () -> Unit) {
    Text(label, color = if (on) Bg else TextMain, fontSize = 12.sp,
        modifier = Modifier.padding(4.dp).clip(RoundedCornerShape(50)).background(if (on) Pink else Card)
            .clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 6.dp))
}

@Composable
private fun Bubble(m: ChatMsg, onSave: () -> Unit, onPdf: () -> Unit) {
    val ctx = LocalContext.current
    Box(Modifier.fillMaxWidth(), contentAlignment = if (m.fromUser) Alignment.CenterEnd else Alignment.CenterStart) {
        Column(
            Modifier
                .widthIn(max = 320.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(if (m.fromUser) Pink else Card)
                .padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            m.imageJpeg?.let { img ->
                val bmp = remember(img) { BitmapFactory.decodeByteArray(img, 0, img.size)?.asImageBitmap() }
                if (bmp != null) Image(bmp, null, Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).padding(bottom = 6.dp))
            }
            SelectionContainer {
                Text(m.text.replace("**", ""), color = if (m.fromUser) Bg else TextMain, fontSize = 15.sp)
            }
            if (m.sources.isNotEmpty()) {
                Text("Sources", color = TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
                m.sources.take(8).forEachIndexed { i, (title, url) ->
                    Text("${i + 1}. $title", color = Violet, fontSize = 12.sp,
                        modifier = Modifier.clickable {
                            try { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } catch (_: Exception) {}
                        }.padding(vertical = 2.dp))
                }
            }
            if (!m.fromUser && m.text.length > 80 && !m.text.startsWith("⚠️")) {
                Row(Modifier.padding(top = 6.dp)) {
                    Text("📝 Save as note", color = TextDim, fontSize = 12.sp, modifier = Modifier.clickable(onClick = onSave).padding(end = 14.dp))
                    Text("⬇ PDF", color = TextDim, fontSize = 12.sp, modifier = Modifier.clickable(onClick = onPdf))
                }
            }
        }
    }
}
