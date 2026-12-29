package com.friday.tutor.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.friday.tutor.data.Backup
import com.friday.tutor.data.Profile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EnglishWindow(profile: Profile, language: String, onBack: () -> Unit, onVoice: () -> Unit, onVideo: () -> Unit, onPractice: () -> Unit,
                  onProgress: () -> Unit, onReports: () -> Unit, onLanguage: (String) -> Unit) {
    Window("🗣 English & baat cheet", onBack) {
        val last = profile.sessions.firstOrNull()
        SectionCard("Aap ki progress") {
            Text("${profile.sessions.size} sessions${last?.scores?.let { " · aakhri score ${it.average}/100" } ?: ""}", color = TextMain, fontSize = 14.sp)
            if (last != null && last.summary.isNotBlank()) Text(last.summary, color = TextDim, fontSize = 12.sp)
        }
        ActionCard("📞", "Voice call", "Friday se live baat, ghaltiyon ki correction", Pink, onClick = onVoice)
        ActionCard("🎥", "Video call", "Camera ke saath live baat", Violet, onClick = onVideo)
        ActionCard("🎯", "Practice", "Offline jumle dohrayen", Green, onClick = onPractice)
        ActionCard("📈", "Progress", "Score, ghaltiyan, naye alfaaz", Amber, onClick = onProgress)
        ActionCard("🗂", "Reports", "Har call ki report", Violet, onClick = onReports)
        SectionCard("Baat ki zabaan") {
            FlowRow {
                Pill("Mix", language == "mixed") { onLanguage("mixed") }
                Pill("Urdu", language == "urdu") { onLanguage("urdu") }
                Pill("English", language == "english") { onLanguage("english") }
            }
        }
    }
}

@Composable
fun GoldWindow(onBack: () -> Unit, ask: (String) -> Unit) {
    Window("🥇 Gold · Metal Guardian", onBack) {
        Text("Friday aap ki Metal Guardian app ka data sirf parh sakti hai — trade nahi laga sakti, settings nahi badal sakti.", color = TextDim, fontSize = 12.sp)
        ActionCard("📊", "Market abhi", "Live price, robot ka analysis, news", Amber) { ask("Metal Guardian: gold market ka abhi kya haal hai? Robot ka analysis, news aur risk samjhao.") }
        ActionCard("📌", "Mera trade aur signals", "Open trade, signals, journal", Pink) { ask("Metal Guardian: mera open trade, signals aur journal dekh kar sachcha feedback do — kya ghalat kar raha hun?") }
        ActionCard("🧾", "Signal report", "Kaunse signals kitne kamyab", Green) { ask("Metal Guardian ki signal report dikhao: kaunse signal kitne kamyab hue, aur is se kya seekhna chahiye?") }
        ActionCard("🛠", "App review", "Metal Guardian ke features, bugs, behtari", Violet) { ask("Metal Guardian app ka code aur features review karo: kya kamzoriyan hain aur kya behtar ho sakta hai?") }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdviceWindow(onBack: () -> Unit, ask: (String) -> Unit) {
    var q by remember { mutableStateOf("") }
    var field by remember { mutableStateOf("Career") }
    val fields = listOf("Career", "Business", "Marketing", "Sales", "Paisa & investment", "Sehat", "Rishtay", "Padhai", "Tech", "Qanooni")
    Window("🧭 Mashwara (sachcha)", onBack) {
        Text("Friday khushamad nahi karti: aap ki ghaltiyan, risk aur behtar raasta saaf saaf batayegi. Zaroorat ho to internet se taaza maloomat bhi legi.", color = TextDim, fontSize = 12.sp)
        SectionCard("Field") { FlowRow { fields.forEach { f -> Pill(f, field == f, Violet) { field = f } } } }
        SectionCard("Aap ka sawal / situation") {
            OutlinedTextField(q, { q = it }, minLines = 4, modifier = Modifier.fillMaxWidth(), label = { Text("Poori situation likhein — jitni detail, utna behtar mashwara") })
            Button(onClick = { ask("[$field mashwara] $q\n\nMujhe sachcha, realistic mashwara do: meri ghaltiyan aur risk saaf batao, options ke fayde/nuksan, aur aapki recommendation wajah ke saath.") },
                enabled = q.isNotBlank(), colors = ButtonDefaults.buttonColors(containerColor = Pink), modifier = Modifier.padding(top = 6.dp)) { Text("Mashwara lo") }
        }
        ActionCard("🧪", "Mera plan check karo", "Plan likhein, Friday kamzoriyan dhoondegi", Amber) { ask("Main apna plan likh raha hun. Isko sakhti se check karo — kamzoriyan, ghalat assumptions, risk aur behtar version batao:\n") }
    }
}

@Composable
fun NotesMemoryWindow(notes: Int, onBack: () -> Unit, onNotes: () -> Unit, onMemory: () -> Unit, onTodo: () -> Unit) {
    Window("📝 Notes & Memory", onBack) {
        ActionCard("📝", "Notes", "$notes notes · bolkar ya likh kar", Pink, onClick = onNotes)
        ActionCard("🧠", "Friday ki memory", "Friday aap ke baare mein kya jaanti hai", Violet, onClick = onMemory)
        ActionCard("✅", "To-do & reminders", "Kaam aur yaad-dehaniyan", Green, onClick = onTodo)
    }
}

/** Data export / import (Settings). */
@Composable
fun DataCard() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var msg by remember { mutableStateOf("") }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch { msg = try { "✅ ${withContext(Dispatchers.IO) { Backup.import(ctx, uri) }} files wapas aa gayin. App dobara kholein." } catch (e: Exception) { "❌ ${e.message}" } }
    }
    SectionCard("💾 Data export / import") {
        Text("Friday ka saara data (memory, notes, tasks, inbox, reports, office kaam, uploaded files) ek .zip file mein. Gemini key shamil nahi hoti.", color = TextDim, fontSize = 12.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
            Button(onClick = { scope.launch { msg = try { val f = withContext(Dispatchers.IO) { Backup.export(ctx) }; Backup.share(ctx, f); "✅ ${f.name}" } catch (e: Exception) { "❌ ${e.message}" } } },
                colors = ButtonDefaults.buttonColors(containerColor = Pink)) { Text("Export") }
            OutlinedButton(onClick = { pick.launch(arrayOf("application/zip", "application/octet-stream")) }) { Text("Import") }
        }
        if (msg.isNotBlank()) Text(msg, color = TextMain, fontSize = 12.sp)
    }
}
