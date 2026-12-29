package com.friday.tutor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.friday.tutor.agent.Agent
import com.friday.tutor.agent.AgentStore
import com.friday.tutor.agent.InboxItem
import com.friday.tutor.cloud.CloudSync
import com.friday.tutor.data.TaskStore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun ago(t: Long): String { if (t <= 0) return "abhi tak nahi"; val m = (System.currentTimeMillis() - t) / 60000; return when { m < 1 -> "abhi"; m < 60 -> "$m min pehle"; m < 1440 -> "${m / 60} ghante pehle"; else -> SimpleDateFormat("d MMM", Locale.ENGLISH).format(Date(t)) } }

/** Tasks & Inbox: Friday works on assigned tasks by herself and drops updates in the Inbox. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AgentScreen(onBack: () -> Unit, startTab: String = "inbox") {
    val ctx = LocalContext.current
    var tab by remember { mutableStateOf(startTab) }
    var tick by remember { mutableStateOf(0) }
    val inbox = remember(tick) { AgentStore.inbox(ctx) }
    val tasks = remember(tick) { AgentStore.tasks(ctx) }
    val todos = remember(tick) { TaskStore.all(ctx) }
    var open by remember { mutableStateOf<InboxItem?>(null) }
    var title by remember { mutableStateOf("") }
    var instr by remember { mutableStateOf("") }
    var hours by remember { mutableStateOf(3) }
    var msg by remember { mutableStateOf("") }

    open?.let { x ->
        Window("📥 ${x.taskTitle}", onBack = { open = null; tick++ }) {
            SectionCard {
                Text(SimpleDateFormat("d MMM yyyy, h:mm a", Locale.ENGLISH).format(Date(x.t)), color = TextDim, fontSize = 12.sp)
                Text(x.headline, color = TextMain, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Md(x.md)
                ExportBar(x.headline) { x.md + "\n\n## Sources\n" + x.sources.joinToString("\n") { "- ${it.first}: ${it.second}" } }
            }
            SourcesList(x.sources)
        }
        return
    }

    Window("📥 Tasks & Inbox", onBack) {
        Row { Pill("📥 Inbox (${inbox.count { !it.read }} naye)", tab == "inbox") { tab = "inbox" }; Pill("🤖 Friday ke tasks (${tasks.size})", tab == "tasks", Violet) { tab = "tasks" }; Pill("✅ To-do", tab == "todo", Green) { tab = "todo" } }
        when (tab) {
            "inbox" -> {
                if (inbox.isEmpty()) SectionCard { Text("Abhi koi update nahi. 'Friday ke tasks' mein koi kaam dein — wo khud kaam karti rahegi aur nayi cheezein yahan bhejegi.", color = TextDim, fontSize = 13.sp) }
                inbox.forEach { x ->
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Card).clickable { AgentStore.markRead(ctx, x.id); open = x; CloudSync.request(ctx, 10) }.padding(12.dp)) {
                        Text("${if (!x.read) "🔴 " else ""}${x.taskTitle} · ${ago(x.t)}", color = TextDim, fontSize = 11.sp)
                        Text(x.headline, color = TextMain, fontSize = 15.sp, fontWeight = if (!x.read) FontWeight.Bold else FontWeight.Normal)
                    }
                }
            }
            "tasks" -> {
                SectionCard("＋ Friday ko naya kaam dein") {
                    OutlinedTextField(title, { title = it }, label = { Text("Naam (e.g. 'Cranberry research', 'Gold daily view')") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(instr, { instr = it }, minLines = 3, modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                        label = { Text("Kya karna hai? (e.g. 'UTI aur cranberry par nayi studies aur khabrein dhoondo, sirf nayi cheez batao')") })
                    Text("Kitni dafa check kare:", color = TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
                    FlowRow { listOf(1, 3, 6, 12, 24).forEach { h -> Pill(if (h == 24) "Roz" else "Har ${h}h", hours == h, Violet) { hours = h } } }
                    Button(onClick = {
                        val t = AgentStore.new(title.ifBlank { instr.take(40) }, instr, hours)
                        AgentStore.upsert(ctx, t); Agent.runNow(ctx, t.id); title = ""; instr = ""; msg = "✅ Task ban gaya. Pehla update thori der mein Inbox mein aayega."; tick++; CloudSync.request(ctx, 5)
                    }, enabled = instr.isNotBlank(), colors = ButtonDefaults.buttonColors(containerColor = Pink), modifier = Modifier.padding(top = 6.dp)) { Text("Task do") }
                    if (msg.isNotBlank()) Text(msg, color = TextMain, fontSize = 12.sp)
                }
                tasks.sortedByDescending { it.created }.forEach { t ->
                    SectionCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(t.title, color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                                Text("${if (t.everyHours >= 24) "Roz" else "Har ${t.everyHours} ghante"} · aakhri dafa: ${ago(t.lastRun)} · ${t.runs} runs", color = TextDim, fontSize = 11.sp)
                                if (t.lastError.isNotBlank()) Text("⚠ ${t.lastError}", color = Amber, fontSize = 11.sp)
                            }
                            Switch(t.active, { AgentStore.upsert(ctx, t.copy(active = it)); tick++ }, colors = SwitchDefaults.colors(checkedTrackColor = Pink))
                        }
                        Text(t.instruction, color = TextDim, fontSize = 12.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(onClick = { Agent.runNow(ctx, t.id); msg = "▶ '${t.title}' chal raha hai…"; tab = "tasks" }) { Text("▶ Abhi chalao", color = Pink) }
                            TextButton(onClick = { AgentStore.delete(ctx, t.id); tick++; CloudSync.request(ctx, 5) }) { Text("🗑 Hatao", color = TextDim) }
                        }
                    }
                }
            }
            else -> {
                if (todos.isEmpty()) SectionCard { Text("Koi to-do nahi. Call ya chat mein kahein: 'yaad dila dena kal 10 baje…'", color = TextDim, fontSize = 13.sp) }
                todos.sortedBy { it.done }.forEach { t ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Card).padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(t.done, { TaskStore.setDone(ctx, t.id, it); tick++ }, colors = CheckboxDefaults.colors(checkedColor = Green))
                        Column(Modifier.weight(1f)) {
                            Text(t.text, color = if (t.done) TextDim else TextMain, fontSize = 14.sp)
                            if (t.due > 0) Text("⏰ " + SimpleDateFormat("d MMM, h:mm a", Locale.ENGLISH).format(Date(t.due)), color = TextDim, fontSize = 11.sp)
                        }
                        TextButton(onClick = { TaskStore.delete(ctx, t.id); tick++ }) { Text("🗑") }
                    }
                }
            }
        }
    }
}
