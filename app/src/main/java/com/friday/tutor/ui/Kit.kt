package com.friday.tutor.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** A domain "window": top bar + scrolling content (Phoenix / Metal Guardian style). */
@Composable
fun Window(title: String, onBack: () -> Unit, actions: @Composable () -> Unit = {}, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().background(Bg)) {
        TopBar(title, onBack, actions)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            content()
            Spacer(Modifier.height(40.dp))
        }
    }
}

@Composable
fun Pill(label: String, on: Boolean = false, color: Color = Pink, onClick: () -> Unit) {
    Text(label, color = if (on) Bg else TextMain, fontSize = 13.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal,
        modifier = Modifier.padding(3.dp).clip(RoundedCornerShape(50)).background(if (on) color else Card)
            .border(1.dp, if (on) color else CardBorder, RoundedCornerShape(50)).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 7.dp))
}

/** Big tappable card used inside windows. */
@Composable
fun ActionCard(icon: String, title: String, sub: String, color: Color = Violet, modifier: Modifier = Modifier.fillMaxWidth(), onClick: () -> Unit) {
    Row(modifier.clip(RoundedCornerShape(18.dp)).background(Card).border(1.dp, CardBorder, RoundedCornerShape(18.dp)).clickable(onClick = onClick).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(Brush.linearGradient(listOf(color.copy(alpha = 0.9f), color.copy(alpha = 0.45f)))), contentAlignment = Alignment.Center) {
            Text(icon, fontSize = 22.sp)
        }
        Column(Modifier.padding(start = 12.dp).weight(1f)) {
            Text(title, color = TextMain, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            if (sub.isNotBlank()) Text(sub, color = TextDim, fontSize = 12.sp)
        }
        Text("›", color = TextDim, fontSize = 22.sp)
    }
}

/** Small Markdown renderer: headings, bullets, bold, tables (as rows), links shown as text. */
@Composable
fun Md(text: String, size: Int = 14) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        for (raw in text.lines()) {
            val t = raw.trim()
            when {
                t.isEmpty() -> Spacer(Modifier.height(4.dp))
                t.startsWith("# ") -> Text(t.removePrefix("# ").replace("**", ""), color = TextMain, fontSize = (size + 6).sp, fontWeight = FontWeight.Bold)
                t.startsWith("## ") -> Text(t.removePrefix("## ").replace("**", ""), color = Pink, fontSize = (size + 3).sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
                t.startsWith("### ") -> Text(t.removePrefix("### ").replace("**", ""), color = Violet, fontSize = (size + 1).sp, fontWeight = FontWeight.Bold)
                t.startsWith("|") -> if (!t.matches(Regex("\\|?[\\s:|-]+\\|?"))) Text(t.trim('|').split('|').joinToString("  │  ") { it.trim() }.replace("**", ""), color = TextMain, fontSize = (size - 1).sp)
                t.startsWith("- ") || t.startsWith("* ") || t.startsWith("• ") -> Row { Text("•  ", color = Pink, fontSize = size.sp); Text(rich(t.drop(2)), color = TextMain, fontSize = size.sp) }
                else -> Text(rich(t), color = TextMain, fontSize = size.sp)
            }
        }
    }
}

private fun rich(s: String) = buildAnnotatedString {
    val parts = s.split("**")
    parts.forEachIndexed { i, p -> if (i % 2 == 1) withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(p) } else append(p.replace("_", "")) }
}

@Composable
fun SourcesList(sources: List<Pair<String, String>>) {
    if (sources.isEmpty()) return
    val ctx = LocalContext.current
    SectionCard("🔗 Sources (${sources.size})") {
        sources.take(25).forEachIndexed { i, (t, u) ->
            Text("${i + 1}. $t", color = Violet, fontSize = 12.sp, modifier = Modifier.fillMaxWidth().clickable {
                try { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) { }
            }.padding(vertical = 3.dp))
        }
    }
}
