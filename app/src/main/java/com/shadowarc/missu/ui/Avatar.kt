package com.shadowarc.missu.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import com.shadowarc.missu.core.Emotion
import kotlinx.coroutines.delay
import kotlin.math.min
import kotlin.random.Random

private class Face(val open: Float, val smile: Float, val browTilt: Float, val browLift: Float, val blush: Float,
                   val mouthO: Float, val lookX: Float, val lookY: Float, val tilt: Float, val happyEyes: Float, val wink: Float)

private fun faceFor(e: Emotion) = when (e) {
    Emotion.NEUTRAL   -> Face(1.00f,  0.35f, 0f, 0f,   0.35f, 0f,   0f,   0f,   0f,  0f, 0f)
    Emotion.HAPPY     -> Face(1.00f,  0.95f, 0f, 0.1f, 0.75f, 0f,   0f,   0f,   0f,  1f, 0f)
    Emotion.CURIOUS   -> Face(1.10f,  0.10f, 0f, 0.6f, 0.35f, 0f,   0.4f, -0.2f, 4f,  0f, 0f)
    Emotion.SAD       -> Face(0.80f, -0.70f, 1f, 0f,   0.15f, 0f,   0f,   0.3f,  0f,  0f, 0f)
    Emotion.SURPRISED -> Face(1.30f,  0.00f, 0f, 1f,   0.40f, 0.55f, 0f,   0f,   0f,  0f, 0f)
    Emotion.PLAYFUL   -> Face(1.00f,  0.85f, 0f, 0f,   0.75f, 0f,   0f,   0f,  -4f,  0f, 1f)
    Emotion.THINKING  -> Face(0.90f,  0.00f, 0f, 0.3f, 0.30f, 0f,   0.6f, -0.6f, 2f,  0f, 0f)
    Emotion.LISTENING -> Face(1.15f,  0.30f, 0f, 0.2f, 0.40f, 0f,   0f,   0f,   3f,  0f, 0f)
    Emotion.SLEEPY    -> Face(0.30f,  0.20f, 0f, 0f,   0.30f, 0f,   0f,   0.2f,  0f,  0f, 0f)
}

private val SKIN = Color(0xFFFFE3D3)
private val HAIR = Color(0xFF5B4B8A)
private val HAIR_L = Color(0xFF7A67B5)
private val DARK = Color(0xFF2B2150)
private val LIP = Color(0xFFB3475F)

/** Missu's face: blinks, breathes, mouth moves while she speaks, expression follows her mood. Drawn with Compose Canvas (no image files). */
@Composable
fun MissuAvatar(emotion: Emotion, speaking: Boolean, modifier: Modifier = Modifier) {
    val f = faceFor(emotion)
    val open by animateFloatAsState(f.open, tween(220), label = "open")
    val smile by animateFloatAsState(f.smile, tween(260), label = "smile")
    val tiltB by animateFloatAsState(f.browTilt, tween(260), label = "bt")
    val liftB by animateFloatAsState(f.browLift, tween(260), label = "bl")
    val blush by animateFloatAsState(f.blush, tween(300), label = "blush")
    val mO by animateFloatAsState(f.mouthO, tween(200), label = "mo")
    val lx by animateFloatAsState(f.lookX, tween(300), label = "lx")
    val ly by animateFloatAsState(f.lookY, tween(300), label = "ly")
    val tilt by animateFloatAsState(f.tilt, tween(350), label = "tilt")
    val happy by animateFloatAsState(f.happyEyes, tween(200), label = "happy")
    val wink by animateFloatAsState(f.wink, tween(200), label = "wink")

    val blink = remember { Animatable(0f) }
    LaunchedEffect(Unit) { while (true) { delay(Random.nextLong(2200, 5200)); blink.animateTo(1f, tween(70)); blink.animateTo(0f, tween(110)) } }
    val mouth = remember { Animatable(0f) }
    LaunchedEffect(speaking) {
        if (speaking) { while (true) { mouth.animateTo(Random.nextFloat() * 0.8f + 0.2f, tween(90)); delay(15) } } else mouth.animateTo(0f, tween(120))
    }
    val breath by rememberInfiniteTransition(label = "breath").animateFloat(0f, 1f, infiniteRepeatable(tween(3200, easing = LinearEasing), RepeatMode.Reverse), label = "b")

    Canvas(modifier) {
        val w = size.width; val h = size.height
        val r = min(w, h * 0.95f) * 0.30f
        val cx = w / 2f; val cy = h * 0.50f + breath * r * 0.025f

        drawCircle(Brush.radialGradient(listOf(Color(0xFFFFFFFF), Color(0x00DCEAFA)), Offset(cx, cy), r * 2.3f), r * 2.3f, Offset(cx, cy))

        rotate(tilt, Offset(cx, cy)) {
            // back hair + side locks
            drawOval(Brush.verticalGradient(listOf(HAIR_L, HAIR), cy - r * 1.4f, cy + r * 1.2f), Offset(cx - r * 1.38f, cy - r * 1.38f), Size(r * 2.76f, r * 2.65f))
            drawRoundRect(HAIR, Offset(cx - r * 1.42f, cy - r * 0.2f), Size(r * 0.72f, r * 1.95f), CornerRadius(r * 0.36f))
            drawRoundRect(HAIR, Offset(cx + r * 0.70f, cy - r * 0.2f), Size(r * 0.72f, r * 1.95f), CornerRadius(r * 0.36f))
            // shoulders + neck
            drawRoundRect(Color(0xFFF7B6D2), Offset(cx - r * 1.05f, cy + r * 1.28f), Size(r * 2.1f, r * 1.2f), CornerRadius(r * 0.5f))
            drawRoundRect(SKIN, Offset(cx - r * 0.2f, cy + r * 0.95f), Size(r * 0.4f, r * 0.45f), CornerRadius(r * 0.1f))
            // face
            drawOval(SKIN, Offset(cx - r, cy - r * 0.95f), Size(r * 2f, r * 2.1f))
            // blush
            drawOval(Color(0xFFFF8FB1).copy(alpha = 0.55f * blush), Offset(cx - r * 0.76f, cy + r * 0.30f), Size(r * 0.36f, r * 0.19f))
            drawOval(Color(0xFFFF8FB1).copy(alpha = 0.55f * blush), Offset(cx + r * 0.40f, cy + r * 0.30f), Size(r * 0.36f, r * 0.19f))

            // eyes
            val eyeW = r * 0.27f
            val eyeH = (r * 0.34f * open * (1f - blink.value * 0.95f)).coerceAtLeast(r * 0.03f)
            fun eye(ex: Float, ey: Float, arc: Boolean) {
                if (arc) {
                    drawArc(DARK, 200f, 140f, false, Offset(ex - eyeW, ey - eyeW * 0.6f), Size(eyeW * 2f, eyeW * 1.6f), style = Stroke(r * 0.055f, cap = StrokeCap.Round))
                } else {
                    val ox = lx * eyeW * 0.35f; val oy = ly * eyeH * 0.30f
                    drawOval(Brush.verticalGradient(listOf(Color(0xFF9ADCFF), Color(0xFF3A5BD9), Color(0xFF243B9E)), ey - eyeH, ey + eyeH), Offset(ex - eyeW + ox, ey - eyeH + oy), Size(eyeW * 2f, eyeH * 2f))
                    drawOval(DARK, Offset(ex - eyeW * 0.45f + ox, ey - eyeH * 0.5f + oy), Size(eyeW * 0.9f, eyeH * 1.0f))
                    drawCircle(Color.White, eyeW * 0.30f, Offset(ex - eyeW * 0.38f + ox, ey - eyeH * 0.42f + oy))
                    drawCircle(Color.White.copy(alpha = 0.85f), eyeW * 0.15f, Offset(ex + eyeW * 0.38f + ox, ey + eyeH * 0.38f + oy))
                    drawArc(DARK, 190f, 160f, false, Offset(ex - eyeW * 1.08f, ey - eyeH * 1.08f), Size(eyeW * 2.16f, eyeH * 2.16f), style = Stroke(r * 0.05f, cap = StrokeCap.Round))
                }
            }
            val ey = cy + r * 0.02f
            eye(cx - r * 0.42f, ey, happy > 0.5f)
            eye(cx + r * 0.42f, ey, happy > 0.5f || wink > 0.5f)

            // brows
            val by = ey - r * 0.50f - liftB * r * 0.07f
            fun brow(inner: Offset, outer: Offset) = drawLine(HAIR, inner, outer, r * 0.05f, StrokeCap.Round)
            brow(Offset(cx - r * 0.20f, by - tiltB * r * 0.10f), Offset(cx - r * 0.64f, by + tiltB * r * 0.04f))
            brow(Offset(cx + r * 0.20f, by - tiltB * r * 0.10f - liftB * r * 0.03f), Offset(cx + r * 0.64f, by + tiltB * r * 0.04f))

            drawCircle(Color(0xFFD9A48F).copy(alpha = 0.5f), r * 0.02f, Offset(cx, cy + r * 0.30f))

            // mouth
            val my = cy + r * 0.60f
            val mw = r * (0.20f + 0.06f * smile.coerceAtLeast(0f))
            val openAmt = maxOf(mouth.value, mO)
            if (openAmt > 0.08f) {
                val mh = r * (0.05f + 0.22f * openAmt)
                drawOval(LIP, Offset(cx - mw * 0.75f, my - mh * 0.3f), Size(mw * 1.5f, mh))
                drawOval(Color(0xFFF59AA9), Offset(cx - mw * 0.45f, my + mh * 0.25f), Size(mw * 0.9f, mh * 0.45f))
            } else {
                val p = Path().apply { moveTo(cx - mw, my); quadraticBezierTo(cx, my + smile * r * 0.22f, cx + mw, my) }
                drawPath(p, LIP, style = Stroke(r * 0.045f, cap = StrokeCap.Round))
            }

            // bangs
            val b = Path().apply {
                moveTo(cx - r * 1.12f, cy - r * 0.10f)
                cubicTo(cx - r * 1.22f, cy - r * 1.40f, cx + r * 1.22f, cy - r * 1.40f, cx + r * 1.12f, cy - r * 0.10f)
                lineTo(cx + r * 0.98f, cy - r * 0.35f)
                quadraticBezierTo(cx + r * 0.80f, cy - r * 0.95f, cx + r * 0.55f, cy - r * 0.60f)
                quadraticBezierTo(cx + r * 0.35f, cy - r * 1.00f, cx + r * 0.08f, cy - r * 0.62f)
                quadraticBezierTo(cx - r * 0.20f, cy - r * 1.00f, cx - r * 0.42f, cy - r * 0.60f)
                quadraticBezierTo(cx - r * 0.65f, cy - r * 0.95f, cx - r * 0.98f, cy - r * 0.35f)
                close()
            }
            drawPath(b, Brush.verticalGradient(listOf(HAIR_L, HAIR), cy - r * 1.3f, cy - r * 0.4f))
            // hair clip
            drawCircle(Color(0xFFFFD86B), r * 0.10f, Offset(cx + r * 0.86f, cy - r * 0.72f))
            drawCircle(Color(0xFFFFF3C4), r * 0.045f, Offset(cx + r * 0.84f, cy - r * 0.74f))
        }
    }
}
