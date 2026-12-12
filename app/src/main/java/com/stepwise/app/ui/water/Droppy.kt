package com.stepwise.app.ui.water

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** How Droppy, the water-drop mascot, feels about today's water. */
enum class DroppyMood { THIRSTY, OK, HAPPY, CELEBRATING }

object DroppyLines {
    private val thirsty = listOf(
        "I'm turning into a raisin here!",
        "My tongue is a desert. Send water!",
        "Even cacti drink more than this.",
        "Glug glug? Glug glug, please!",
        "Hydrate or die-drate!",
        "Warning: human is running on dust.",
        "I can hear your cells crying.",
    )
    private val ok = listOf(
        "Water you waiting for? One more glass!",
        "Sip happens. Keep it flowing!",
        "Nice start. I could go for a refill though…",
        "Stay calm and hydrate on.",
    )
    private val happy = listOf(
        "Ahh, that's the stuff!",
        "You're making waves today!",
        "Splashing good work!",
        "Hydration level: impressive.",
    )
    private val celebrating = listOf(
        "Water goal done! I'm doing a happy splash!",
        "Hydration hero! Take a bow.",
        "Fully charged. Glug-tastic!",
    )

    fun line(mood: DroppyMood, seed: Int): String {
        val list = when (mood) {
            DroppyMood.THIRSTY -> thirsty
            DroppyMood.OK -> ok
            DroppyMood.HAPPY -> happy
            DroppyMood.CELEBRATING -> celebrating
        }
        return list[Math.floorMod(seed, list.size)]
    }
}

/**
 * Animated water-drop character. It bobs and blinks all the time. When thirsty it wobbles,
 * pants with its tongue out and sweats; when happy it smiles; when celebrating it squints
 * with joy and sparkles. Each change of [jumpKey] makes it jump and spin.
 */
@Composable
fun Droppy(mood: DroppyMood, modifier: Modifier = Modifier, jumpKey: Int = 0) {
    val t = rememberInfiniteTransition(label = "droppy")
    val bob by t.animateFloat(
        0f, 1f,
        infiniteRepeatable(tween(1_100, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "bob",
    )
    val wobble by t.animateFloat(
        -1f, 1f,
        infiniteRepeatable(tween(420, easing = LinearEasing), RepeatMode.Reverse),
        label = "wobble",
    )
    val blink by t.animateFloat(
        1f, 1f,
        infiniteRepeatable(
            keyframes {
                durationMillis = 3_400
                1f at 0
                1f at 3_050
                0.08f at 3_150
                1f at 3_250
            }
        ),
        label = "blink",
    )
    val look by t.animateFloat(
        -1f, 1f,
        infiniteRepeatable(tween(2_600, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "look",
    )
    val sweat by t.animateFloat(
        0f, 1f,
        infiniteRepeatable(tween(1_400, easing = LinearEasing)),
        label = "sweat",
    )
    val sparkle by t.animateFloat(
        0f, 360f,
        infiniteRepeatable(tween(3_000, easing = LinearEasing)),
        label = "sparkle",
    )

    val jump = remember { Animatable(0f) }
    LaunchedEffect(jumpKey) {
        if (jumpKey > 0) {
            jump.snapTo(0f)
            jump.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessLow))
            jump.snapTo(0f)
        }
    }

    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val r = w * 0.32f
        val cx = w / 2f
        val cy = h * 0.6f
        val jumpLift = sin(jump.value * PI).toFloat() * h * 0.22f
        val lift = bob * h * 0.03f + jumpLift
        val tilt = when (mood) {
            DroppyMood.THIRSTY -> wobble * 7f
            DroppyMood.CELEBRATING -> wobble * 4f
            else -> 0f
        } + jump.value * 360f

        translate(top = -lift) {
            rotate(degrees = tilt, pivot = Offset(cx, cy)) {
                drawBody(cx, cy, r, mood)
                drawEyes(cx, cy, r, mood, blink, look)
                drawMouth(cx, cy, r, mood, wobble)
                if (mood == DroppyMood.HAPPY || mood == DroppyMood.CELEBRATING) {
                    drawCircle(Color(0xFFFF8FB1).copy(alpha = 0.55f), r * 0.11f, Offset(cx - r * 0.55f, cy + r * 0.18f))
                    drawCircle(Color(0xFFFF8FB1).copy(alpha = 0.55f), r * 0.11f, Offset(cx + r * 0.55f, cy + r * 0.18f))
                }
            }
            if (mood == DroppyMood.THIRSTY) drawSweat(cx + r * 0.85f, cy - r * 0.55f + sweat * r * 0.9f, r * 0.16f, 1f - sweat)
        }
        if (mood == DroppyMood.CELEBRATING) drawSparkles(cx, cy - lift, r, sparkle)
    }
}

private fun DrawScope.dropPath(cx: Float, cy: Float, r: Float): Path = Path().apply {
    val tip = cy - r * 2.05f
    moveTo(cx, tip)
    quadraticBezierTo(cx + r * 0.95f, cy - r * 0.95f, cx + r, cy)
    arcTo(Rect(cx - r, cy - r, cx + r, cy + r), 0f, 180f, false)
    quadraticBezierTo(cx - r * 0.95f, cy - r * 0.95f, cx, tip)
    close()
}

private fun DrawScope.drawBody(cx: Float, cy: Float, r: Float, mood: DroppyMood) {
    val (top, bottom) = if (mood == DroppyMood.THIRSTY) {
        Color(0xFFB8DDF5) to Color(0xFF6FA6D6)
    } else {
        Color(0xFF8FDBFF) to Color(0xFF1E88E5)
    }
    val body = dropPath(cx, cy, r)
    drawPath(body, Brush.verticalGradient(listOf(top, bottom), startY = cy - r * 2f, endY = cy + r))
    drawPath(body, Color(0xFF0D47A1).copy(alpha = 0.35f), style = Stroke(width = r * 0.05f))
    // Shine
    drawOval(Color.White.copy(alpha = 0.55f), Offset(cx - r * 0.62f, cy - r * 0.78f), Size(r * 0.28f, r * 0.5f))
}

private fun DrawScope.drawEyes(cx: Float, cy: Float, r: Float, mood: DroppyMood, blink: Float, look: Float) {
    val eyeY = cy - r * 0.12f
    val dx = r * 0.36f
    val eyeR = r * 0.2f
    listOf(cx - dx, cx + dx).forEach { ex ->
        val center = Offset(ex, eyeY)
        if (mood == DroppyMood.CELEBRATING) {
            // Happy squint: ^ ^
            drawArc(
                Color(0xFF0D2240), 200f, 140f, false,
                Offset(ex - eyeR, eyeY - eyeR * 0.4f), Size(eyeR * 2f, eyeR * 1.6f),
                style = Stroke(width = r * 0.08f, cap = StrokeCap.Round),
            )
        } else {
            scale(scaleX = 1f, scaleY = blink, pivot = center) {
                drawCircle(Color.White, eyeR, center)
                drawCircle(Color(0xFF0D2240), eyeR * 0.48f, Offset(ex + look * eyeR * 0.35f, eyeY + eyeR * 0.1f))
                drawCircle(Color.White, eyeR * 0.14f, Offset(ex + look * eyeR * 0.35f + eyeR * 0.15f, eyeY - eyeR * 0.1f))
            }
            if (mood == DroppyMood.THIRSTY) {
                // Droopy, tired eyelids
                drawArc(
                    Color(0xFF8DBCE3), 180f, 180f, true,
                    Offset(ex - eyeR * 1.05f, eyeY - eyeR * 1.05f), Size(eyeR * 2.1f, eyeR * 1.7f),
                )
            }
        }
    }
}

private fun DrawScope.drawMouth(cx: Float, cy: Float, r: Float, mood: DroppyMood, wobble: Float) {
    val mouthY = cy + r * 0.35f
    val dark = Color(0xFF0D2240)
    when (mood) {
        DroppyMood.THIRSTY -> {
            // Panting open mouth with the tongue hanging out and wagging
            drawOval(dark, Offset(cx - r * 0.22f, mouthY - r * 0.12f), Size(r * 0.44f, r * 0.32f))
            val tongueX = cx - r * 0.12f + wobble * r * 0.06f
            drawRoundTongue(tongueX, mouthY + r * 0.05f, r * 0.24f, r * 0.34f)
        }
        DroppyMood.OK -> drawArc(
            dark, 20f, 140f, false,
            Offset(cx - r * 0.25f, mouthY - r * 0.2f), Size(r * 0.5f, r * 0.3f),
            style = Stroke(width = r * 0.07f, cap = StrokeCap.Round),
        )
        DroppyMood.HAPPY -> drawArc(
            dark, 0f, 180f, true,
            Offset(cx - r * 0.3f, mouthY - r * 0.2f), Size(r * 0.6f, r * 0.44f),
        )
        DroppyMood.CELEBRATING -> {
            drawArc(dark, 0f, 180f, true, Offset(cx - r * 0.36f, mouthY - r * 0.24f), Size(r * 0.72f, r * 0.6f))
            drawOval(Color(0xFFFF6F91), Offset(cx - r * 0.16f, mouthY + r * 0.08f), Size(r * 0.32f, r * 0.16f))
        }
    }
}

private fun DrawScope.drawRoundTongue(x: Float, y: Float, w: Float, h: Float) {
    drawRoundRect(
        Color(0xFFFF6F91),
        topLeft = Offset(x, y),
        size = Size(w, h),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(w / 2f, w / 2f),
    )
    drawLine(Color(0xFFE0496F), Offset(x + w / 2f, y + h * 0.15f), Offset(x + w / 2f, y + h * 0.65f), strokeWidth = w * 0.08f)
}

private fun DrawScope.drawSweat(x: Float, y: Float, size: Float, alpha: Float) {
    val path = Path().apply {
        moveTo(x, y - size * 1.4f)
        quadraticBezierTo(x + size, y, x, y + size * 0.6f)
        quadraticBezierTo(x - size, y, x, y - size * 1.4f)
        close()
    }
    drawPath(path, Color(0xFF9FE3FF).copy(alpha = alpha.coerceIn(0f, 1f)))
}

private fun DrawScope.drawSparkles(cx: Float, cy: Float, r: Float, angleDeg: Float) {
    val colors = listOf(Color(0xFFFFC107), Color(0xFF5CF0FF), Color(0xFFFF5C9A), Color(0xFFC6FF3C))
    repeat(4) { i ->
        val a = Math.toRadians((angleDeg + i * 90f).toDouble())
        val p = Offset(cx + (r * 1.6f * cos(a)).toFloat(), cy - r * 0.6f + (r * 1.2f * sin(a)).toFloat())
        val s = r * 0.14f
        val star = Path().apply {
            moveTo(p.x, p.y - s * 2f)
            lineTo(p.x + s * 0.5f, p.y - s * 0.5f)
            lineTo(p.x + s * 2f, p.y)
            lineTo(p.x + s * 0.5f, p.y + s * 0.5f)
            lineTo(p.x, p.y + s * 2f)
            lineTo(p.x - s * 0.5f, p.y + s * 0.5f)
            lineTo(p.x - s * 2f, p.y)
            lineTo(p.x - s * 0.5f, p.y - s * 0.5f)
            close()
        }
        drawPath(star, colors[i])
    }
}
