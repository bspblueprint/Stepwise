package com.stepwise.app.ui.dashboard

import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.PermissionController
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stepwise.app.data.health.HcStatus
import com.stepwise.app.data.health.HealthConnectManager
import com.stepwise.app.data.sensor.SensorPrefs
import com.stepwise.app.domain.Units
import com.stepwise.app.domain.WaterProgress
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import com.stepwise.app.ui.workout.WorkoutShortcutCard
import com.stepwise.app.ui.components.ActivityRings
import com.stepwise.app.ui.components.AnimatedNumber
import com.stepwise.app.ui.components.BarChart
import com.stepwise.app.ui.components.ConfettiBurst
import com.stepwise.app.ui.components.FloatingDelta
import com.stepwise.app.ui.components.NumberInputDialog
import com.stepwise.app.ui.components.RingColors
import com.stepwise.app.ui.components.RingSpec
import com.stepwise.app.ui.components.ScreenScaffold
import com.stepwise.app.ui.components.SectionCard
import com.stepwise.app.ui.components.StatTile
import com.stepwise.app.ui.components.SyncIcon
import com.stepwise.app.ui.components.WaterGlass
import com.stepwise.app.ui.components.rememberPulseScale
import com.stepwise.app.ui.water.Droppy
import com.stepwise.app.ui.water.DroppyLines
import kotlinx.coroutines.launch

private enum class DashDialog { FOOD, WEIGHT, WATER }

@Composable
fun DashboardScreen(
    onOpenReminders: () -> Unit = {},
    onOpenWorkout: () -> Unit = {},
    vm: DashboardViewModel = hiltViewModel(),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var dialog by remember { mutableStateOf<DashDialog?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current

    fun confirmLogged(message: String) {
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            val result = snackbar.showSnackbar(message, actionLabel = "Undo", duration = SnackbarDuration.Short)
            if (result == SnackbarResult.ActionPerformed) vm.undoWater()
        }
    }

    fun logWater(ml: Int) {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        vm.addWater(ml)
        confirmLogged("+$ml ml logged")
    }

    val hcLauncher = rememberLauncherForActivityResult(
        PermissionController.createRequestPermissionResultContract()
    ) { vm.refresh() }
    val activityLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> if (granted) vm.enableSensor() }
    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { vm.enableWaterReminder() }

    LifecycleResumeEffect(Unit) {
        vm.refresh()
        onPauseOrDispose { }
    }

    val title = if (state.userName.isNotBlank()) "Hi ${state.userName}" else state.dateLabel.ifEmpty { "Today" }

    ScreenScaffold(
        title = title,
        actions = {
            IconButton(onClick = { vm.refresh() }) { SyncIcon(spinning = state.syncing) }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                Text(
                    listOfNotNull(state.dateLabel.ifEmpty { null }, if (state.syncing) "Syncing…" else state.lastSyncLabel)
                        .joinToString(" · "),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (state.hcStatus == HcStatus.AVAILABLE && !state.hcConnected) {
                item {
                    InfoCard(
                        title = "Connect Health Connect",
                        text = "Bring in steps from your phone, watch and other apps, with no double counting. Data stays on this phone.",
                        action = "Connect",
                        onAction = { hcLauncher.launch(vm.hcPermissions) },
                    )
                }
            }
            if (state.hcStatus == HcStatus.NEEDS_UPDATE) {
                item {
                    InfoCard(
                        title = "Update Health Connect",
                        text = "Health Connect needs an update before StepWise can read your steps.",
                        action = "Open Play Store",
                        onAction = { startSafely(context, HealthConnectManager(context).installIntent()) },
                    )
                }
            }
            if (state.showSensorSuggestion) {
                item {
                    InfoCard(
                        title = "Count steps with this phone",
                        text = "No phone steps are coming from Health Connect. Turn on StepWise's own low-power step counter as a backup.",
                        action = "Turn on",
                        onAction = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && !SensorPrefs.hasActivityPermission(context)) {
                                activityLauncher.launch(Manifest.permission.ACTIVITY_RECOGNITION)
                            } else {
                                vm.enableSensor()
                            }
                        },
                    )
                }
            }
            item { WorkoutShortcutCard(onOpen = onOpenWorkout) }
            item { RingsCard(state, onCelebrated = { vm.markCelebrated() }) }
            item { StatRow(state) }
            item { MotivationBanner(state.banner) }
            item {
                WaterCard(
                    state = state,
                    onDrank = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        vm.drankFromReminder()
                        confirmLogged("Logged. Droppy says thanks!")
                    },
                    onSkip = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        vm.skipReminder()
                    },
                    onAdd = { logWater(it) },
                    onOpenReminders = onOpenReminders,
                    onCustom = { dialog = DashDialog.WATER },
                    onEnableReminder = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            vm.enableWaterReminder()
                        }
                    },
                )
            }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = { dialog = DashDialog.FOOD }, modifier = Modifier.weight(1f)) { Text("+ Food") }
                    FilledTonalButton(onClick = { dialog = DashDialog.WEIGHT }, modifier = Modifier.weight(1f)) { Text("+ Weight") }
                }
            }
            item { HourlyCard(state.hourly) }
            item { CaloriesCard(state, onUndoFood = { vm.undoFood() }) }
            item { WeightCard(state, onLog = { dialog = DashDialog.WEIGHT }) }
        }
    }

    when (dialog) {
        DashDialog.FOOD -> NumberInputDialog(
            title = "Log food",
            label = "Calories (kcal)",
            presets = listOf("100" to 100.0, "250" to 250.0, "500" to 500.0),
            onConfirm = { vm.logFood(it.toInt()); dialog = null },
            onDismiss = { dialog = null },
        )
        DashDialog.WEIGHT -> NumberInputDialog(
            title = "Log weight",
            label = "Weight (${Units.weightUnit(state.metric)})",
            initial = state.weightKg?.let { "%.1f".format(Units.fromKg(it, state.metric)) } ?: "",
            onConfirm = { vm.logWeight(it, state.metric); dialog = null },
            onDismiss = { dialog = null },
        )
        DashDialog.WATER -> NumberInputDialog(
            title = "Log water",
            label = "Amount (ml)",
            presets = listOf("250 ml" to 250.0, "500 ml" to 500.0, "750 ml" to 750.0),
            onConfirm = { logWater(it.toInt()); dialog = null },
            onDismiss = { dialog = null },
        )
        null -> Unit
    }
}

private fun startSafely(context: Context, intent: Intent) {
    try {
        context.startActivity(intent)
    } catch (e: Exception) {
        // No app can handle it (for example, no Play Store on the device).
    }
}

@Composable
private fun InfoCard(title: String, text: String, action: String, onAction: () -> Unit) {
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSecondaryContainer)
            Spacer(Modifier.height(4.dp))
            Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
            Spacer(Modifier.height(8.dp))
            Button(onClick = onAction) { Text(action) }
        }
    }
}

private fun ratio(value: Int, goal: Int): Float = if (goal <= 0) 0f else value.toFloat() / goal

/** iPhone-style rings on a dark card: steps (red), active calories (green), water (blue). */
@Composable
private fun RingsCard(state: DashboardUiState, onCelebrated: () -> Unit) {
    var confettiKey by remember { mutableIntStateOf(0) }
    LaunchedEffect(state.celebrate) {
        if (state.celebrate) {
            confettiKey++
            onCelebrated()
        }
    }
    val pulse = rememberPulseScale(state.goalReached)
    val description = "${state.steps} of ${state.stepGoal} steps, ${state.activeKcal} of ${state.activeKcalGoal} active calories, " +
        "${state.waterMl} of ${state.waterGoalMl} millilitres of water"

    Card(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = RingColors.Background),
    ) {
        Box {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(20.dp)
                    .semantics(mergeDescendants = true) { contentDescription = description },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(168.dp)
                        .graphicsLayer {
                            scaleX = pulse
                            scaleY = pulse
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    ActivityRings(
                        rings = listOf(
                            RingSpec(ratio(state.steps, state.stepGoal), RingColors.StepsStart, RingColors.StepsEnd),
                            RingSpec(ratio(state.activeKcal, state.activeKcalGoal), RingColors.ActiveStart, RingColors.ActiveEnd),
                            RingSpec(ratio(state.waterMl, state.waterGoalMl), RingColors.WaterStart, RingColors.WaterEnd),
                        ),
                        modifier = Modifier.fillMaxSize(),
                        ringWidth = 20.dp,
                    )
                }
                Spacer(Modifier.width(20.dp))
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    RingStat("Steps", RingColors.StepsEnd) {
                        AnimatedNumber(
                            value = state.steps,
                            format = { Units.steps(it) },
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            "/${Units.steps(state.stepGoal)}",
                            style = MaterialTheme.typography.titleSmall,
                            color = RingColors.StepsEnd,
                        )
                    }
                    RingStat("Active", RingColors.ActiveEnd) {
                        AnimatedNumber(
                            value = state.activeKcal,
                            format = { it.toString() },
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                        Text("/${state.activeKcalGoal} kcal", style = MaterialTheme.typography.titleSmall, color = RingColors.ActiveEnd)
                    }
                    RingStat("Water", RingColors.WaterEnd) {
                        Text(
                            Units.water(state.waterMl, state.metric),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                        )
                        Text(
                            "/${Units.water(state.waterGoalMl, state.metric)}",
                            style = MaterialTheme.typography.titleSmall,
                            color = RingColors.WaterEnd,
                        )
                    }
                    AnimatedVisibility(
                        visible = state.goalReached,
                        enter = scaleIn(spring(dampingRatio = Spring.DampingRatioMediumBouncy)) + fadeIn(),
                    ) {
                        Text(
                            "Step goal reached!",
                            modifier = Modifier
                                .background(RingColors.StepsStart, RoundedCornerShape(50))
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                            color = Color.White,
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }
            ConfettiBurst(playKey = confettiKey, modifier = Modifier.matchParentSize())
        }
    }
}

@Composable
private fun RingStat(label: String, color: Color, value: @Composable () -> Unit) {
    Column {
        Text(label.uppercase(), style = MaterialTheme.typography.labelMedium, color = color, fontWeight = FontWeight.SemiBold)
        Row(verticalAlignment = Alignment.Bottom) {
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.material3.LocalContentColor provides Color.White,
            ) { value() }
        }
    }
}

@Composable
private fun StatRow(state: DashboardUiState) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        StatTile("Distance", Units.distance(state.distanceM, state.metric), Modifier.weight(1f))
        StatTile("Active (est.)", "${state.activeMinutes} min", Modifier.weight(1f))
        StatTile("Goal streak", "${state.streak} days", Modifier.weight(1f))
    }
}

@Composable
private fun MotivationBanner(text: String) {
    if (text.isBlank()) return
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Text(
            text,
            modifier = Modifier.padding(16.dp),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
        )
    }
}

/** Water card: a filling glass, Droppy the mascot with a speech bubble, and quick-add buttons. */
@Composable
private fun WaterCard(
    state: DashboardUiState,
    onDrank: () -> Unit,
    onSkip: () -> Unit,
    onAdd: (Int) -> Unit,
    onOpenReminders: () -> Unit,
    onCustom: () -> Unit,
    onEnableReminder: () -> Unit,
) {
    var lastWater by remember { mutableStateOf<Int?>(null) }
    var delta by remember { mutableIntStateOf(0) }
    var trigger by remember { mutableIntStateOf(0) }
    LaunchedEffect(state.waterMl, state.loading) {
        if (state.loading) return@LaunchedEffect
        val previous = lastWater
        if (previous != null && state.waterMl > previous) {
            delta = state.waterMl - previous
            trigger++
        }
        lastWater = state.waterMl
    }
    val seed = remember(state.waterMood) { (System.currentTimeMillis() / 60_000).toInt() }

    SectionCard(title = "Water") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(contentAlignment = Alignment.TopCenter) {
                WaterGlass(
                    progress = ratio(state.waterMl, state.waterGoalMl),
                    modifier = Modifier.size(width = 60.dp, height = 82.dp),
                )
                FloatingDelta(text = "+$delta ml", trigger = trigger)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "${Units.water(state.waterMl, state.metric)} of ${Units.water(state.waterGoalMl, state.metric)}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(4.dp))
                val line = when {
                    state.waterPending -> "${state.pendingWaterLabel.ifBlank { "Water time" }}! Did you drink ${state.pendingWaterMl} ml?"
                    state.waterSkipLevel == 1 -> "You skipped! I'm getting dizzy…"
                    state.waterSkipLevel == 2 -> "Two skips. I'm turning into a raisin!"
                    state.waterSkipLevel >= 3 -> "Desert mode. I'm melting! Please drink!"
                    else -> DroppyLines.line(state.waterMood, seed)
                }
                Text(
                    "“$line”",
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (state.waterPending || state.waterSkipLevel > 0) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
            Droppy(mood = state.waterMood, jumpKey = trigger, modifier = Modifier.size(88.dp))
        }
        Spacer(Modifier.height(12.dp))
        WaterPlanBar(consumed = state.waterMl, planned = state.plannedByNowMl, goal = state.waterGoalMl)
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                "Drunk ${Units.water(state.waterMl, state.metric)} · Planned by now ${Units.water(state.plannedByNowMl, state.metric)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val behind = WaterProgress.isBehind(state.waterMl, state.plannedByNowMl)
            Text(
                WaterProgress.status(state.waterMl, state.plannedByNowMl, state.waterGoalMl, state.metric),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (behind) RingColors.StepsStart else RingColors.ActiveStart,
            )
        }
        Spacer(Modifier.height(12.dp))
        if (state.waterPending) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onDrank, modifier = Modifier.weight(1f)) { Text("Drank it ✓") }
                OutlinedButton(onClick = onSkip, modifier = Modifier.weight(1f)) { Text("Skip") }
            }
            Spacer(Modifier.height(8.dp))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { onAdd(250) }, modifier = Modifier.weight(1f)) { Text("+250 ml") }
            Button(onClick = { onAdd(500) }, modifier = Modifier.weight(1f)) { Text("+500 ml") }
            OutlinedButton(onClick = onCustom, modifier = Modifier.weight(1f)) { Text("Other") }
        }
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (state.waterReminderOn) {
                Text(
                    state.waterReminderLabel ?: "Water reminders are on",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onOpenReminders) { Text("Settings") }
            } else {
                TextButton(onClick = onEnableReminder) { Text("Remind me to drink water") }
            }
        }
    }
}

/** Drunk so far (bright), planned by now (soft, behind it) and a tick at the planned point. */
@Composable
private fun WaterPlanBar(consumed: Int, planned: Int, goal: Int) {
    val consumedAnim by animateFloatAsState(
        targetValue = if (goal > 0) (consumed.toFloat() / goal).coerceIn(0f, 1f) else 0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "waterBar",
    )
    val plannedFraction = if (goal > 0) (planned.toFloat() / goal).coerceIn(0f, 1f) else 0f
    val track = MaterialTheme.colorScheme.surfaceVariant
    val tick = MaterialTheme.colorScheme.onSurface
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(12.dp),
    ) {
        val r = CornerRadius(size.height / 2f, size.height / 2f)
        drawRoundRect(track, cornerRadius = r)
        if (plannedFraction > 0f) {
            drawRoundRect(
                RingColors.WaterStart.copy(alpha = 0.3f),
                size = Size(size.width * plannedFraction, size.height),
                cornerRadius = r,
            )
        }
        if (consumedAnim > 0f) {
            drawRoundRect(
                Brush.horizontalGradient(listOf(RingColors.WaterStart, RingColors.WaterEnd)),
                size = Size((size.width * consumedAnim).coerceAtLeast(size.height), size.height),
                cornerRadius = r,
            )
        }
        if (plannedFraction in 0.01f..0.99f) {
            val x = size.width * plannedFraction
            drawLine(tick, Offset(x, 1.dp.toPx()), Offset(x, size.height - 1.dp.toPx()), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
        }
    }
}

@Composable
private fun HourlyCard(hourly: List<Int>) {
    SectionCard(title = "Today by hour") {
        val labels = List(24) { h -> if (h % 6 == 0 || h == 23) "$h:00" else "" }
        BarChart(
            values = hourly.map { it.toFloat() },
            labels = labels,
            height = 120.dp,
            barColor = RingColors.StepsStart,
        )
    }
}

@Composable
private fun CaloriesCard(state: DashboardUiState, onUndoFood: () -> Unit) {
    SectionCard(title = "Calories today") {
        CalorieLine("Baseline burn (BMR × 1.2)", "${state.baselineBurn} kcal")
        CalorieLine("Active from walking", "+ ${state.activeKcal} kcal")
        CalorieLine("Eaten", state.intakeKcal?.let { "− $it kcal" } ?: "not logged")
        Spacer(Modifier.height(6.dp))
        CalorieLine("Deficit", state.deficit?.let { "$it of ${state.deficitGoal} kcal" } ?: "log food to see it", bold = true)
        Spacer(Modifier.height(6.dp))
        Text(
            "Suggested intake: about ${state.intakeTarget} kcal for a ${state.deficitGoal} kcal deficit. Estimates only, not medical advice.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (state.intakeKcal != null) {
            TextButton(onClick = onUndoFood) { Text("Undo last food entry") }
        }
    }
}

@Composable
private fun CalorieLine(label: String, value: String, bold: Boolean = false) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, fontWeight = if (bold) FontWeight.SemiBold else null)
        Spacer(Modifier.width(8.dp))
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = if (bold) FontWeight.SemiBold else null)
    }
}

@Composable
private fun WeightCard(state: DashboardUiState, onLog: () -> Unit) {
    SectionCard(title = "Weight trend") {
        if (state.weightLabel == null) {
            Text("No weigh-ins yet. Log one to start your trend line.", style = MaterialTheme.typography.bodyMedium)
        } else {
            Text(state.weightLabel, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
            Text(
                state.weightChangeLabel ?: "7-day average appears after 3 weigh-ins",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TextButton(onClick = onLog) { Text("Log weight") }
    }
}
