package com.stepwise.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.offset
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/** A number that counts up (or down) to its new value. */
@Composable
fun AnimatedNumber(
    value: Int,
    format: (Int) -> String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    fontWeight: FontWeight? = null,
) {
    val animated by animateIntAsState(
        targetValue = value,
        animationSpec = tween(durationMillis = 900, easing = FastOutSlowInEasing),
        label = "count",
    )
    Text(format(animated), style = style, fontWeight = fontWeight, modifier = modifier)
}

/** Gentle breathing scale, used on the rings once the goal is reached. */
@Composable
fun rememberPulseScale(enabled: Boolean): Float {
    if (!enabled) return 1f
    val transition = rememberInfiniteTransition(label = "pulse")
    val scale by transition.animateFloat(
        initialValue = 1f,
        targetValue = 1.04f,
        animationSpec = infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "pulseScale",
    )
    return scale
}

private class ConfettiPiece(
    val angle: Float,
    val speed: Float,
    val colorIndex: Int,
    val length: Float,
    val spin: Float,
)

/**
 * One-off confetti burst from the centre of [modifier]'s area. Starts each time [playKey]
 * changes to a value greater than 0.
 */
@Composable
fun ConfettiBurst(playKey: Int, modifier: Modifier = Modifier, onFinished: () -> Unit = {}) {
    val colors = listOf(
        MaterialTheme.colorScheme.primary,
        MaterialTheme.colorScheme.tertiary,
        MaterialTheme.colorScheme.secondary,
        Color(0xFFFFC107),
        Color(0xFF42A5F5),
    )
    val pieces = remember {
        val random = Random(7)
        List(70) {
            ConfettiPiece(
                angle = random.nextFloat() * 2f * PI.toFloat(),
                speed = 0.35f + random.nextFloat() * 0.75f,
                colorIndex = random.nextInt(5),
                length = 14f + random.nextFloat() * 14f,
                spin = random.nextFloat() * 900f - 450f,
            )
        }
    }
    val progress = remember { Animatable(1f) }
    LaunchedEffect(playKey) {
        if (playKey > 0) {
            progress.snapTo(0f)
            progress.animateTo(1f, tween(durationMillis = 2_000, easing = LinearEasing))
            onFinished()
        }
    }
    Canvas(modifier) {
        val t = progress.value
        if (t >= 1f) return@Canvas
        val center = Offset(size.width / 2f, size.height / 2f)
        val reach = size.minDimension * 0.75f
        val eased = 1f - (1f - t) * (1f - t)
        pieces.forEach { p ->
            val distance = p.speed * reach * eased
            val fall = t * t * size.height * 0.45f
            val x = center.x + cos(p.angle) * distance
            val y = center.y + sin(p.angle) * distance + fall
            rotate(degrees = p.spin * t, pivot = Offset(x, y)) {
                drawRect(
                    color = colors[p.colorIndex],
                    topLeft = Offset(x - p.length / 2f, y - p.length / 4f),
                    size = Size(p.length, p.length / 2f),
                    alpha = (1f - t).coerceIn(0f, 1f),
                )
            }
        }
    }
}

/** A glass that fills to [progress] with a moving wave on top. */
@Composable
fun WaterGlass(progress: Float, modifier: Modifier = Modifier) {
    val level by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessVeryLow),
        label = "waterLevel",
    )
    val transition = rememberInfiniteTransition(label = "wave")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 2f * PI.toFloat(),
        animationSpec = infiniteRepeatable(tween(2_400, easing = LinearEasing)),
        label = "wavePhase",
    )
    val water = Color(0xFF3D8BFD)
    val outline = MaterialTheme.colorScheme.outline

    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val inset = w * 0.14f
        val glass = Path().apply {
            moveTo(0f, 0f)
            lineTo(w, 0f)
            lineTo(w - inset, h)
            lineTo(inset, h)
            close()
        }
        if (level > 0f) {
            clipPath(glass) {
                val top = h * (1f - level)
                val amplitude = if (level < 0.98f) h * 0.03f else 0f
                val wave = Path().apply {
                    moveTo(0f, h)
                    lineTo(0f, top)
                    val steps = 30
                    for (i in 0..steps) {
                        val x = w * i / steps
                        lineTo(x, top + sin(x / w * 3f * PI.toFloat() + phase) * amplitude)
                    }
                    lineTo(w, h)
                    close()
                }
                drawPath(wave, water.copy(alpha = 0.85f))
            }
        }
        drawPath(glass, outline, style = Stroke(width = 2.dp.toPx(), join = StrokeJoin.Round))
    }
}

/** Text that floats up and fades out, e.g. "+250 ml", each time [trigger] increases. */
@Composable
fun FloatingDelta(text: String, trigger: Int, modifier: Modifier = Modifier) {
    val anim = remember { Animatable(1f) }
    LaunchedEffect(trigger) {
        if (trigger > 0) {
            anim.snapTo(0f)
            anim.animateTo(1f, tween(durationMillis = 1_200, easing = FastOutSlowInEasing))
        }
    }
    if (anim.value < 1f) {
        Text(
            text = text,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.titleMedium,
            modifier = modifier
                .offset { IntOffset(0, (-36.dp.toPx() * anim.value).roundToInt()) }
                .graphicsLayer { alpha = 1f - anim.value },
        )
    }
}

/** Refresh icon that spins while a sync is running. */
@Composable
fun SyncIcon(spinning: Boolean) {
    val rotation = if (spinning) {
        val transition = rememberInfiniteTransition(label = "sync")
        val angle by transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(tween(1_000, easing = LinearEasing)),
            label = "syncAngle",
        )
        angle
    } else {
        0f
    }
    Icon(
        Icons.Filled.Refresh,
        contentDescription = if (spinning) "Syncing" else "Sync now",
        modifier = Modifier.graphicsLayer { rotationZ = rotation },
    )
}
