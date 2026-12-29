package com.friday.tutor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.friday.tutor.data.Profile
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** One domain on the main page: tap = open its window, ＋ = quick actions popup. */
data class Domain(val icon: String, val title: String, val sub: String, val color: Color, val open: () -> Unit, val quick: List<Pair<String, () -> Unit>>)

@Composable
fun HubScreen(profile: Profile, photoPath: String, inboxNew: Int, loggedIn: Boolean,
              onVoice: () -> Unit, onVideo: () -> Unit, onAsk: () -> Unit, onInbox: () -> Unit, onSettings: () -> Unit,
              domains: List<Domain>) {
    var popup by remember { mutableStateOf<Domain?>(null) }
    val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    val hello = when (hour) { in 5..11 -> "Subah bakhair"; in 12..16 -> "Assalam o Alaikum"; else -> "Shaam bakhair" }
    Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Bg2, Bg, Bg))).verticalScroll(rememberScrollState()).padding(14.dp)) {
        // header
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(54.dp).clip(CircleShape).border(2.dp, Pink, CircleShape)) {
                FridayFace(Modifier.fillMaxSize(), photoPath, talkLevel = { 0f })
            }
            Column(Modifier.padding(start = 12.dp).weight(1f)) {
                Text("$hello${if (profile.name.isNotBlank()) ", ${profile.name}" else ""}", color = TextMain, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text(SimpleDateFormat("EEEE, d MMMM", Locale.ENGLISH).format(Date()) + if (loggedIn) " · ☁ synced" else " · ☁ login nahi", color = TextDim, fontSize = 12.sp)
            }
            Box(Modifier.size(44.dp).clip(CircleShape).background(Card).clickable(onClick = onInbox), contentAlignment = Alignment.Center) {
                Text("📥", fontSize = 20.sp)
                if (inboxNew > 0) Box(Modifier.align(Alignment.TopEnd).size(18.dp).clip(CircleShape).background(Red), contentAlignment = Alignment.Center) {
                    Text(if (inboxNew > 9) "9+" else "$inboxNew", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.size(8.dp))
            Box(Modifier.size(44.dp).clip(CircleShape).background(Card).clickable(onClick = onSettings), contentAlignment = Alignment.Center) { Text("⚙️", fontSize = 20.sp) }
        }
        Spacer(Modifier.height(14.dp))
        // calls
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CallTile("📞", "Voice call", Pink, Modifier.weight(1f), onVoice)
            CallTile("🎥", "Video call", Violet, Modifier.weight(1f), onVideo)
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Card).border(1.dp, CardBorder, RoundedCornerShape(16.dp)).clickable(onClick = onAsk).padding(14.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text("💬", fontSize = 18.sp)
            Text("Friday se kuch bhi poochein… (live internet)", color = TextDim, fontSize = 14.sp, modifier = Modifier.padding(start = 10.dp))
        }
        Spacer(Modifier.height(16.dp))
        Text("WINDOWS", color = TextDim, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
        Spacer(Modifier.height(8.dp))
        domains.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(bottom = 10.dp)) {
                row.forEach { d -> DomainTile(d, Modifier.weight(1f), onPlus = { popup = d }) }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
    popup?.let { d ->
        AlertDialog(onDismissRequest = { popup = null }, containerColor = Card,
            title = { Text("${d.icon}  ${d.title}", color = TextMain, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    d.quick.forEach { (label, act) ->
                        Text(label, color = TextMain, fontSize = 15.sp, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Bg)
                            .border(1.dp, d.color.copy(alpha = 0.5f), RoundedCornerShape(12.dp)).clickable { popup = null; act() }.padding(12.dp))
                    }
                }
            },
            confirmButton = { TextButton(onClick = { popup = null; d.open() }) { Text("Window kholein ›", color = d.color) } },
            dismissButton = { TextButton(onClick = { popup = null }) { Text("Band", color = TextDim) } })
    }
}

@Composable
private fun CallTile(icon: String, title: String, color: Color, modifier: Modifier, onClick: () -> Unit) {
    Row(modifier.clip(RoundedCornerShape(20.dp)).background(Brush.linearGradient(listOf(color, color.copy(alpha = 0.55f)))).clickable(onClick = onClick).padding(vertical = 16.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        Text(icon, fontSize = 22.sp); Text("  $title", color = Bg, fontSize = 16.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun DomainTile(d: Domain, modifier: Modifier, onPlus: () -> Unit) {
    Box(modifier.height(118.dp).clip(RoundedCornerShape(20.dp)).background(Card).border(1.dp, d.color.copy(alpha = 0.35f), RoundedCornerShape(20.dp)).clickable(onClick = d.open)) {
        Box(Modifier.fillMaxWidth().height(4.dp).background(d.color))
        Column(Modifier.padding(12.dp).padding(top = 4.dp)) {
            Text(d.icon, fontSize = 26.sp)
            Text(d.title, color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
            Text(d.sub, color = TextDim, fontSize = 11.sp, maxLines = 2)
        }
        Box(Modifier.align(Alignment.TopEnd).padding(8.dp).size(30.dp).clip(CircleShape).background(d.color.copy(alpha = 0.2f)).clickable(onClick = onPlus), contentAlignment = Alignment.Center) {
            Text("＋", color = d.color, fontSize = 16.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        }
    }
}
