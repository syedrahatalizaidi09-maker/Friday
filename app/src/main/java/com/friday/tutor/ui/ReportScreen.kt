package com.friday.tutor.ui

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.friday.tutor.data.Report

data class ReportState(val loading: Boolean, val report: Report? = null, val error: String = "", val minutes: Int = 0)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReportScreen(state: ReportState, onPractice: () -> Unit, onDone: () -> Unit) {
    Column(Modifier.fillMaxSize().systemBarsPadding()) {
        TopBar("Your feedback", onDone)
        if (state.loading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    FridayAvatar(Modifier.size(160.dp), talkLevel = { 0f })
                    CircularProgressIndicator(color = Pink, modifier = Modifier.padding(16.dp))
                    Text("Friday is reviewing your English…", color = TextDim)
                }
            }
            return@Column
        }
        val r = state.report
        if (r == null) {
            Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center) {
                Text(state.error.ifBlank { "The conversation was too short for feedback. Talk a little longer next time! 😊" },
                    color = TextMain, textAlign = TextAlign.Center)
                Spacer(Modifier.height(16.dp))
                Button(onClick = onDone, colors = ButtonDefaults.buttonColors(containerColor = Pink)) { Text("OK", color = Bg) }
            }
            return@Column
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            SectionCard("Summary") {
                Text(r.summary, color = TextMain, fontSize = 14.sp)
                if (state.minutes > 0) Text("⏱ ${state.minutes} min", color = TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
            }
            r.scores?.let { s ->
                SectionCard("Scores") {
                    ScoreBar("Grammar", s.grammar, Pink)
                    ScoreBar("Vocabulary", s.vocabulary, Violet)
                    ScoreBar("Fluency", s.fluency, Green)
                    ScoreBar("Pronunciation", s.pronunciation, Amber)
                }
            }
            if (r.mistakes.isNotEmpty()) SectionCard("Corrections (${r.mistakes.size})") {
                r.mistakes.forEach { m ->
                    Column(Modifier.padding(vertical = 6.dp)) {
                        Text("❌ ${m.said}", color = Red, fontSize = 14.sp)
                        Text("✅ ${m.correct}", color = Green, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        if (m.tip.isNotBlank()) Text("💡 ${m.tip}", color = TextDim, fontSize = 12.sp)
                    }
                }
            }
            if (r.pronunciation.isNotEmpty()) SectionCard("Pronunciation") {
                r.pronunciation.forEach { Text("🗣 ${it.word} — ${it.tip}", color = TextMain, fontSize = 13.sp, modifier = Modifier.padding(vertical = 3.dp)) }
            }
            if (r.vocab.isNotEmpty()) SectionCard("New words") {
                r.vocab.forEach { v ->
                    Column(Modifier.padding(vertical = 4.dp)) {
                        Text(v.word, color = Pink, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Text(v.meaning, color = TextMain, fontSize = 13.sp)
                        if (v.example.isNotBlank()) Text("“${v.example}”", color = TextDim, fontSize = 12.sp)
                    }
                }
            }
            if (r.weakAreas.isNotEmpty() || r.nextFocus.isNotBlank()) SectionCard("Next time") {
                FlowRow { r.weakAreas.forEach { Chip(it, Amber) } }
                if (r.nextFocus.isNotBlank()) Text("🎯 ${r.nextFocus}", color = TextMain, fontSize = 13.sp)
            }
            Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (r.practice.isNotEmpty()) {
                    Button(onClick = onPractice, modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = Pink)) { Text("Practise now", color = Bg) }
                }
                OutlinedButton(onClick = onDone, modifier = Modifier.weight(1f)) { Text("Done") }
            }
        }
    }
}
