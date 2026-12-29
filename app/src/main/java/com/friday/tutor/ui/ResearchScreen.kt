package com.friday.tutor.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.friday.tutor.agent.AgentStore
import com.friday.tutor.cloud.CloudSync
import com.friday.tutor.data.NotesStore
import com.friday.tutor.data.Prefs
import com.friday.tutor.office.OfficeAI
import com.friday.tutor.office.OfficeStore
import com.friday.tutor.research.Research
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Research window: web + studies (PubMed) + clinical trials, deep mode, summaries with sources. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ResearchScreen(onBack: () -> Unit, seedMode: String = "general", onOpenOffice: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx) }
    val scope = rememberCoroutineScope()
    var q by remember { mutableStateOf("") }
    var mode by remember { mutableStateOf(seedMode) }
    var busy by remember { mutableStateOf(false) }
    var step by remember { mutableStateOf("") }
    var res by remember { mutableStateOf<Research.Result?>(null) }

    fun go() {
        if (prefs.apiKey.isBlank()) { step = "Pehle Settings mein Gemini key daalein"; return }
        busy = true; res = null
        scope.launch {
            try {
                val r = withContext(Dispatchers.IO) { Research.run(prefs, q, mode) { step = it } }
                res = r; step = "✅ Research mukammal · notes mein save ho gayi"
                withContext(Dispatchers.IO) {
                    NotesStore.create(ctx, "Research: ${r.title}".take(80), r.md + "\n\n## Sources\n" + r.sources.joinToString("\n") { "- ${it.first}: ${it.second}" })
                }
                CloudSync.request(ctx, 5)
            } catch (e: Exception) { step = "❌ ${com.friday.tutor.live.GeminiText.friendly(e)}" }
            busy = false
        }
    }

    Window("🔬 Research", onBack) {
        SectionCard("Kis cheez par research karni hai?") {
            OutlinedTextField(q, { q = it }, minLines = 2, modifier = Modifier.fillMaxWidth(),
                label = { Text("e.g. 'Cranberry aur UTI prevention par latest studies', 'Pakistan pharma market 2026'") })
            FlowRow(Modifier.padding(top = 6.dp)) {
                Pill("🌐 Aam (web)", mode == "general") { mode = "general" }
                Pill("🧪 Medical & studies", mode == "medical", Green) { mode = "medical" }
                Pill("🧭 Deep research", mode == "deep", Violet) { mode = "deep" }
            }
            Text(when (mode) {
                "medical" -> "PubMed ki studies + ClinicalTrials.gov ke trials + web. Asli links ke saath."
                "deep" -> "Sawal ko 4-6 hisson mein tor kar har hissa alag research hota hai (2-4 minute)."
                else -> "Live internet se taaza maloomat, sources ke saath."
            }, color = TextDim, fontSize = 12.sp)
            Button(onClick = { go() }, enabled = !busy && q.isNotBlank(), colors = ButtonDefaults.buttonColors(containerColor = Pink),
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) { Text("🔎 Research karo", fontWeight = FontWeight.Bold) }
        }
        if (busy || step.isNotBlank()) SectionCard {
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth(), color = Pink)
            Text(step, color = TextMain, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
        }
        res?.let { r ->
            SectionCard {
                Md(r.md)
                ExportBar(r.title) { r.md + "\n\n## Sources\n" + r.sources.joinToString("\n") { "- ${it.first}: ${it.second}" } }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        OfficeStore.saveDoc(ctx, "Research - ${r.title}.md", "text", r.md, r.md.length.toLong(), null)
                        onOpenOffice()
                    }) { Text("📙 PPT/Report banao") }
                    OutlinedButton(onClick = {
                        AgentStore.upsert(ctx, AgentStore.new(r.title.take(60), "Keep tracking this topic and report anything new (new studies, news, numbers, decisions): $q", 6))
                        step = "📌 Task ban gaya — Friday har 6 ghante nayi cheezein dhoond kar Inbox mein degi"
                    }) { Text("📌 Track karo") }
                }
            }
            SourcesList(r.sources)
        }
    }
}
