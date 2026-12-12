package com.stepwise.app.ui.workout

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stepwise.app.data.db.WorkoutSessionEntity
import com.stepwise.app.domain.TargetType
import com.stepwise.app.domain.Units
import com.stepwise.app.domain.WorkoutMath
import com.stepwise.app.domain.WorkoutType
import com.stepwise.app.ui.components.ConfettiBurst
import com.stepwise.app.ui.components.ProgressRing
import com.stepwise.app.ui.components.ScreenScaffold
import com.stepwise.app.ui.components.SectionCard
import com.stepwise.app.ui.components.StatTile
import com.stepwise.app.ui.components.rememberPulseScale
import com.stepwise.app.workout.FinishedWorkout
import com.stepwise.app.workout.GpsStatus
import com.stepwise.app.workout.LiveWorkoutState
import com.stepwise.app.workout.WorkoutService
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

private val WalkColor = Color(0xFF34C759)
private val CycleColor = Color(0xFF0A84FF)
private val DoneColor = Color(0xFFFF9F0A)

private fun colorFor(type: WorkoutType) = if (type == WorkoutType.CYCLE) CycleColor else WalkColor
private fun emojiFor(type: WorkoutType) = if (type == WorkoutType.CYCLE) "🚴" else "🚶"

/** Permissions still missing for a workout. Location gives distance and speed; activity gives steps. */
private fun missingPermissions(context: Context, type: WorkoutType): List<String> {
    fun missing(p: String) = ContextCompat.checkSelfPermission(context, p) != PackageManager.PERMISSION_GRANTED
    return buildList {
        if (missing(Manifest.permission.ACCESS_FINE_LOCATION)) {
            add(Manifest.permission.ACCESS_FINE_LOCATION)
            add(Manifest.permission.ACCESS_COARSE_LOCATION)
        }
        if (type == WorkoutType.WALK && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            missing(Manifest.permission.ACTIVITY_RECOGNITION)
        ) {
            add(Manifest.permission.ACTIVITY_RECOGNITION)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && missing(Manifest.permission.POST_NOTIFICATIONS)) {
            add(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}

@Composable
fun WorkoutScreen(vm: WorkoutViewModel = hiltViewModel()) {
    val setup by vm.setup.collectAsStateWithLifecycle()
    val live by vm.live.collectAsStateWithLifecycle()
    val finished by vm.finished.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val recent by vm.recent.collectAsStateWithLifecycle()
    val week by vm.week.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current

    LaunchedEffect(error) {
        error?.let {
            snackbar.showSnackbar(it)
            vm.dismissError()
        }
    }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        val type = setup?.type ?: WorkoutType.WALK
        val hasLocation = WorkoutService.hasLocationPermission(context)
        val hasActivity = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACTIVITY_RECOGNITION) ==
            PackageManager.PERMISSION_GRANTED
        if (!hasLocation && !(type == WorkoutType.WALK && hasActivity)) {
            scope.launch {
                snackbar.showSnackbar(
                    if (type == WorkoutType.CYCLE) "Allow location so StepWise can track your ride's distance and speed."
                    else "Allow location or physical activity so StepWise can track your walk."
                )
            }
        } else {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            vm.start()
        }
    }

    fun start() {
        val type = setup?.type ?: return
        val missing = missingPermissions(context, type)
        if (missing.isEmpty()) {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            vm.start()
        } else {
            launcher.launch(missing.toTypedArray())
        }
    }

    val l = live
    val f = finished
    ScreenScaffold(
        title = when {
            l != null -> "${emojiFor(l.type)} ${l.type.verb}"
            else -> "Workout"
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            when {
                l != null -> LiveView(
                    state = l,
                    onPause = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        vm.pause()
                    },
                    onResume = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        vm.resume()
                    },
                    onFinish = { vm.finish() },
                )
                f != null -> FinishedView(f, onDone = { vm.dismissFinished() })
                else -> setup?.let { s ->
                    SetupView(
                        setup = s,
                        week = week,
                        recent = recent,
                        today = remember { java.time.LocalDate.now().toEpochDay() },
                        onType = vm::setType,
                        onTarget = vm::setTarget,
                        onValue = vm::setValue,
                        onVoice = vm::setVoice,
                        onStart = ::start,
                        onDelete = vm::delete,
                    )
                }
            }
        }
    }
}

// ---- Start screen ------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SetupView(
    setup: WorkoutSetup,
    week: WorkoutWeek,
    recent: List<WorkoutSessionEntity>,
    today: Long,
    onType: (WorkoutType) -> Unit,
    onTarget: (TargetType) -> Unit,
    onValue: (Int) -> Unit,
    onVoice: (Boolean) -> Unit,
    onStart: () -> Unit,
    onDelete: (Long) -> Unit,
) {
    var deleting by remember { mutableStateOf<WorkoutSessionEntity?>(null) }
    val color = colorFor(setup.type)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Column {
                Text(
                    "Ready for your morning ${if (setup.type == WorkoutType.CYCLE) "ride" else "walk"}?",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                val line = when {
                    week.streakDays >= 2 -> "🔥 ${week.streakDays}-day streak. Keep it alive today!"
                    week.sessions > 0 -> "${week.sessions} session${if (week.sessions == 1) "" else "s"} this week. Nice work."
                    else -> "Pick an activity and a target, then press Start. Tracking is live from the first second."
                }
                Text(line, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        item {
            SectionCard(title = "Activity") {
                val types = WorkoutType.entries
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    types.forEachIndexed { i, t ->
                        SegmentedButton(
                            selected = setup.type == t,
                            onClick = { onType(t) },
                            shape = SegmentedButtonDefaults.itemShape(index = i, count = types.size),
                        ) { Text("${emojiFor(t)} ${t.label}") }
                    }
                }
            }
        }

        item {
            SectionCard(title = "Target") {
                val options = WorkoutMath.targetTypesFor(setup.type)
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    options.forEachIndexed { i, t ->
                        SegmentedButton(
                            selected = setup.target == t,
                            onClick = { onTarget(t) },
                            shape = SegmentedButtonDefaults.itemShape(index = i, count = options.size),
                        ) { Text(t.label) }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    targetHint(setup),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                val step = WorkoutMath.increment(setup.type, setup.target)
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    FilledTonalButton(onClick = { onValue(setup.value - step) }) { Text("−", fontSize = 22.sp) }
                    AnimatedContent(targetState = setup.value, label = "target") { v ->
                        Text(
                            WorkoutMath.targetText(setup.target, v),
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                            color = color,
                        )
                    }
                    FilledTonalButton(onClick = { onValue(setup.value + step) }) { Text("+", fontSize = 22.sp) }
                }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    WorkoutMath.quickPicks(setup.type, setup.target).forEach { v ->
                        FilterChip(
                            selected = setup.value == v,
                            onClick = { onValue(v) },
                            label = { Text(shortTarget(setup.target, v), maxLines = 1) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        item {
            SectionCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("🔊 Voice coach", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(
                            "Speaks your progress at 25%, 50%, 75% and when you hit the target.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = setup.voice, onCheckedChange = onVoice)
                }
            }
        }

        item {
            val pulse = rememberPulseScale(enabled = true)
            Button(
                onClick = onStart,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(68.dp)
                    .scale(0.98f + (pulse - 1f) * 0.5f),
                colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = Color.White),
            ) {
                Text(
                    "▶  Start ${setup.type.label.lowercase()} · ${WorkoutMath.targetText(setup.target, setup.value)}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
            }
            Text(
                "Keeps tracking with the screen off. Pause and Finish are on the lock-screen notification too.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
            )
        }

        if (week.sessions > 0) {
            item {
                SectionCard(title = "Last 7 days") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatTile("sessions", "${week.sessions}", Modifier.weight(1f))
                        StatTile("time", hoursMinutes(week.seconds), Modifier.weight(1f))
                        StatTile("distance", WorkoutMath.km(week.distanceM), Modifier.weight(1f))
                        StatTile("kcal", "${week.kcal.roundToInt()}", Modifier.weight(1f))
                    }
                }
            }
        }

        if (recent.isNotEmpty()) {
            item {
                Text("Recent", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
            items(recent.take(15), key = { it.id }) { session ->
                HistoryRow(session, today, onDelete = { deleting = session })
            }
        }
    }

    deleting?.let { s ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete this workout?") },
            text = { Text("${WorkoutViewModel.dayLabel(s.epochDay, today)} · ${hoursMinutes(s.activeSeconds.toLong())} · ${WorkoutMath.km(s.distanceM)}") },
            confirmButton = {
                TextButton(onClick = {
                    onDelete(s.id)
                    deleting = null
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } },
        )
    }
}

private fun targetHint(s: WorkoutSetup): String = when (s.target) {
    TargetType.TIME ->
        "Recommended. Time works the same for walking and cycling, so it's the fairest daily target." +
            if (s.type == WorkoutType.CYCLE) " Distance and speed come from GPS." else " Steps and distance are tracked too."
    TargetType.STEPS -> "Counted by the phone's step sensor. Keep the phone in your pocket. About 100 steps a minute is a brisk walk."
    TargetType.DISTANCE ->
        "Measured by GPS, best outdoors." + if (s.type == WorkoutType.CYCLE) " Cycling doesn't create steps, so distance or time are the targets." else ""
}

private fun shortTarget(target: TargetType, v: Int): String = when (target) {
    TargetType.TIME -> "$v m"
    TargetType.STEPS -> "${v / 1000}k"
    TargetType.DISTANCE -> if (v % 1000 == 0) "${v / 1000} km" else "%.1f km".format(v / 1000.0)
}

private fun hoursMinutes(seconds: Long): String {
    val h = seconds / 3600
    val m = (seconds % 3600) / 60
    return if (h > 0) "${h}h ${m}m" else "${m} min"
}

@Composable
private fun HistoryRow(s: WorkoutSessionEntity, today: Long, onDelete: () -> Unit) {
    val type = runCatching { WorkoutType.valueOf(s.type) }.getOrDefault(WorkoutType.WALK)
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(colorFor(type).copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center,
            ) { Text(emojiFor(type), fontSize = 22.sp) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "${WorkoutViewModel.dayLabel(s.epochDay, today)} · ${type.label}" + if (s.reachedTarget) "  ✅" else "",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                val parts = buildList {
                    add(hoursMinutes(s.activeSeconds.toLong()))
                    add(WorkoutMath.km(s.distanceM))
                    if (type == WorkoutType.WALK && s.steps > 0) add("${Units.steps(s.steps)} steps")
                    if (type == WorkoutType.CYCLE) add("%.1f km/h".format(s.avgSpeedKmh))
                    add("${s.kcal.roundToInt()} kcal")
                }
                Text(
                    parts.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Filled.Delete, contentDescription = "Delete", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

// ---- Live screen -------------------------------------------------------------------------

@Composable
private fun LiveView(state: LiveWorkoutState, onPause: () -> Unit, onResume: () -> Unit, onFinish: () -> Unit) {
    var confirmFinish by remember { mutableStateOf(false) }
    val color = if (state.reached) DoneColor else colorFor(state.type)
    val pulse = rememberPulseScale(enabled = !state.paused)

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Status line
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(10.dp)
                    .scale(if (state.paused) 1f else pulse)
                    .clip(CircleShape)
                    .background(if (state.paused) MaterialTheme.colorScheme.outline else Color(0xFFFF3B30)),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                if (state.paused) "PAUSED" else "LIVE",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.width(12.dp))
            Text(
                state.gps.label,
                style = MaterialTheme.typography.labelMedium,
                color = when (state.gps) {
                    GpsStatus.GOOD -> WalkColor
                    GpsStatus.OFF -> MaterialTheme.colorScheme.error
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }

        // Ring with the clock in the middle
        Box(Modifier.size(280.dp), contentAlignment = Alignment.Center) {
            ProgressRing(
                progress = state.progress.toFloat(),
                color = color,
                modifier = Modifier.fillMaxSize(),
                stroke = 20.dp,
            )
            if (state.progress > 1.0) {
                // Extra beyond the target: an inner lap ring.
                ProgressRing(
                    progress = (state.progress - 1.0).toFloat(),
                    color = color.copy(alpha = 0.6f),
                    modifier = Modifier.fillMaxSize().padding(28.dp),
                    stroke = 10.dp,
                )
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    WorkoutMath.clock(state.activeSeconds),
                    fontSize = 56.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (state.paused) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    targetLine(state),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    "${(state.progress * 100).roundToInt()}%",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = color,
                )
            }
        }

        Text(
            when {
                state.reached -> "🎉 Target reached! Keep going or finish."
                state.paused -> "Paused. Time and distance aren't counted until you resume."
                else -> state.secondsToGo?.let { "About ${((it + 59) / 60)} min to go" } ?: "Keep moving, the estimate is warming up…"
            },
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
        )

        // Metrics
        val tiles: List<Pair<String, String>> = if (state.type == WorkoutType.WALK) {
            listOf(
                "steps" to Units.steps(state.steps),
                "distance" to WorkoutMath.km(state.distanceM),
                "pace" to WorkoutMath.pace(state.distanceM, state.activeSeconds),
                "active kcal" to "${state.kcal.roundToInt()}",
            )
        } else {
            listOf(
                "speed now" to "%.1f km/h".format(state.currentSpeedKmh),
                "avg speed" to "%.1f km/h".format(state.avgSpeedKmh),
                "distance" to WorkoutMath.km(state.distanceM),
                "active kcal" to "${state.kcal.roundToInt()}",
            )
        }
        tiles.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { (label, value) -> StatTile(label, value, Modifier.weight(1f)) }
            }
        }
        if (state.type == WorkoutType.WALK && state.steps == 0 && state.activeSeconds > 90) {
            Text(
                "No steps yet? Allow Physical activity for StepWise in Settings. Distance still comes from GPS.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }

        // Controls
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (state.paused) {
                Button(
                    onClick = onResume,
                    modifier = Modifier.weight(1f).height(60.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = colorFor(state.type), contentColor = Color.White),
                ) { Text("▶  Resume", style = MaterialTheme.typography.titleMedium) }
            } else {
                FilledTonalButton(
                    onClick = onPause,
                    modifier = Modifier.weight(1f).height(60.dp),
                ) { Text("⏸  Pause", style = MaterialTheme.typography.titleMedium) }
            }
            OutlinedButton(
                onClick = { confirmFinish = true },
                modifier = Modifier.weight(1f).height(60.dp),
            ) { Text("■  Finish", style = MaterialTheme.typography.titleMedium) }
        }
    }

    if (confirmFinish) {
        AlertDialog(
            onDismissRequest = { confirmFinish = false },
            title = { Text("Finish ${if (state.type == WorkoutType.CYCLE) "ride" else "walk"}?") },
            text = {
                Text(
                    if (state.activeSeconds < 60) "It's under a minute, so it won't be saved."
                    else "${WorkoutMath.clock(state.activeSeconds)} · ${WorkoutMath.km(state.distanceM)} · ${(state.progress * 100).roundToInt()}% of your target will be saved."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmFinish = false
                    onFinish()
                }) { Text("Finish") }
            },
            dismissButton = { TextButton(onClick = { confirmFinish = false }) { Text("Keep going") } },
        )
    }
}

private fun targetLine(s: LiveWorkoutState): String = when (s.target) {
    TargetType.TIME -> "of ${WorkoutMath.clock(s.targetValue * 60L)}"
    TargetType.STEPS -> "${Units.steps(s.steps)} / ${Units.steps(s.targetValue)} steps"
    TargetType.DISTANCE -> "%.2f / %.1f km".format(s.distanceM / 1000, s.targetValue / 1000.0)
}

// ---- Summary -----------------------------------------------------------------------------

@Composable
private fun FinishedView(f: FinishedWorkout, onDone: () -> Unit) {
    val s = f.session
    var confettiKey by remember { mutableStateOf(if (s?.reachedTarget == true) 1 else 0) }
    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Spacer(Modifier.height(16.dp))
            Text(
                when {
                    s == null -> "⏱"
                    s.reachedTarget -> "🏆"
                    else -> "👏"
                },
                fontSize = 72.sp,
            )
            Text(
                when {
                    s == null -> "Too short to save"
                    s.reachedTarget -> "Target smashed!"
                    else -> "${f.type.label} saved"
                },
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
            )
            if (s == null) {
                Text(
                    "Workouts under a minute aren't saved. Tomorrow morning, then!",
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                val pct = (WorkoutMath.progress(
                    TargetType.valueOf(s.targetType), s.targetValue, s.activeSeconds.toLong(), s.steps, s.distanceM,
                ) * 100).roundToInt()
                Text(
                    "$pct% of ${WorkoutMath.targetText(TargetType.valueOf(s.targetType), s.targetValue)}",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val tiles = buildList {
                    add("time" to WorkoutMath.clock(s.activeSeconds.toLong()))
                    add("distance" to WorkoutMath.km(s.distanceM))
                    if (f.type == WorkoutType.WALK) add("steps" to Units.steps(s.steps))
                    add("avg speed" to "%.1f km/h".format(s.avgSpeedKmh))
                    if (f.type == WorkoutType.WALK) add("avg pace" to WorkoutMath.pace(s.distanceM, s.activeSeconds.toLong()))
                    add("active kcal" to "${s.kcal.roundToInt()}")
                }
                tiles.chunked(2).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        row.forEach { (label, value) -> StatTile(label, value, Modifier.weight(1f)) }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
            Button(onClick = onDone, modifier = Modifier.fillMaxWidth().height(56.dp)) { Text("Done") }
        }
        if (confettiKey > 0) {
            ConfettiBurst(playKey = confettiKey, modifier = Modifier.fillMaxSize(), onFinished = { confettiKey = 0 })
        }
    }
}
