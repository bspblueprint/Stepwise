package com.stepwise.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin

/** Colours in the style of the iPhone activity rings. */
object RingColors {
    val StepsStart = Color(0xFFE8104C)
    val StepsEnd = Color(0xFFFF5C9A)
    val ActiveStart = Color(0xFF6FD600)
    val ActiveEnd = Color(0xFFC6FF3C)
    val WaterStart = Color(0xFF00A8E8)
    val WaterEnd = Color(0xFF5CF0FF)
    val Background = Color(0xFF0B0B0D)
}

data class RingSpec(val progress: Float, val startColor: Color, val endColor: Color)

/**
 * Concentric gradient rings, outermost first. Each ring grows from 0 when shown, and a value
 * over 100% keeps going round with a shadow on the tip, like the iPhone Fitness rings.
 */
@Composable
fun ActivityRings(
    rings: List<RingSpec>,
    modifier: Modifier = Modifier,
    ringWidth: Dp = 22.dp,
    gap: Dp = 3.dp,
) {
    val animated = rings.map { spec ->
        val anim = remember { Animatable(0f) }
        LaunchedEffect(spec.progress) {
            anim.animateTo(spec.progress.coerceIn(0f, 3f), tween(durationMillis = 1_400, easing = FastOutSlowInEasing))
        }
        anim
    }
    Canvas(modifier) {
        val stroke = ringWidth.toPx()
        val spacing = gap.toPx()
        rings.forEachIndexed { i, spec ->
            val radius = size.minDimension / 2f - stroke / 2f - i * (stroke + spacing)
            if (radius <= 0f) return@forEachIndexed
            drawCircle(spec.startColor.copy(alpha = 0.22f), radius, center, style = Stroke(stroke))
            val p = animated[i].value
            if (p > 0.001f) drawRingArc(center, radius, stroke, p, spec.startColor, spec.endColor)
        }
    }
}

private fun DrawScope.drawRingArc(c: Offset, r: Float, stroke: Float, progress: Float, start: Color, end: Color) {
    val topLeft = Offset(c.x - r, c.y - r)
    val arcSize = Size(2f * r, 2f * r)
    fun point(angleDeg: Float): Offset {
        val rad = Math.toRadians(angleDeg.toDouble())
        return Offset(c.x + r * cos(rad).toFloat(), c.y + r * sin(rad).toFloat())
    }
    // Rotate so angle 0 is 12 o'clock and the sweep gradient starts at the top.
    rotate(degrees = -90f, pivot = c) {
        if (progress <= 1f) {
            val brush = if (progress < 1f) {
                Brush.sweepGradient(0f to start, progress to end, 1f to end, center = c)
            } else {
                Brush.sweepGradient(0f to start, 1f to end, center = c)
            }
            drawArc(brush, 0f, 360f * progress, false, topLeft, arcSize, style = Stroke(stroke, cap = StrokeCap.Butt))
            drawCircle(start, stroke / 2f, point(0f))
            drawCircle(end, stroke / 2f, point(360f * progress))
        } else {
            // Full lap in gradient, then the extra lap in the end colour with a shadowed tip.
            drawArc(
                Brush.sweepGradient(0f to start, 1f to end, center = c),
                0f, 360f, false, topLeft, arcSize, style = Stroke(stroke, cap = StrokeCap.Butt),
            )
            val extra = 360f * (progress - 1f)
            drawArc(end, 0f, extra, false, topLeft, arcSize, style = Stroke(stroke, cap = StrokeCap.Butt))
            drawCircle(Color.Black.copy(alpha = 0.35f), stroke * 0.58f, point(extra + 4f))
            drawCircle(end, stroke / 2f, point(extra))
        }
    }
}
