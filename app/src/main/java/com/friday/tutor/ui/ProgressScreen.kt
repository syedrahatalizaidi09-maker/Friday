package com.friday.tutor.ui

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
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
import com.friday.tutor.data.Profile
import com.friday.tutor.data.ProfileStore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProgressScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    var p by remember { mutableStateOf(ProfileStore.load(ctx)) }
    var confirmReset by remember { mutableStateOf(false) }
    val fmt = remember { SimpleDateFormat("d MMM, HH:mm", Locale.ENGLISH) }

    Column(Modifier.fillMaxSize().systemBarsPadding()) {
        TopBar("My progress", onBack) {
            TextButton(onClick = { confirmReset = true }) { Text("Reset", color = TextDim) }
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            if (p.sessions.isEmpty()) {
                SectionCard { Text("No conversations yet. Call Friday to start! 📞", color = TextMain) }
                return@Column
            }
            val scored = p.sessions.filter { it.scores != null }
            SectionCard("Overview") {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    Stat("${p.sessions.size}", "sessions")
                    Stat("${p.sessions.sumOf { it.minutes }}", "minutes")
                    Stat("${streak(p)}🔥", "day streak")
                    Stat(p.level.ifBlank { "—" }, "level")
                }
            }
            if (scored.isNotEmpty()) {
                SectionCard("Score trend (last ${minOf(12, scored.size)})") {
                    Row(Modifier.fillMaxWidth().height(110.dp), verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        scored.take(12).reversed().forEach { s ->
                            val avg = s.scores!!.average
                            Box(Modifier.weight(1f).fillMaxHeight(maxOf(0.05f, avg / 10f))
                                .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp))
                                .background(if (avg >= 7) Green else if (avg >= 5) Amber else Pink))
                        }
                    }
                    val last = scored.first().scores!!
                    Text("Latest", color = TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 10.dp))
                    ScoreBar("Grammar", last.grammar, Pink)
                    ScoreBar("Vocabulary", last.vocabulary, Violet)
                    ScoreBar("Fluency", last.fluency, Green)
                    ScoreBar("Pronunciation", last.pronunciation, Amber)
                }
            }
            if (p.weakAreas.isNotEmpty()) SectionCard("Working on") {
                FlowRow { p.weakAreas.forEach { Chip(it, Amber) } }
                if (p.nextFocus.isNotBlank()) Text("🎯 ${p.nextFocus}", color = TextMain, fontSize = 13.sp)
            }
            if (p.interests.isNotEmpty()) SectionCard("Your interests") {
                FlowRow { p.interests.forEach { Chip(it, Violet) } }
            }
            if (p.mistakes.isNotEmpty()) SectionCard("Common corrections") {
                p.mistakes.take(15).forEach { m ->
                    Column(Modifier.padding(vertical = 4.dp)) {
                        Text("❌ ${m.said}", color = Red, fontSize = 13.sp)
                        Text("✅ ${m.correct}", color = Green, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            if (p.vocab.isNotEmpty()) SectionCard("Words learned (${p.vocab.size})") {
                p.vocab.take(30).forEach { v ->
                    Text("• ${v.word} — ${v.meaning}", color = TextMain, fontSize = 13.sp, modifier = Modifier.padding(vertical = 2.dp))
                }
            }
            ExportBar("English progress report") { progressMarkdown(p) }
            SectionCard("History") {
                p.sessions.take(20).forEach { s ->
                    Column(Modifier.padding(vertical = 5.dp)) {
                        Text("${fmt.format(Date(s.date))}  •  ${s.mode}  •  ${s.minutes} min" +
                            (s.scores?.let { "  •  ${it.average}/10" } ?: ""), color = TextDim, fontSize = 12.sp)
                        if (s.summary.isNotBlank()) Text(s.summary, color = TextMain, fontSize = 13.sp)
                    }
                }
            }
        }
    }

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text("Reset progress?") },
            text = { Text("Friday will forget your interests, mistakes and history.") },
            confirmButton = {
                TextButton(onClick = {
                    ProfileStore.reset(ctx); p = Profile(); confirmReset = false
                }) { Text("Reset", color = Red) }
            },
            dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun Stat(value: String, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(76.dp)) {
        Text(value, color = TextMain, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        Text(label, color = TextDim, fontSize = 11.sp)
    }
}

/** Number of consecutive days (ending today or yesterday) with at least one session. */
fun streak(p: Profile): Int {
    val day = 86_400_000L
    val tz = java.util.TimeZone.getDefault()
    fun dayOf(t: Long) = (t + tz.getOffset(t)) / day
    val days = p.sessions.map { dayOf(it.date) }.toSortedSet().reversed()
    if (days.isEmpty()) return 0
    val today = dayOf(System.currentTimeMillis())
    var expected = if (days.first() == today) today else if (days.first() == today - 1) today - 1 else return 0
    var n = 0
    for (d in days) {
        if (d == expected) { n++; expected-- } else if (d < expected) break
    }
    return n
}

fun progressMarkdown(p: Profile): String = buildString {
    val fmt = SimpleDateFormat("d MMM yyyy", Locale.ENGLISH)
    append("# English progress report\n")
    append("- Sessions: ${p.sessions.size}\n- Total minutes: ${p.sessions.sumOf { it.minutes }}\n- Level: ${p.level.ifBlank { "—" }}\n\n")
    val scored = p.sessions.filter { it.scores != null }
    if (scored.isNotEmpty()) {
        append("## Scores over time\n")
        scored.take(15).forEach { s ->
            val c = s.scores!!
            append("- ${fmt.format(Date(s.date))}: grammar ${c.grammar}, vocabulary ${c.vocabulary}, fluency ${c.fluency}, pronunciation ${c.pronunciation} (avg ${c.average})\n")
        }
        if (scored.size >= 2) {
            val now = scored.first().scores!!.average; val before = scored.last().scores!!.average
            append("\nChange since first scored session: ${if (now >= before) "+" else ""}${now - before} points\n")
        }
        append("\n")
    }
    if (p.weakAreas.isNotEmpty()) append("## Working on\n" + p.weakAreas.joinToString("\n") { "- $it" } + "\n\n")
    if (p.mistakes.isNotEmpty()) {
        append("## Repeated / recent mistakes\n")
        p.mistakes.take(25).forEach { append("- \"${it.said}\" → \"${it.correct}\"" + (if (it.tip.isNotBlank()) " (${it.tip})" else "") + "\n") }
        append("\n")
    }
    if (p.vocab.isNotEmpty()) append("## Words learned\n" + p.vocab.take(60).joinToString("\n") { "- ${it.word}: ${it.meaning}" } + "\n")
}
