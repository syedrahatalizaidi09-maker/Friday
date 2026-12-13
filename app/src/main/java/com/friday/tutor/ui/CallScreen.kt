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
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.friday.tutor.data.Prefs
import com.friday.tutor.live.AudioRoute
import com.friday.tutor.live.CallSession
import com.friday.tutor.live.CallStatus
import kotlinx.coroutines.delay

@Composable
fun CallScreen(session: CallSession, prefs: Prefs, onHangUp: () -> Unit) {
    val ui by session.ui.collectAsState()
    var cameraOn by remember { mutableStateOf(session.video) }
    var front by remember { mutableStateOf(true) }
    var captions by remember { mutableStateOf(prefs.showCaptions) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }

    val view = LocalView.current
    DisposableEffect(Unit) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
    LaunchedEffect(Unit) {
        while (true) { now = System.currentTimeMillis(); delay(1000) }
    }
    // Friday said goodbye (end_call tool): hang up once she has finished speaking
    LaunchedEffect(ui.endRequested) {
        if (ui.endRequested) {
            delay(800)
            var quiet = 0
            while (quiet < 6) { delay(200); if (session.fridaySpeaking) quiet = 0 else quiet++ }
            onHangUp()
        }
    }
    var showRoutes by remember { mutableStateOf(false) }

    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF3B2280), Bg2, Bg)))
    ) {
        // Friday
        FridayFace(
            Modifier.fillMaxSize().padding(top = 60.dp, bottom = 170.dp),
            prefs.avatarPath,
            talkLevel = { session.fridayLevel },
            listenLevel = { session.userLevel },
        )

        Column(Modifier.fillMaxSize().systemBarsPadding()) {
            // header
            Column(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Friday", color = TextMain, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                val secs = ((now - ui.startedAt) / 1000).coerceAtLeast(0)
                val status = when (ui.status) {
                    CallStatus.CONNECTING -> "Calling…"
                    CallStatus.RECONNECTING -> "Reconnecting…"
                    CallStatus.LIVE -> String.format("%02d:%02d", secs / 60, secs % 60)
                    CallStatus.ENDED -> "Call ended"
                    CallStatus.ERROR -> "Call failed"
                }
                Text(status, color = if (ui.status == CallStatus.LIVE) Green else TextDim, fontSize = 15.sp)
                Text((if (ui.muted) "🔇 Mic off" else "🎙️ Mic on") + "  ·  ${ui.route.icon} ${ui.route.label}",
                    color = TextDim, fontSize = 12.sp)
                if (ui.note.isNotBlank()) Text(ui.note, color = Amber, fontSize = 11.sp, textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 24.dp))
                if (ui.phoneBanner.isNotBlank()) Text(ui.phoneBanner, color = Bg, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 8.dp).clip(RoundedCornerShape(50)).background(Amber)
                        .padding(horizontal = 14.dp, vertical = 6.dp))
                if (ui.lastAction.isNotBlank()) Text(ui.lastAction, color = Green, fontSize = 12.sp,
                    modifier = Modifier.padding(top = 6.dp))
            }

            Spacer(Modifier.weight(1f))

            // captions
            if (captions && ui.lines.isNotEmpty()) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0x99000000))
                        .padding(12.dp)
                ) {
                    ui.lines.takeLast(2).forEach { line ->
                        Text(
                            (if (line.fromUser) "You: " else "Friday: ") + line.text.takeLast(220),
                            color = if (line.fromUser) TextMain else Pink,
                            fontSize = 14.sp, modifier = Modifier.padding(vertical = 2.dp)
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
            }

            // controls
            Row(
                Modifier.fillMaxWidth().padding(bottom = 24.dp, top = 8.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                RoundButton(if (ui.muted) "🔇" else "🎙️", if (ui.muted) "Unmute" else "Mute", ui.muted) {
                    session.setMuted(!ui.muted)
                }
                if (session.video) {
                    RoundButton(if (cameraOn) "📷" else "🚫", if (cameraOn) "Camera" else "Camera off", !cameraOn) { cameraOn = !cameraOn }
                }
                RoundButton(ui.route.icon, ui.route.label, ui.route != AudioRoute.SPEAKER) { showRoutes = true }
                RoundButton("💬", "Captions", !captions) {
                    captions = !captions
                    prefs.showCaptions = captions
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        Modifier.size(70.dp).clip(CircleShape).background(Red).clickable(onClick = onHangUp),
                        contentAlignment = Alignment.Center
                    ) { Text("📞", fontSize = 28.sp) }
                    Text("End", color = TextDim, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
                }
            }
        }

        // learner's camera (picture-in-picture)
        if (session.video && cameraOn) {
            Box(
                Modifier
                    .systemBarsPadding()
                    .padding(top = 16.dp, end = 16.dp)
                    .align(Alignment.TopEnd)
                    .size(width = 110.dp, height = 150.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .border(2.dp, Color.White.copy(alpha = 0.6f), RoundedCornerShape(16.dp))
                    .clickable { front = !front }
            ) {
                CameraFeed(Modifier.fillMaxSize(), front) { jpeg -> session.sendFrame(jpeg) }
            }
        }

        if (showRoutes) {
            Box(Modifier.fillMaxSize().background(Color(0x99000000)).clickable { showRoutes = false },
                contentAlignment = Alignment.BottomCenter) {
                Column(
                    Modifier.fillMaxWidth().padding(16.dp).clip(RoundedCornerShape(20.dp)).background(Card).padding(12.dp)
                ) {
                    Text("Audio output", color = TextDim, fontSize = 13.sp, modifier = Modifier.padding(8.dp))
                    ui.routes.ifEmpty { listOf(AudioRoute.SPEAKER, AudioRoute.EARPIECE) }.forEach { r ->
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                                .background(if (r == ui.route) CardBorder else Color.Transparent)
                                .clickable { session.selectRoute(r); showRoutes = false }
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(r.icon, fontSize = 22.sp)
                            Text("  " + r.label, color = TextMain, fontSize = 16.sp, modifier = Modifier.weight(1f))
                            if (r == ui.route) Text("✓", color = Green, fontSize = 18.sp)
                        }
                    }
                }
            }
        }

        if (ui.status == CallStatus.ERROR) {
            Box(Modifier.fillMaxSize().background(Color(0xCC000000)), contentAlignment = Alignment.Center) {
                Column(
                    Modifier.padding(28.dp).clip(RoundedCornerShape(20.dp)).background(Card).padding(22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("😕", fontSize = 40.sp)
                    Text(ui.error, color = TextMain, fontSize = 15.sp, textAlign = TextAlign.Center,
                        modifier = Modifier.padding(vertical = 12.dp))
                    Button(onClick = onHangUp, colors = ButtonDefaults.buttonColors(containerColor = Pink)) {
                        Text("Close", color = Bg)
                    }
                }
            }
        }
    }
}

@Composable
private fun RoundButton(icon: String, label: String, active: Boolean, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(if (active) Color.White else Color(0x33FFFFFF))
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center
        ) { Text(icon, fontSize = 22.sp) }
        Text(label, color = TextDim, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
    }
}
