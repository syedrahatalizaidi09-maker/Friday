package com.friday.tutor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.friday.tutor.data.Profile
import java.util.Calendar

data class HomeActions(
    val onVoice: () -> Unit,
    val onVideo: () -> Unit,
    val onChat: () -> Unit,
    val onNotes: () -> Unit,
    val onMemory: () -> Unit,
    val onReports: () -> Unit,
    val onPractice: () -> Unit,
    val onFitness: () -> Unit,
    val onGold: () -> Unit,
    val onProgress: () -> Unit,
    val onSettings: () -> Unit,
    val onLanguage: (String) -> Unit,
)

@Composable
fun HomeScreen(profile: Profile, photoPath: String, language: String, openTasks: Int, notes: Int, act: HomeActions) {
    val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    val hello = when (hour) { in 5..11 -> "Good morning"; in 12..16 -> "Good afternoon"; else -> "Good evening" }
    val name = profile.name.ifBlank { "there" }

    Column(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Bg2, Bg)))
            .systemBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Friday", color = Pink, fontSize = 28.sp, fontWeight = FontWeight.Black, modifier = Modifier.weight(1f))
            IconButton(onClick = act.onSettings) { Icon(Icons.Filled.Settings, contentDescription = "Settings", tint = TextDim) }
        }
        FridayFace(Modifier.size(210.dp), photoPath, talkLevel = { 0f })
        Text("$hello, $name! 👋", color = TextMain, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text(
            if (profile.sessions.isEmpty()) "I'm Friday — your assistant, friend and English coach. Call me!"
            else "Your assistant, friend and English coach. What shall we do today?",
            color = TextDim, fontSize = 14.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp, bottom = 10.dp)
        )

        // language switch
        Row(Modifier.padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("mixed" to "Urdu + English", "urdu" to "اردو Urdu", "english" to "English").forEach { (k, label) ->
                val sel = language == k
                Text(label, color = if (sel) Bg else TextMain, fontSize = 12.sp,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(if (sel) Pink else Card)
                        .border(1.dp, if (sel) Pink else CardBorder, RoundedCornerShape(50))
                        .clickable { act.onLanguage(k) }.padding(horizontal = 12.dp, vertical = 7.dp))
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            BigButton("📞", "Voice call", "Talk like a phone call", Pink, Modifier.weight(1f), act.onVoice)
            BigButton("📹", "Video call", "Face to face", Violet, Modifier.weight(1f), act.onVideo)
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SmallButton("💬", "Ask Friday\n(chat · photo · research)", Modifier.weight(1f), act.onChat)
            SmallButton("📝", "Notes & tasks" + if (notes + openTasks > 0) "\n$notes notes · $openTasks tasks" else "", Modifier.weight(1f), act.onNotes)
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SmallButton("🧠", "Memory", Modifier.weight(1f), act.onMemory)
            SmallButton("📊", "Reports", Modifier.weight(1f), act.onReports)
            SmallButton("📈", "English\nprogress", Modifier.weight(1f), act.onProgress)
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SmallButton("🎯", "Speaking practice\n(offline)", Modifier.weight(1f), act.onPractice)
            SmallButton("💪", "Diet & fitness", Modifier.weight(1f), act.onFitness)
            SmallButton("🥇", "Gold · Metal\nGuardian", Modifier.weight(1f), act.onGold)
        }

        if (profile.sessions.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            val last = profile.sessions.first()
            SectionCard {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    MiniStat("${streak(profile)}🔥", "streak")
                    MiniStat("${profile.sessions.size}", "sessions")
                    MiniStat(last.scores?.let { "${it.average}/10" } ?: "—", "English")
                    MiniStat("${profile.vocab.size}", "words")
                }
            }
        }
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun BigButton(icon: String, title: String, sub: String, color: Color, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier
            .clip(RoundedCornerShape(22.dp))
            .background(Brush.verticalGradient(listOf(color, color.copy(alpha = 0.7f))))
            .clickable(onClick = onClick)
            .padding(vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(icon, fontSize = 34.sp)
        Text(title, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        Text(sub, color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp)
    }
}

@Composable
private fun SmallButton(icon: String, title: String, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier
            .clip(RoundedCornerShape(18.dp))
            .background(Card)
            .border(1.dp, CardBorder, RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(icon, fontSize = 24.sp)
        Text(title, color = TextMain, fontSize = 13.sp, textAlign = TextAlign.Center)
    }
}

@Composable
private fun MiniStat(value: String, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, color = TextMain, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        Text(label, color = TextDim, fontSize = 11.sp)
    }
}
