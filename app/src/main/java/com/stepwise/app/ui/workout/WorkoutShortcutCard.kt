package com.stepwise.app.ui.workout

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stepwise.app.domain.WorkoutMath
import com.stepwise.app.domain.WorkoutType
import com.stepwise.app.ui.components.rememberPulseScale
import kotlin.math.roundToInt

/** Today screen card: the live workout if one is running, otherwise today's result or a Start button. */
@Composable
fun WorkoutShortcutCard(onOpen: () -> Unit, vm: WorkoutViewModel = hiltViewModel()) {
    val live by vm.live.collectAsStateWithLifecycle()
    val recent by vm.recent.collectAsStateWithLifecycle()
    val setup by vm.setup.collectAsStateWithLifecycle()
    val today = remember { java.time.LocalDate.now().toEpochDay() }
    val doneToday = recent.filter { it.epochDay == today }
    val l = live

    ElevatedCard(onClick = onOpen, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            val pulse = rememberPulseScale(enabled = l != null && !l.paused)
            Box(
                Modifier
                    .size(48.dp)
                    .scale(if (l != null && !l.paused) pulse else 1f)
                    .clip(CircleShape)
                    .background(
                        if ((l?.type ?: setup?.type) == WorkoutType.CYCLE) Color(0x330A84FF) else Color(0x3334C759)
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text(if ((l?.type ?: setup?.type) == WorkoutType.CYCLE) "🚴" else "🚶", fontSize = 24.sp)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                when {
                    l != null -> {
                        Text(
                            "${if (l.paused) "⏸ Paused" else "● Live"} · ${l.type.verb} ${WorkoutMath.clock(l.activeSeconds)}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            "${(l.progress * 100).roundToInt()}% of ${WorkoutMath.targetText(l.target, l.targetValue)} · ${WorkoutMath.km(l.distanceM)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    doneToday.isNotEmpty() -> {
                        val minutes = doneToday.sumOf { it.activeSeconds } / 60
                        Text(
                            "✅ Morning workout done",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            "$minutes min · ${WorkoutMath.km(doneToday.sumOf { it.distanceM })} · ${doneToday.sumOf { it.kcal }.roundToInt()} kcal",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    else -> {
                        Text("Morning workout", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(
                            setup?.let { "${it.type.label} · ${WorkoutMath.targetText(it.target, it.value)} with live tracking" }
                                ?: "Walk or cycle with live tracking",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            if (l == null && doneToday.isEmpty()) {
                Button(onClick = onOpen) { Text("Go") }
            }
        }
    }
}
