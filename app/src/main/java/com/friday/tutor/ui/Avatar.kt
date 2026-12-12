package com.friday.tutor.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import kotlin.math.sin
import kotlin.random.Random

private val Skin = Color(0xFFF3C9A8)
private val SkinShade = Color(0xFFE4AF8C)
private val Hair = Color(0xFF2A1B3D)
private val HairLight = Color(0xFF45305F)
private val Iris = Color(0xFF5B3A29)
private val Lip = Color(0xFFD9667A)
private val MouthIn = Color(0xFF6E2232)
private val Blush = Color(0x55FF7E9A)
private val Top = Color(0xFFFF7EB3)

/**
 * Friday's animated face (original design): blinks, breathes, moves her mouth with her voice
 * ([talkLevel] 0..1) and nods a little while the learner speaks ([listenLevel] 0..1).
 */
@Composable
fun FridayAvatar(
    modifier: Modifier,
    talkLevel: () -> Float,
    listenLevel: () -> Float = { 0f },
) {
    var t by remember { mutableLongStateOf(0L) }
    var mouth by remember { mutableFloatStateOf(0f) }
    var nod by remember { mutableFloatStateOf(0f) }
    var eyeOpen by remember { mutableFloatStateOf(1f) }

    LaunchedEffect(Unit) {
        val start = withFrameMillis { it }
        var nextBlink = 1500L
        while (true) {
            withFrameMillis { now ->
                t = now - start
                // blink: ~140 ms every 2.5–5.5 s
                val bp = t - nextBlink
                eyeOpen = when {
                    bp < 0 -> 1f
                    bp < 70 -> 1f - bp / 70f
                    bp < 140 -> (bp - 70) / 70f
                    else -> { nextBlink = t + 2500 + Random.nextLong(3000); 1f }
                }
                val target = talkLevel().coerceIn(0f, 1f)
                mouth += (target - mouth) * 0.45f
                nod += (listenLevel().coerceIn(0f, 1f) - nod) * 0.08f
            }
        }
    }

    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val u = minOf(w, h) / 100f          // 1 unit = 1% of the smaller side
        val cx = w / 2
        val breathe = sin(t / 900.0).toFloat() * 0.6f * u
        val talkBob = sin(t / 140.0).toFloat() * mouth * 0.8f * u
        val tilt = sin(t / 2300.0).toFloat() * 2.5f + nod * sin(t / 260.0).toFloat() * 4f
        val cy = h * 0.47f + breathe + talkBob

        // shoulders / top
        drawRoundRect(
            Brush.verticalGradient(listOf(Top, Color(0xFFE0609A)), startY = cy + 30 * u, endY = h),
            topLeft = Offset(cx - 40 * u, cy + 33 * u), size = Size(80 * u, 40 * u),
            cornerRadius = CornerRadius(26 * u)
        )
        // neck
        drawRoundRect(SkinShade, Offset(cx - 7 * u, cy + 18 * u), Size(14 * u, 18 * u), CornerRadius(5 * u))

        rotate(tilt, Offset(cx, cy + 20 * u)) {
            // back hair
            drawOval(Hair, Offset(cx - 31 * u, cy - 36 * u), Size(62 * u, 74 * u))
            drawRoundRect(Hair, Offset(cx - 31 * u, cy - 6 * u), Size(62 * u, 40 * u), CornerRadius(14 * u))
            // face
            drawOval(Skin, Offset(cx - 24 * u, cy - 28 * u), Size(48 * u, 56 * u))
            // ears
            drawOval(Skin, Offset(cx - 27 * u, cy - 4 * u), Size(6 * u, 10 * u))
            drawOval(Skin, Offset(cx + 21 * u, cy - 4 * u), Size(6 * u, 10 * u))
            // earrings
            drawCircle(Top, 1.4f * u, Offset(cx - 24 * u, cy + 7.5f * u))
            drawCircle(Top, 1.4f * u, Offset(cx + 24 * u, cy + 7.5f * u))

            // fringe / bangs
            val bangs = Path().apply {
                moveTo(cx - 26 * u, cy - 6 * u)
                cubicTo(cx - 28 * u, cy - 34 * u, cx + 4 * u, cy - 42 * u, cx + 24 * u, cy - 22 * u)
                cubicTo(cx + 28 * u, cy - 16 * u, cx + 27 * u, cy - 8 * u, cx + 26 * u, cy - 4 * u)
                cubicTo(cx + 18 * u, cy - 18 * u, cx + 4 * u, cy - 20 * u, cx - 4 * u, cy - 15 * u)
                cubicTo(cx - 12 * u, cy - 20 * u, cx - 20 * u, cy - 14 * u, cx - 26 * u, cy - 6 * u)
                close()
            }
            drawPath(bangs, Brush.linearGradient(listOf(HairLight, Hair),
                start = Offset(cx, cy - 40 * u), end = Offset(cx, cy - 10 * u)))

            // eyebrows (lift a bit while talking)
            val browLift = mouth * 1.2f * u
            drawLine(Hair, Offset(cx - 15 * u, cy - 9 * u - browLift), Offset(cx - 6 * u, cy - 10 * u - browLift),
                strokeWidth = 1.6f * u, cap = StrokeCap.Round)
            drawLine(Hair, Offset(cx + 6 * u, cy - 10 * u - browLift), Offset(cx + 15 * u, cy - 9 * u - browLift),
                strokeWidth = 1.6f * u, cap = StrokeCap.Round)

            // eyes
            eye(cx - 10.5f * u, cy - 2 * u, u, eyeOpen)
            eye(cx + 10.5f * u, cy - 2 * u, u, eyeOpen)

            // blush
            drawOval(Blush, Offset(cx - 20 * u, cy + 5 * u), Size(9 * u, 5 * u))
            drawOval(Blush, Offset(cx + 11 * u, cy + 5 * u), Size(9 * u, 5 * u))

            // nose
            drawLine(SkinShade, Offset(cx, cy + 3 * u), Offset(cx - 1.2f * u, cy + 7 * u), strokeWidth = 1.1f * u, cap = StrokeCap.Round)

            // mouth
            val open = mouth.coerceIn(0f, 1f)
            val mw = (9 - open * 2) * u
            val mh = (0.8f + open * 6.5f) * u
            val my = cy + 14 * u
            if (open < 0.06f) {
                // closed smile
                val smile = Path().apply {
                    moveTo(cx - mw / 2 - 1 * u, my)
                    quadraticBezierTo(cx, my + 4 * u, cx + mw / 2 + 1 * u, my)
                }
                drawPath(smile, Lip, style = Stroke(1.6f * u, cap = StrokeCap.Round))
            } else {
                drawOval(MouthIn, Offset(cx - mw / 2, my - mh / 3), Size(mw, mh))
                drawOval(Color.White.copy(alpha = 0.9f), Offset(cx - mw / 2.6f, my - mh / 3), Size(mw / 1.3f, mh * 0.22f))
                drawOval(Lip, Offset(cx - mw / 2, my - mh / 3), Size(mw, mh), style = Stroke(1.2f * u))
            }
        }
    }
}

private fun DrawScope.eye(x: Float, y: Float, u: Float, open: Float) {
    val ew = 7.5f * u
    val eh = 8.5f * u * open.coerceIn(0.08f, 1f)
    translate(x, y) {
        if (open < 0.15f) {
            drawLine(Hair, Offset(-ew / 2, 0f), Offset(ew / 2, 0f), strokeWidth = 1.3f * u, cap = StrokeCap.Round)
        } else {
            drawOval(Color.White, Offset(-ew / 2, -eh / 2), Size(ew, eh))
            drawOval(Iris, Offset(-ew * 0.33f, -eh * 0.42f), Size(ew * 0.66f, eh * 0.84f))
            drawOval(Color(0xFF1C0F0A), Offset(-ew * 0.17f, -eh * 0.2f), Size(ew * 0.34f, eh * 0.4f))
            drawCircle(Color.White, 0.9f * u, Offset(ew * 0.1f, -eh * 0.18f))
            // upper lash line
            drawArc(Hair, 200f, 140f, false, Offset(-ew / 2 - 0.4f * u, -eh / 2 - 0.2f * u), Size(ew + 0.8f * u, eh),
                style = Stroke(1.2f * u, cap = StrokeCap.Round))
        }
    }
}
