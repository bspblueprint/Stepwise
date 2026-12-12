@file:OptIn(ExperimentalMaterial3Api::class)

package com.stepwise.app.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Screen frame with a top app bar. Insets for the bottom bar are applied by the parent. */
@Composable
fun ScreenScaffold(
    title: String,
    actions: @Composable RowScope.() -> Unit = {},
    navigationIcon: @Composable () -> Unit = {},
    snackbarHost: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    Scaffold(
        topBar = { TopAppBar(title = { Text(title) }, navigationIcon = navigationIcon, actions = actions) },
        snackbarHost = snackbarHost,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        content = content,
    )
}

@Composable
fun SectionCard(
    title: String? = null,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    OutlinedCard(modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            if (title != null) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
            }
            content()
        }
    }
}

@Composable
fun StatTile(label: String, value: String, modifier: Modifier = Modifier) {
    OutlinedCard(modifier) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

@Composable
fun ProgressRing(
    progress: Float,
    color: Color,
    modifier: Modifier = Modifier,
    stroke: Dp = 14.dp,
) {
    val animated by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 900, easing = FastOutSlowInEasing),
        label = "ring",
    )
    val track = color.copy(alpha = 0.16f)
    Canvas(modifier.padding(stroke / 2)) {
        val style = Stroke(width = stroke.toPx(), cap = StrokeCap.Round)
        drawArc(track, startAngle = -90f, sweepAngle = 360f, useCenter = false, style = style)
        if (animated > 0f) {
            drawArc(color, startAngle = -90f, sweepAngle = 360f * animated, useCenter = false, style = style)
        }
    }
}

/**
 * Simple bar chart. [labels] has one entry per bar (use "" to skip a label).
 * [overlay] draws dots (for example intake) on top of the bars.
 */
@Composable
fun BarChart(
    values: List<Float>,
    labels: List<String>,
    modifier: Modifier = Modifier,
    goal: Float? = null,
    overlay: List<Float?> = emptyList(),
    barColor: Color = MaterialTheme.colorScheme.primary,
    mutedColor: Color = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
    overlayColor: Color = MaterialTheme.colorScheme.tertiary,
    dimBelowGoal: Boolean = false,
    height: Dp = 180.dp,
) {
    val goalColor = MaterialTheme.colorScheme.outline
    val maxValue = (values + listOfNotNull(goal) + overlay.filterNotNull()).maxOrNull()?.takeIf { it > 0f } ?: 1f
    Column(modifier) {
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(height),
        ) {
            val count = values.size.coerceAtLeast(1)
            val slot = size.width / count
            val barWidth = (slot * 0.62f).coerceAtLeast(1f)
            values.forEachIndexed { i, v ->
                val h = (v / maxValue) * size.height
                if (h > 0f) {
                    val color = if (!dimBelowGoal || goal == null || v >= goal) barColor else mutedColor
                    drawRoundRect(
                        color = color,
                        topLeft = Offset(i * slot + (slot - barWidth) / 2f, size.height - h),
                        size = Size(barWidth, h),
                        cornerRadius = CornerRadius(barWidth / 4f, barWidth / 4f),
                    )
                }
            }
            overlay.forEachIndexed { i, v ->
                if (v != null) {
                    drawCircle(
                        color = overlayColor,
                        radius = 4.dp.toPx(),
                        center = Offset(i * slot + slot / 2f, size.height - (v / maxValue) * size.height),
                    )
                }
            }
            if (goal != null) {
                val y = size.height - (goal / maxValue) * size.height
                drawLine(
                    color = goalColor,
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = 1.5.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f)),
                )
            }
        }
        AxisLabels(labels)
    }
}

/**
 * Up to 14 labels are placed under their bars. For longer series only the non-empty
 * labels are shown, spread from the left edge to the right edge.
 */
@Composable
fun AxisLabels(labels: List<String>) {
    val style = MaterialTheme.typography.labelSmall
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    if (labels.size <= 14) {
        Row(Modifier.fillMaxWidth()) {
            labels.forEach { label ->
                Text(
                    text = label,
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                    style = style,
                    color = color,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    } else {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            labels.filter { it.isNotEmpty() }.forEach { label ->
                Text(text = label, style = style, color = color, maxLines = 1)
            }
        }
    }
}

/**
 * Weight chart: raw weigh-ins as dots, the 7-day average as a line, goal as a dashed line.
 * Points are (dayIndex from 0 to [dayCount] - 1, kg).
 */
@Composable
fun WeightChart(
    raw: List<Pair<Int, Double>>,
    trend: List<Pair<Int, Double>>,
    dayCount: Int,
    goal: Double?,
    modifier: Modifier = Modifier,
    height: Dp = 200.dp,
) {
    val dotColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
    val lineColor = MaterialTheme.colorScheme.primary
    val goalColor = MaterialTheme.colorScheme.tertiary
    val all = raw.map { it.second } + trend.map { it.second } + listOfNotNull(goal)
    if (all.isEmpty()) return
    val minV = all.min() - 0.5
    val maxV = all.max() + 0.5
    Canvas(
        modifier
            .fillMaxWidth()
            .height(height),
    ) {
        val span = (dayCount - 1).coerceAtLeast(1)
        fun x(day: Int) = day.toFloat() / span * size.width
        fun y(kg: Double) = (size.height - (kg - minV) / (maxV - minV) * size.height).toFloat()

        if (goal != null) {
            drawLine(
                color = goalColor,
                start = Offset(0f, y(goal)),
                end = Offset(size.width, y(goal)),
                strokeWidth = 1.5.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f)),
            )
        }
        raw.forEach { (day, kg) -> drawCircle(dotColor, radius = 3.5.dp.toPx(), center = Offset(x(day), y(kg))) }
        if (trend.size >= 2) {
            val path = Path()
            trend.forEachIndexed { i, (day, kg) ->
                if (i == 0) path.moveTo(x(day), y(kg)) else path.lineTo(x(day), y(kg))
            }
            drawPath(path, lineColor, style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round))
        } else {
            trend.forEach { (day, kg) -> drawCircle(lineColor, radius = 4.dp.toPx(), center = Offset(x(day), y(kg))) }
        }
    }
}

/** Dialog with a numeric field and optional one-tap presets. */
@Composable
fun NumberInputDialog(
    title: String,
    label: String,
    onConfirm: (Double) -> Unit,
    onDismiss: () -> Unit,
    initial: String = "",
    presets: List<Pair<String, Double>> = emptyList(),
) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { v -> text = v.filter { it.isDigit() || it == '.' }.take(7) },
                    label = { Text(label) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                if (presets.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        presets.forEach { (name, value) ->
                            AssistChip(onClick = { onConfirm(value) }, label = { Text(name) })
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = text.toDoubleOrNull() != null,
                onClick = { text.toDoubleOrNull()?.let(onConfirm) },
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
