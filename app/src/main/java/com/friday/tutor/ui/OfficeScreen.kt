package com.friday.tutor.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.friday.tutor.cloud.CloudSync
import com.friday.tutor.data.Prefs
import com.friday.tutor.office.OfficeAI
import com.friday.tutor.office.OfficeDoc
import com.friday.tutor.office.OfficeJob
import com.friday.tutor.office.OfficeStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun nameOf(ctx: Context, uri: Uri): String = try {
    ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
} catch (_: Exception) { null } ?: uri.lastPathSegment ?: "file"

fun openFile(ctx: Context, f: File, mime: String, share: Boolean) {
    val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
    val i = if (share) Intent(Intent.ACTION_SEND).apply { type = mime; putExtra(Intent.EXTRA_STREAM, uri) }
            else Intent(Intent.ACTION_VIEW).apply { setDataAndType(uri, mime) }
    i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    try { ctx.startActivity(if (share) Intent.createChooser(i, f.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) else i) }
    catch (_: Exception) { android.widget.Toast.makeText(ctx, "Is file ko kholne wali app (Word/Excel/PowerPoint/WPS) install karein", android.widget.Toast.LENGTH_LONG).show() }
}

private fun kindIcon(k: String) = when (k) { "excel", "xlsx", "csv" -> "📗"; "ppt", "pptx" -> "📙"; "pdf" -> "📕"; "image" -> "🖼"; else -> "📘" }

/** Office window: upload files → Friday makes Word / Excel / PPT in your style → automatic recheck → open / share / change. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OfficeScreen(onBack: () -> Unit, seedKind: String? = null) {
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx) }
    val scope = rememberCoroutineScope()
    var docs by remember { mutableStateOf(OfficeStore.docs(ctx)) }
    var jobs by remember { mutableStateOf(OfficeStore.jobs(ctx)) }
    val picked = remember { mutableStateListOf<String>() }
    var kind by remember { mutableStateOf(seedKind ?: "word") }
    var request by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var step by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<Pair<OfficeJob, File>?>(null) }
    var change by remember { mutableStateOf("") }
    var style by remember { mutableStateOf(OfficeStore.style(ctx)) }
    var showStyle by remember { mutableStateOf(false) }

    fun refresh() { docs = OfficeStore.docs(ctx); jobs = OfficeStore.jobs(ctx); style = OfficeStore.style(ctx) }

    fun importUris(uris: List<Uri>, learn: Boolean) {
        if (uris.isEmpty()) return
        if (prefs.apiKey.isBlank()) { step = "Pehle Settings mein Gemini key daalein"; return }
        busy = true
        scope.launch {
            for ((i, u) in uris.withIndex()) {
                val name = nameOf(ctx, u)
                step = "📥 Parh rahi hun (${i + 1}/${uris.size}): $name"
                try {
                    val d = withContext(Dispatchers.IO) {
                        val bytes = ctx.contentResolver.openInputStream(u)?.use { it.readBytes() } ?: throw Exception("file nahi khuli")
                        val doc = OfficeAI.import(ctx, prefs, name, ctx.contentResolver.getType(u), bytes)
                        if (learn) { step = "🧠 Aap ka andaz seekh rahi hun: $name"; OfficeAI.learnStyle(ctx, prefs, doc.text, "sample of the user's own work (${doc.kind})") }
                        doc
                    }
                    if (!learn) picked.add(d.id)
                    step = "✅ $name parh li"
                } catch (e: Exception) { step = "❌ $name: ${e.message}" }
            }
            refresh(); busy = false; CloudSync.request(ctx, 5)
        }
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { importUris(it, false) }
    val pickStyle = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { importUris(it, true) }
    val types = arrayOf("application/vnd.openxmlformats-officedocument.wordprocessingml.document", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "application/vnd.openxmlformats-officedocument.presentationml.presentation", "application/pdf", "text/csv", "text/plain", "image/*",
        "application/msword", "application/vnd.ms-excel", "application/vnd.ms-powerpoint", "application/octet-stream")

    fun make(prev: OfficeJob?, req: String) {
        if (prefs.apiKey.isBlank()) { step = "Pehle Settings mein Gemini key daalein"; return }
        busy = true; step = "…"
        scope.launch {
            try {
                val sel = if (prev != null) prev.docIds.mapNotNull { OfficeStore.doc(ctx, it) } else docs.filter { it.id in picked }
                val m = withContext(Dispatchers.IO) { OfficeAI.make(ctx, prefs, prev?.kind ?: kind, req, sel, prev) { s -> step = s } }
                result = m.job to m.file; change = ""; step = "✅ Tayyar"
            } catch (e: Exception) { step = "❌ ${com.friday.tutor.live.GeminiText.friendly(e)}" }
            refresh(); busy = false; CloudSync.request(ctx, 5)
        }
    }

    Window("📊 Office — Word · Excel · PPT", onBack) {
        if (busy || step.isNotBlank()) SectionCard {
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth(), color = Pink)
            Text(step, color = TextMain, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
        }

        result?.let { (job, file) ->
            SectionCard("${kindIcon(job.kind)} ${job.title}  (v${job.version})") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { openFile(ctx, file, OfficeAI.mime(job.kind), false) }, colors = ButtonDefaults.buttonColors(containerColor = Pink)) { Text("Kholein") }
                    OutlinedButton(onClick = { openFile(ctx, file, OfficeAI.mime(job.kind), true) }) { Text("Share / Save") }
                    TextButton(onClick = { result = null }) { Text("Band", color = TextDim) }
                }
                Md(job.check, 13)
                OutlinedTextField(change, { change = it }, label = { Text("Kya badalna hai? (e.g. 'slide 3 mein chart lagao', 'total Rs mein')") },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp), minLines = 2)
                Button(onClick = { make(job, change) }, enabled = !busy && change.isNotBlank(), colors = ButtonDefaults.buttonColors(containerColor = Violet),
                    modifier = Modifier.padding(top = 6.dp)) { Text("🔁 Tabdeeli karo + dobara check") }
            }
        }

        SectionCard("1 · Files upload karein") {
            Text("Word, Excel, PowerPoint, PDF, CSV ya photo. Friday poori file parhegi.", color = TextDim, fontSize = 12.sp)
            Button(onClick = { pick.launch(types) }, enabled = !busy, colors = ButtonDefaults.buttonColors(containerColor = Pink), modifier = Modifier.padding(vertical = 6.dp)) { Text("＋ File chunein") }
            if (docs.isEmpty()) Text("Abhi koi file nahi. (File ke baghair bhi kaam ho sakta hai: sirf likh dein kya chahiye.)", color = TextDim, fontSize = 12.sp)
            docs.take(30).forEach { d ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Checkbox(d.id in picked, { if (it) picked.add(d.id) else picked.remove(d.id) }, colors = CheckboxDefaults.colors(checkedColor = Pink))
                    Column(Modifier.weight(1f)) {
                        Text("${kindIcon(d.kind)} ${d.name}", color = TextMain, fontSize = 13.sp)
                        Text("${d.text.length / 1000}k chars · ${SimpleDateFormat("d MMM", Locale.ENGLISH).format(Date(d.added))}", color = TextDim, fontSize = 11.sp)
                    }
                    TextButton(onClick = { OfficeStore.deleteDoc(ctx, d.id); picked.remove(d.id); refresh() }) { Text("🗑", fontSize = 14.sp) }
                }
            }
        }

        SectionCard("2 · Kya banana hai?") {
            FlowRow {
                Pill("📘 Word report", kind == "word") { kind = "word" }
                Pill("📗 Excel", kind == "excel", Green) { kind = "excel" }
                Pill("📙 PowerPoint", kind == "ppt", Amber) { kind = "ppt" }
            }
            OutlinedTextField(request, { request = it }, minLines = 3, modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                label = { Text(when (kind) { "excel" -> "e.g. 'City-wise sales sheet, totals, growth %, top 5 ranking, summary sheet'"; "ppt" -> "e.g. 'Q4 review ki 10 slides, charts ke saath, management ke liye'"; else -> "e.g. 'Is data se Hyderabad tour report, mere purane andaz mein'" }) })
            Text("${picked.size} file(s) chuni hui · Friday banane ke baad khud recheck karegi.", color = TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
            Button(onClick = { make(null, request) }, enabled = !busy && request.isNotBlank(), colors = ButtonDefaults.buttonColors(containerColor = Pink),
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) { Text("✨ Banao", fontSize = 16.sp, fontWeight = FontWeight.Bold) }
        }

        SectionCard("🧠 Mera andaz (Friday seekh rahi hai)") {
            Text(if (style.isBlank()) "Abhi kuch nahi seekha. Apni koi purani report/PPT/Excel dein, Friday us se aap ka andaz seekhegi. Har 'tabdeeli' se bhi seekhti hai."
                 else "Friday ne ${style.lines().count { it.isNotBlank() }} baatein seekhi hain.", color = TextDim, fontSize = 12.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                OutlinedButton(onClick = { pickStyle.launch(types) }, enabled = !busy) { Text("Sample se seekho") }
                if (style.isNotBlank()) TextButton(onClick = { showStyle = !showStyle }) { Text(if (showStyle) "Chhupao" else "Dekhein", color = Pink) }
                if (style.isNotBlank()) TextButton(onClick = { OfficeStore.saveStyle(ctx, ""); refresh() }) { Text("Bhool jao", color = TextDim) }
            }
            if (showStyle) Md(style, 12)
        }

        if (jobs.isNotEmpty()) SectionCard("🗂 Pehle banaye hue (${jobs.size})") {
            jobs.take(40).forEach { j ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable {
                    scope.launch { val f = withContext(Dispatchers.IO) { OfficeAI.buildFile(ctx, j) }; result = j to f }
                }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("${kindIcon(j.kind)} ${j.title}", color = TextMain, fontSize = 13.sp)
                        Text("v${j.version} · ${SimpleDateFormat("d MMM, h:mm a", Locale.ENGLISH).format(Date(j.created))}", color = TextDim, fontSize = 11.sp)
                    }
                    TextButton(onClick = { OfficeStore.deleteJob(ctx, j.id); if (result?.first?.id == j.id) result = null; refresh() }) { Text("🗑", fontSize = 14.sp) }
                }
            }
        }
    }
}
