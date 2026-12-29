package com.friday.tutor.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.friday.tutor.cloud.CloudSync
import com.friday.tutor.cloud.Firebase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** ☁ Account: same email/password as Metal Guardian → Friday's data online on every device + MG link. */
@Composable
fun AccountCard() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var logged by remember { mutableStateOf(Firebase.loggedIn(ctx)) }
    var email by remember { mutableStateOf(Firebase.email(ctx)) }
    var pass by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val st by CloudSync.status.collectAsState()

    fun run(block: () -> String) {
        busy = true; msg = "…"
        scope.launch {
            msg = try { withContext(Dispatchers.IO) { block() } } catch (e: Exception) { "❌ ${e.message}" }
            logged = Firebase.loggedIn(ctx); busy = false
        }
    }

    SectionCard("☁ Account — online sync + Metal Guardian") {
        if (logged) {
            Text("Logged in: ${Firebase.email(ctx)}", color = Pink, fontSize = 14.sp)
            val last = if (st.last > 0) SimpleDateFormat("d MMM, h:mm a", Locale.ENGLISH).format(Date(st.last)) else "—"
            Text(when {
                st.running -> "Sync ho raha hai…"
                st.error.isNotBlank() -> "⚠ ${st.error}"
                else -> "Last sync: $last ${st.info.let { if (it.isBlank()) "" else "· $it" }}"
            }, color = TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { run { val s = CloudSync.runSync(ctx.applicationContext); if (s.error.isBlank()) "✅ Sync ho gaya" else "❌ ${s.error}" } },
                    enabled = !busy, colors = ButtonDefaults.buttonColors(containerColor = Pink)) { Text("⟳ Sync now") }
                OutlinedButton(onClick = { run { CloudSync.runSync(ctx.applicationContext); Firebase.signOut(ctx); "Logout ho gaya (data is phone par mehfooz hai)" } },
                    enabled = !busy) { Text("Logout") }
            }
            Text("Memory, notes, tasks, reports, English progress, fitness aur settings har device par same rehte hain aur online backup bhi hai. " +
                "Gemini key aur Friday ki photo har device par alag rehti hain. Friday aap ka Metal Guardian data sirf parh sakti hai, badal nahi sakti.",
                color = TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
        } else {
            Text("Metal Guardian wala email aur password likhein. Phir Friday ka data online save hoga, har device par same rahega, aur Friday aap ka gold trade/signals dekh sakegi.",
                color = TextDim, fontSize = 12.sp, modifier = Modifier.padding(bottom = 6.dp))
            OutlinedTextField(email, { email = it.trim() }, label = { Text("Email") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email), modifier = Modifier.fillMaxWidth())
            OutlinedTextField(pass, { pass = it }, label = { Text("Password") }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    run {
                        Firebase.signIn(ctx, email, pass); pass = ""
                        CloudSync.resetBase(ctx)
                        val s = CloudSync.runSync(ctx.applicationContext)
                        if (s.error.isBlank()) "✅ Login + sync ho gaya" else "Login ho gaya, lekin sync: ${s.error}"
                    }
                }, enabled = !busy && email.contains("@") && pass.length >= 6, colors = ButtonDefaults.buttonColors(containerColor = Pink)) { Text("Login") }
                OutlinedButton(onClick = {
                    run {
                        Firebase.signIn(ctx, email, pass, create = true); pass = ""
                        CloudSync.resetBase(ctx); CloudSync.runSync(ctx.applicationContext); "✅ Account ban gaya"
                    }
                }, enabled = !busy && email.contains("@") && pass.length >= 6) { Text("New account") }
            }
            TextButton(onClick = { run { Firebase.resetPassword(email); "📧 Password reset email bhej di — inbox/spam dekhein" } },
                enabled = !busy && email.contains("@")) { Text("Forgot password") }
        }
        if (msg.isNotBlank()) Text(msg, color = TextMain, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
    }
}

/** 🔧 Key test: shows exactly what Google answers for this key (models list + both request methods). */
@Composable
fun KeyTestCard(key: String) {
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    var out by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    Column(Modifier.padding(top = 6.dp)) {
        OutlinedButton(onClick = {
            busy = true; out = "Test ho raha hai… (20-40 second)"
            scope.launch {
                out = withContext(Dispatchers.IO) {
                    try { com.friday.tutor.live.GeminiText.diagnose(key, com.friday.tutor.live.SessionProcessor.textModels(com.friday.tutor.data.Prefs(ctx))) } catch (e: Exception) { "❌ ${e.message}" }
                }
                busy = false
            }
        }, enabled = !busy && key.length > 10) { Text("🔧 Key test karo") }
        if (out.isNotBlank()) Text(out, color = TextMain, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp))
    }
}
