package com.friday.tutor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.friday.tutor.cloud.CloudSync
import com.friday.tutor.cloud.Firebase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** First screen: one login (same as Metal Guardian / Phoenix) so all Friday data lives in the cloud profile. */
@Composable
fun LoginScreen(photoPath: String, onDone: () -> Unit, onSkip: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var email by remember { mutableStateOf(Firebase.email(ctx)) }
    var pass by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    fun go(create: Boolean) {
        busy = true; msg = if (create) "Account bana rahi hun…" else "Login ho raha hai…"
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    Firebase.signIn(ctx, email, pass, create)
                    CloudSync.resetBase(ctx)
                    CloudSync.runSync(ctx.applicationContext)
                }
                pass = ""; onDone()
            } catch (e: Exception) { msg = "❌ ${e.message}" }
            busy = false
        }
    }
    Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Bg2, Bg))).verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.height(30.dp))
        Box(Modifier.size(120.dp).clip(CircleShape).border(3.dp, Pink, CircleShape)) { FridayFace(Modifier.fillMaxSize(), photoPath, talkLevel = { 0f }) }
        Spacer(Modifier.height(16.dp))
        Text("Friday", color = TextMain, fontSize = 32.sp, fontWeight = FontWeight.Bold)
        Text("Aap ki personal AI assistant", color = TextDim, fontSize = 14.sp)
        Spacer(Modifier.height(24.dp))
        Text("Login karein — aap ka saara data (memory, notes, files, tasks, inbox, reports) aap ki profile mein cloud par save rahega aur har device par same hoga.",
            color = TextDim, fontSize = 13.sp, textAlign = TextAlign.Center)
        Spacer(Modifier.height(16.dp))
        OutlinedTextField(email, { email = it.trim() }, label = { Text("Email") }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email), modifier = Modifier.fillMaxWidth())
        OutlinedTextField(pass, { pass = it }, label = { Text("Password") }, singleLine = true, visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
        Spacer(Modifier.height(14.dp))
        Button(onClick = { go(false) }, enabled = !busy && email.contains("@") && pass.length >= 6, modifier = Modifier.fillMaxWidth().height(50.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Pink)) { Text("Login", fontSize = 16.sp, fontWeight = FontWeight.Bold) }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { go(true) }, enabled = !busy && email.contains("@") && pass.length >= 6, modifier = Modifier.weight(1f)) { Text("Naya account") }
            OutlinedButton(onClick = {
                busy = true; scope.launch { msg = try { withContext(Dispatchers.IO) { Firebase.resetPassword(email) }; "📧 Reset email bhej di (inbox/spam dekhein)" } catch (e: Exception) { "❌ ${e.message}" }; busy = false }
            }, enabled = !busy && email.contains("@"), modifier = Modifier.weight(1f)) { Text("Password bhool gaye") }
        }
        Text("Metal Guardian wala email/password bhi chalega.", color = TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 10.dp))
        if (msg.isNotBlank()) Text(msg, color = TextMain, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp))
        Spacer(Modifier.height(20.dp))
        TextButton(onClick = onSkip) { Text("Abhi nahi (sirf is phone par)", color = TextDim) }
    }
}
