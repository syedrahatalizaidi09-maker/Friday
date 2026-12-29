package com.friday.tutor.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.friday.tutor.data.Prefs
import com.friday.tutor.data.ProfileStore

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(firstRun: Boolean, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx) }
    var name by remember { mutableStateOf(ProfileStore.load(ctx).name) }
    var key by remember { mutableStateOf(prefs.apiKey) }
    var showKey by remember { mutableStateOf(false) }
    var voice by remember { mutableStateOf(prefs.voice) }
    var speed by remember { mutableStateOf(prefs.speed) }
    var live by remember { mutableStateOf(prefs.liveModel) }
    var text by remember { mutableStateOf(prefs.textModel) }
    var search by remember { mutableStateOf(prefs.searchEnabled) }
    var echo by remember { mutableStateOf(prefs.echoGuard) }
    var language by remember { mutableStateOf(prefs.language) }
    var coaching by remember { mutableStateOf(prefs.coaching) }
    var caller by remember { mutableStateOf(prefs.callerAnnounce) }
    var avatar by remember { mutableStateOf(prefs.avatarPath) }
    val pickAvatar = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) try {
            val f = java.io.File(ctx.filesDir, "avatar.jpg")
            ctx.contentResolver.openInputStream(uri)?.use { inp -> f.outputStream().use { inp.copyTo(it) } }
            avatar = f.absolutePath + "?" + System.currentTimeMillis()
        } catch (_: Exception) {}
    }
    val phonePerms = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()
    ) { res -> caller = res.values.any { it } }

    fun save() {
        prefs.apiKey = key
        prefs.voice = voice
        prefs.speed = speed
        prefs.liveModel = live.ifBlank { Prefs.DEFAULT_LIVE_MODEL }
        prefs.textModel = text.ifBlank { Prefs.DEFAULT_TEXT_MODEL }
        prefs.searchEnabled = search
        prefs.echoGuard = echo
        prefs.language = language
        prefs.coaching = coaching
        prefs.callerAnnounce = caller
        prefs.avatarPath = avatar.substringBefore("?")
        val p = ProfileStore.load(ctx)
        if (name.trim() != p.name) ProfileStore.save(ctx, p.copy(name = name.trim()))
        onDone()
    }

    Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
        TopBar(if (firstRun) "Welcome to Friday 👋" else "Settings", { if (!firstRun || key.isNotBlank()) save() })
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            if (firstRun) {
                Text("Friday is your personal English speaking partner. Add your name and your Gemini API key to start.",
                    color = TextDim, fontSize = 14.sp, modifier = Modifier.padding(bottom = 8.dp))
            }
            SectionCard("You") {
                OutlinedTextField(name, { name = it }, label = { Text("Your first name") },
                    singleLine = true, modifier = Modifier.fillMaxWidth())
            }
            SectionCard("Gemini API key") {
                OutlinedTextField(
                    key, { key = it.trim() }, label = { Text("API key") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = { TextButton(onClick = { showKey = !showKey }) { Text(if (showKey) "Hide" else "Show") } }
                )
                Text("Your key stays only on this device (it is not uploaded).", color = TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
                KeyTestCard(key)
                TextButton(onClick = {
                    try {
                        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/apikey")))
                    } catch (_: Exception) {}
                }) { Text("Get a free key at aistudio.google.com/apikey") }
            }
            AccountCard()
            DataCard()
            SectionCard("Language") {
                Row {
                    Option("Urdu + English", language == "mixed") { language = "mixed" }
                    Option("Urdu", language == "urdu") { language = "urdu" }
                    Option("English", language == "english") { language = "english" }
                }
                Text("English coaching", color = TextDim, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp, bottom = 4.dp))
                Row {
                    Option("Off", coaching == "off") { coaching = "off" }
                    Option("Light", coaching == "light") { coaching = "light" }
                    Option("Active", coaching == "active") { coaching = "active" }
                }
                Text("Light = only important mistakes during the talk, the rest in the report. Active = corrects and makes you repeat.",
                    color = TextDim, fontSize = 12.sp)
            }
            SectionCard("Friday's picture") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    FridayFace(Modifier.size(90.dp), avatar, talkLevel = { 0f })
                    Column(Modifier.padding(start = 12.dp)) {
                        TextButton(onClick = { pickAvatar.launch("image/*") }) { Text("Choose a photo") }
                        if (avatar.isNotBlank()) TextButton(onClick = { avatar = "" }) { Text("Use animated avatar") }
                    }
                }
                Text("Pick any picture you like for Friday (e.g. an AI-generated portrait). It glows and pulses with her voice during calls.",
                    color = TextDim, fontSize = 12.sp)
            }
            SectionCard("Friday's voice") {
                FlowRow {
                    Prefs.VOICES.forEach { (v, d) -> Option("$v · $d", voice == v) { voice = v } }
                }
                Text("Speaking speed", color = TextDim, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp, bottom = 4.dp))
                Row {
                    Option("Slow", speed == "slow") { speed = "slow" }
                    Option("Normal", speed == "normal") { speed = "normal" }
                    Option("Fast", speed == "fast") { speed = "fast" }
                }
            }
            SectionCard("Calls") {
                Toggle("Live Google Search (up-to-date news & facts)", search) { search = it }
                Toggle("Echo protection (turn off when using earphones for faster interruptions)", echo) { echo = it }
                Toggle("Tell me who is calling (incoming phone calls during a Friday call)", caller) { on ->
                    if (on) phonePerms.launch(arrayOf(android.Manifest.permission.READ_PHONE_STATE,
                        android.Manifest.permission.READ_CALL_LOG, android.Manifest.permission.READ_CONTACTS))
                    else caller = false
                }
            }
            SectionCard("AI models (advanced)") {
                Text("Voice / video call model", color = TextDim, fontSize = 13.sp)
                FlowRow { Prefs.LIVE_MODELS.forEach { m -> Option(m, live == m) { live = m } } }
                OutlinedTextField(live, { live = it.trim() }, singleLine = true, label = { Text("Live model") },
                    modifier = Modifier.fillMaxWidth())
                Text("Chat & feedback model", color = TextDim, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp))
                FlowRow { Prefs.TEXT_MODELS.forEach { m -> Option(m, text == m) { text = m } } }
                OutlinedTextField(text, { text = it.trim() }, singleLine = true, label = { Text("Text model") },
                    modifier = Modifier.fillMaxWidth())
                Text("If a call fails with \"model not available\", pick another model here.",
                    color = TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
            }
            Button(
                onClick = { save() }, enabled = key.isNotBlank(),
                modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Pink)
            ) { Text(if (firstRun) "Start" else "Save", color = Bg) }
        }
    }
}

@Composable
private fun Option(label: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        label, color = if (selected) Bg else TextMain, fontSize = 12.sp,
        modifier = Modifier
            .padding(end = 6.dp, bottom = 6.dp)
            .clip(RoundedCornerShape(50))
            .background(if (selected) Pink else Card)
            .border(1.dp, if (selected) Pink else CardBorder, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp)
    )
}

@Composable
private fun Toggle(label: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = TextMain, fontSize = 14.sp, modifier = Modifier.weight(1f).padding(end = 8.dp))
        Switch(checked = value, onCheckedChange = onChange)
    }
}
