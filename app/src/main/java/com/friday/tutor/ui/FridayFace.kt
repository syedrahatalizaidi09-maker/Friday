package com.friday.tutor.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import java.io.File
import kotlin.math.sin

/**
 * Friday's face: the user's chosen photo (with live voice rings, like a call screen)
 * or the built-in animated avatar.
 */
@Composable
fun FridayFace(
    modifier: Modifier,
    photoPath: String,
    talkLevel: () -> Float,
    listenLevel: () -> Float = { 0f },
) {
    val bitmap = remember(photoPath) {
        val path = photoPath.substringBefore("?")
        if (path.isBlank() || !File(path).exists()) null
        else try { BitmapFactory.decodeFile(path)?.asImageBitmap() } catch (e: Exception) { null }
    }
    if (bitmap == null) {
        FridayAvatar(modifier, talkLevel, listenLevel)
        return
    }
    var t by remember { mutableLongStateOf(0L) }
    var level by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        val start = withFrameMillis { it }
        while (true) withFrameMillis { now ->
            t = now - start
            level += (talkLevel().coerceIn(0f, 1f) - level) * 0.35f
        }
    }
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val side = if (maxWidth < maxHeight) maxWidth else maxHeight
        val photo = side * 0.62f
        Canvas(Modifier.fillMaxSize()) {
            val r = size.minDimension * 0.31f
            for (i in 0 until 3) {
                val phase = ((t / 900f) + i / 3f) % 1f
                val grow = r * (1f + phase * (0.25f + level * 0.5f))
                drawCircle(Pink.copy(alpha = (1f - phase) * (0.15f + level * 0.5f)), grow, style = Stroke(4f + level * 8f))
            }
        }
        Image(
            bitmap, contentDescription = "Friday",
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(photo).scale(1f + level * 0.03f + sin(t / 900.0).toFloat() * 0.005f).clip(CircleShape)
        )
    }
}
