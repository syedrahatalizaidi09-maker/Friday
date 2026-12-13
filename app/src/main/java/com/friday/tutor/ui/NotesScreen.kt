package com.friday.tutor.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.friday.tutor.data.Note
import com.friday.tutor.data.NotesStore
import com.friday.tutor.data.Prefs
import com.friday.tutor.data.TaskStore
import com.friday.tutor.live.ChatMsg
import com.friday.tutor.live.GeminiText
import com.friday.tutor.live.SessionProcessor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Notes/documents Friday created (by voice or chat) + tasks & reminders. */
@Composable
fun NotesScreen(onBack: () -> Unit, onOpen: (String) -> Unit) {
    val ctx = LocalContext.current
    var notes by remember { mutableStateOf(NotesStore.all(ctx)) }
    var tasks by remember { mutableStateOf(TaskStore.all(ctx)) }
    var tab by remember { mutableStateOf(0) }
    var query by remember { mutableStateOf("") }
    var newNote by remember { mutableStateOf(false) }
    var newTask by remember { mutableStateOf(false) }
    val fmt = remember { SimpleDateFormat("d MMM yyyy, HH:mm", Locale.ENGLISH) }

    Column(Modifier.fillMaxSize().systemBarsPadding()) {
        TopBar("Notes & tasks", onBack) {
            TextButton(onClick = { if (tab == 0) newNote = true else newTask = true }) { Text("+ New") }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("📝 Notes (${notes.size})", "⏰ Tasks (${tasks.count { !it.done }})").forEachIndexed { i, l ->
                Text(l, color = if (tab == i) Bg else TextMain, fontSize = 14.sp,
                    modifier = Modifier.weight(1f).clip(RoundedCornerShape(50)).background(if (tab == i) Pink else Card)
                        .clickable { tab = i }.padding(vertical = 10.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
        }
        Text(
            if (tab == 0) "Tip: in a call say \"Friday, ye points note karo, file ka naam … rakhna\" or \"… wali file mein ye add karo\"."
            else "Tip: say \"Friday, kal subah 9 baje mujhe … yaad dilana\".",
            color = TextDim, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp)
        )
        if (tab == 0) {
            OutlinedTextField(query, { query = it }, placeholder = { Text("Search notes") }, singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp), shape = RoundedCornerShape(14.dp))
            val shown = notes.filter { query.isBlank() || it.title.contains(query, true) || it.content.contains(query, true) }
            LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 6.dp)) {
                if (shown.isEmpty()) item { Text("No notes yet.", color = TextDim, modifier = Modifier.padding(16.dp)) }
                items(shown, key = { it.id }) { n ->
                    SectionCard(modifier = Modifier.clickable { onOpen(n.id) }) {
                        Text(n.title, color = TextMain, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        Text(n.content.lines().filter { it.isNotBlank() }.take(2).joinToString(" · ").take(120),
                            color = TextDim, fontSize = 13.sp)
                        Text("Updated ${fmt.format(Date(n.updated))}", color = TextDim, fontSize = 11.sp)
                    }
                }
            }
        } else {
            LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
                if (tasks.isEmpty()) item { Text("No tasks yet.", color = TextDim, modifier = Modifier.padding(16.dp)) }
                items(tasks.sortedBy { it.done }, key = { it.id }) { t ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(t.done, { d -> TaskStore.setDone(ctx, t.id, d); tasks = TaskStore.all(ctx) })
                        Column(Modifier.weight(1f)) {
                            Text(t.text, color = if (t.done) TextDim else TextMain, fontSize = 15.sp)
                            if (t.due > 0) Text("⏰ ${fmt.format(Date(t.due))}", color = Amber, fontSize = 12.sp)
                        }
                        TextButton(onClick = { TaskStore.delete(ctx, t.id); tasks = TaskStore.all(ctx) }) { Text("✕", color = TextDim) }
                    }
                }
            }
        }
    }

    if (newNote) {
        var title by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { newNote = false },
            title = { Text("New note") },
            text = { OutlinedTextField(title, { title = it }, label = { Text("Title") }, singleLine = true) },
            confirmButton = {
                TextButton(onClick = {
                    val n = NotesStore.create(ctx, title, "")
                    newNote = false; notes = NotesStore.all(ctx); onOpen(n.id)
                }, enabled = title.isNotBlank()) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { newNote = false }) { Text("Cancel") } }
        )
    }
    if (newTask) {
        var text by remember { mutableStateOf("") }
        var due by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { newTask = false },
            title = { Text("New task") },
            text = {
                Column {
                    OutlinedTextField(text, { text = it }, label = { Text("Task") })
                    OutlinedTextField(due, { due = it }, label = { Text("Reminder (YYYY-MM-DD HH:MM, optional)") }, singleLine = true,
                        modifier = Modifier.padding(top = 8.dp))
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    TaskStore.add(ctx, text, TaskStore.parseDue(due))
                    newTask = false; tasks = TaskStore.all(ctx)
                }, enabled = text.isNotBlank()) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { newTask = false }) { Text("Cancel") } }
        )
    }
}

@Composable
fun NoteDetailScreen(noteId: String, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx) }
    var note by remember { mutableStateOf(NotesStore.get(ctx, noteId)) }
    var editing by remember { mutableStateOf(false) }
    var title by remember { mutableStateOf(note?.title ?: "") }
    var content by remember { mutableStateOf(note?.content ?: "") }
    var busy by remember { mutableStateOf(false) }
    var summary by remember { mutableStateOf("") }
    var confirmDelete by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val n: Note = note ?: run { onBack(); return }

    fun save() {
        note = NotesStore.save(ctx, n.copy(title = title.trim().ifBlank { n.title }, content = content, updated = System.currentTimeMillis()))
        editing = false
    }

    Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
        TopBar(if (editing) "Edit note" else n.title, { if (editing) save(); onBack() }) {
            TextButton(onClick = { if (editing) save() else editing = true }) { Text(if (editing) "Save" else "Edit") }
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            if (editing) {
                OutlinedTextField(title, { title = it }, label = { Text("Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(content, { content = it }, label = { Text("Content (# heading, - point)") },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 300.dp).padding(top = 8.dp))
            } else {
                SectionCard {
                    if (n.content.isBlank()) Text("Empty note. Tap Edit, or ask Friday in a call to add points.", color = TextDim)
                    n.content.lines().forEach { l ->
                        val t = l.trim()
                        when {
                            t.startsWith("#") -> Text(t.trimStart('#').trim(), color = Pink, fontSize = 17.sp, fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(top = 8.dp, bottom = 2.dp))
                            t.startsWith("- ") || t.startsWith("* ") || t.startsWith("• ") ->
                                Text("•  " + t.drop(2).replace("**", ""), color = TextMain, fontSize = 15.sp, modifier = Modifier.padding(vertical = 2.dp))
                            t.isEmpty() -> Spacer(Modifier.height(6.dp))
                            else -> Text(t.replace("**", ""), color = TextMain, fontSize = 15.sp)
                        }
                    }
                }
                ExportBar(n.title) { n.content }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        busy = true
                        scope.launch {
                            summary = try {
                                withContext(Dispatchers.IO) {
                                    GeminiText.generateSmart(prefs.apiKey, SessionProcessor.textModels(prefs),
                                        "Summarise the user's note clearly in bullet points, in the same language as the note.",
                                        listOf(ChatMsg(true, "Title: ${n.title}\n\n${n.content}"))).text
                                }
                            } catch (e: Exception) { "⚠️ ${e.message}" }
                            busy = false
                        }
                    }, enabled = !busy && n.content.isNotBlank()) { Text("✨ Summarise") }
                    OutlinedButton(onClick = { confirmDelete = true }) { Text("🗑 Delete", color = Red) }
                }
                if (busy) CircularProgressIndicator(color = Pink, modifier = Modifier.padding(12.dp))
                if (summary.isNotBlank()) SectionCard("Summary") {
                    Text(summary, color = TextMain, fontSize = 14.sp)
                    Button(onClick = {
                        note = NotesStore.append(ctx, n, "\n## Summary\n$summary"); summary = ""
                        Toast.makeText(ctx, "Summary added to the note", Toast.LENGTH_SHORT).show()
                    }, colors = ButtonDefaults.buttonColors(containerColor = Pink), modifier = Modifier.padding(top = 8.dp)) {
                        Text("Add to note", color = Bg)
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete \"${n.title}\"?") },
            confirmButton = { TextButton(onClick = { NotesStore.delete(ctx, n.id); confirmDelete = false; onBack() }) { Text("Delete", color = Red) } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } }
        )
    }
}
