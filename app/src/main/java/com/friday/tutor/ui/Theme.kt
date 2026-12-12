package com.friday.tutor.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val Bg = Color(0xFF140E2E)
val Bg2 = Color(0xFF2B1B5A)
val Card = Color(0xFF221A48)
val CardBorder = Color(0xFF3A2E72)
val Pink = Color(0xFFFF7EB3)
val Violet = Color(0xFF9B7BFF)
val Green = Color(0xFF33D69F)
val Red = Color(0xFFFF4D6D)
val Amber = Color(0xFFFFC048)
val TextMain = Color(0xFFF4F1FF)
val TextDim = Color(0xFFADA4D6)

@Composable
fun FridayTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Pink, onPrimary = Bg, secondary = Violet,
            background = Bg, surface = Card, onSurface = TextMain, onBackground = TextMain,
            surfaceVariant = Card, onSurfaceVariant = TextDim, outline = CardBorder,
        ),
        content = content
    )
}

@Composable
fun TopBar(title: String, onBack: () -> Unit, actions: @Composable () -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = TextMain)
        }
        Text(title, color = TextMain, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        actions()
    }
}
