@file:OptIn(ExperimentalMaterial3Api::class)

package com.stepwise.app.ui.reminders

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stepwise.app.data.settings.AppSettings
import com.stepwise.app.domain.VoiceTemplate
import com.stepwise.app.domain.WaterPlan
import com.stepwise.app.reminder.WaterReminderScheduler
import com.stepwise.app.ui.components.ScreenScaffold
import com.stepwise.app.ui.components.SectionCard
import com.stepwise.app.ui.water.Droppy
import com.stepwise.app.ui.water.DroppyMood
import kotlinx.coroutines.delay
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/**
 * Everything about reminders in one place: water schedule, the voice alarm and its message,
 * sound, and step reminders. Reached from Today, Rewards and Profile.
 */
@Composable
fun RemindersScreen(onBack: () -> Unit, vm: RemindersViewModel = hiltViewModel()) {
    val loaded by vm.settings.collectAsStateWithLifecycle()
    val s = loaded

    val notificationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    fun askNotifications() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    ScreenScaffold(
        title = "Reminders & voice",
        navigationIcon = {
            IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, contentDescription = "Back") }
        },
    ) { padding ->
        if (s == null) {
            Box(Modifier.fillMaxSize())
            return@ScreenScaffold
        }
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { WaterHeader(s, onToggle = { on -> if (on) askNotifications(); vm.updateSchedule { it.copy(waterRemindEnabled = on) } }) }
            if (s.waterRemindEnabled) {
                item { ScheduleCard(s, vm) }
                item { VoiceCard(s, vm) }
                item { SoundCard(s, vm) }
                item {
                    Button(onClick = { askNotifications(); vm.tryReminder() }, modifier = Modifier.fillMaxWidth()) {
                        Text("Try a full reminder now")
                    }
                    Text(
                        "Shows the notification, starts the widget animation and speaks your message, just like a real reminder.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
            item { StepRemindersCard(s, vm, onEnable = { askNotifications() }) }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun WaterHeader(s: AppSettings, onToggle: (Boolean) -> Unit) {
    Card(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = Color0B1B2E),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Droppy(
                mood = if (s.waterRemindEnabled) DroppyMood.HAPPY else DroppyMood.THIRSTY,
                modifier = Modifier.size(72.dp),
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Water reminders", style = MaterialTheme.typography.titleLarge, color = androidx.compose.ui.graphics.Color.White, fontWeight = FontWeight.SemiBold)
                Text(
                    WaterReminderScheduler.nextLabel(s.nextWaterReminderAt, s.waterRemindEnabled)
                        ?.let { "$it · ${s.nextWaterLabel}" }
                        ?: "Off. Droppy will stay quiet.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = androidx.compose.ui.graphics.Color(0xFFB8DDF5),
                )
            }
            Switch(checked = s.waterRemindEnabled, onCheckedChange = onToggle)
        }
    }
}

private val Color0B1B2E = androidx.compose.ui.graphics.Color(0xFF0B1B2E)

@Composable
private fun ScheduleCard(s: AppSettings, vm: RemindersViewModel) {
    SectionCard(title = "Schedule") {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = s.waterMode == "plan", onClick = { vm.updateSchedule { it.copy(waterMode = "plan") } }, label = { Text("Day plan") })
            FilterChip(selected = s.waterMode != "plan", onClick = { vm.updateSchedule { it.copy(waterMode = "interval") } }, label = { Text("Every few hours") })
        }
        Spacer(Modifier.height(8.dp))
        if (s.waterMode == "plan") {
            val wake = WaterPlan.wakeFromMinutes(s.wakeMinutes)
            Text("I wake up at", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WaterPlan.WAKE_CHOICES.forEach { t ->
                    FilterChip(
                        selected = wake == t,
                        onClick = { vm.updateSchedule { it.copy(wakeMinutes = t.hour * 60 + t.minute) } },
                        label = { Text(t.format(DateTimeFormatter.ofPattern("h:mm a"))) },
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Text("Today's plan", style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(4.dp))
            PlanTimeline(wake)
            Text(
                "About ${"%.1f".format(WaterPlan.totalMl(wake) / 1000.0)} L a day. Nothing after 8:30 pm, so you sleep through the night.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Text("Every", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(60, 90, 120).forEach { minutes ->
                    FilterChip(
                        selected = s.waterIntervalMin == minutes,
                        onClick = { vm.updateSchedule { it.copy(waterIntervalMin = minutes) } },
                        label = { Text(if (minutes % 60 == 0) "${minutes / 60} h" else "${minutes / 60} h ${minutes % 60} m") },
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text("Between", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(7 to 21, 8 to 21, 9 to 22).forEach { (start, end) ->
                    FilterChip(
                        selected = s.waterStartHour == start && s.waterEndHour == end,
                        onClick = { vm.updateSchedule { it.copy(waterStartHour = start, waterEndHour = end) } },
                        label = { Text("$start:00–$end:00") },
                    )
                }
            }
        }
    }
}

/** Today's slots as a timeline: past ones faded, the next one highlighted. */
@Composable
private fun PlanTimeline(wake: LocalTime) {
    val now = LocalTime.now()
    val fmt = DateTimeFormatter.ofPattern("h:mm a")
    val slots = WaterPlan.slots(wake)
    val nextIndex = slots.indexOfFirst { it.time.isAfter(now) }
    Column {
        slots.forEachIndexed { i, slot ->
            val past = !slot.time.isAfter(now)
            val next = i == nextIndex
            val color = when {
                next -> MaterialTheme.colorScheme.primary
                past -> MaterialTheme.colorScheme.outline
                else -> MaterialTheme.colorScheme.onSurface
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(if (next) 12.dp else 8.dp)
                        .background(color, CircleShape)
                )
                Spacer(Modifier.width(10.dp))
                Text(slot.time.format(fmt), style = MaterialTheme.typography.bodyMedium, color = color, modifier = Modifier.width(76.dp))
                Text(
                    "${slot.label} · ${slot.amountText}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = color,
                    fontWeight = if (next) FontWeight.SemiBold else null,
                    modifier = Modifier.weight(1f),
                )
                if (next) Text("Next", style = MaterialTheme.typography.labelMedium, color = color)
            }
        }
    }
}

@Composable
private fun VoiceCard(s: AppSettings, vm: RemindersViewModel) {
    var rate by remember { mutableFloatStateOf(s.voiceRate) }
    var pitch by remember { mutableFloatStateOf(s.voicePitch) }
    var quiet by remember { mutableStateOf(!vm.canSpeakNow()) }
    LifecycleResumeEffect(Unit) {
        quiet = !vm.canSpeakNow()
        onPauseOrDispose { }
    }

    SectionCard(title = "Voice alarm") {
        SettingSwitch(
            "Speak the reminder out loud",
            "Droppy reads your message at media volume, so your normal volume buttons set how loud it is. Press any button, pick up the phone or tap the reminder and it stops at once.",
            s.waterVoice,
        ) { on -> vm.update { it.copy(waterVoice = on) } }

        if (s.waterVoice) {
            if (quiet) {
                Text(
                    "Your phone is on silent, vibrate or Do Not Disturb right now, so the voice will stay quiet until that's off.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Spacer(Modifier.height(8.dp))
            MessageEditor(
                title = "When it's time to drink",
                saved = s.voiceReminderText,
                sample = VoiceTemplate.SAMPLE_REMINDER,
                preview = { vm.preview(it, nag = false) },
                onSave = { vm.saveReminderText(it) },
                onPlay = { vm.play(it, nag = false, rate = rate, pitch = pitch) },
            )
            Spacer(Modifier.height(12.dp))
            MessageEditor(
                title = "When you skip",
                saved = s.voiceNagText,
                sample = VoiceTemplate.SAMPLE_NAG,
                preview = { vm.preview(it, nag = true) },
                onSave = { vm.saveNagText(it) },
                onPlay = { vm.play(it, nag = true, rate = rate, pitch = pitch) },
            )
            Spacer(Modifier.height(12.dp))
            Text("Speed  ${"%.2f".format(rate)}×", style = MaterialTheme.typography.labelLarge)
            Slider(
                value = rate,
                onValueChange = { rate = it },
                valueRange = 0.6f..1.4f,
                onValueChangeFinished = { vm.update { it.copy(voiceRate = rate) } },
            )
            Text("Pitch  ${"%.2f".format(pitch)}  (higher sounds more like Droppy)", style = MaterialTheme.typography.labelLarge)
            Slider(
                value = pitch,
                onValueChange = { pitch = it },
                valueRange = 0.6f..1.6f,
                onValueChangeFinished = { vm.update { it.copy(voicePitch = pitch) } },
            )
        }
    }
}

/**
 * A text editor for one voice message. Tap a chip to insert {name}, {amount}… at the cursor.
 * Saves automatically a moment after you stop typing. Empty = Droppy's own rotating lines.
 */
@Composable
private fun MessageEditor(
    title: String,
    saved: String,
    sample: String,
    preview: (String) -> String,
    onSave: (String) -> Unit,
    onPlay: (String) -> Unit,
) {
    var value by remember { mutableStateOf(TextFieldValue(saved, TextRange(saved.length))) }
    LaunchedEffect(value.text) {
        if (value.text != saved) {
            delay(600)
            onSave(value.text)
        }
    }

    fun insert(token: String) {
        val sel = value.selection
        val text = value.text.replaceRange(sel.min, sel.max, token)
        if (text.length <= VoiceTemplate.MAX_LENGTH) {
            value = TextFieldValue(text, TextRange(sel.min + token.length))
        }
    }

    Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
    Spacer(Modifier.height(4.dp))
    OutlinedTextField(
        value = value,
        onValueChange = { if (it.text.length <= VoiceTemplate.MAX_LENGTH) value = it },
        modifier = Modifier.fillMaxWidth(),
        minLines = 3,
        placeholder = { Text("Leave empty for Droppy's funny rotating lines, or type your own message.") },
        supportingText = { Text("${value.text.length}/${VoiceTemplate.MAX_LENGTH}") },
    )
    Row(
        Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        VoiceTemplate.TOKENS.forEach { t ->
            AssistChip(onClick = { insert(t.token) }, label = { Text(t.token) })
        }
    }
    Spacer(Modifier.height(6.dp))
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(Modifier.padding(12.dp)) {
            Text("Droppy will say", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("“${preview(value.text)}”", style = MaterialTheme.typography.bodyMedium, fontStyle = FontStyle.Italic)
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        FilledTonalButton(onClick = { onPlay(value.text) }) {
            Icon(Icons.Filled.PlayArrow, contentDescription = null)
            Spacer(Modifier.width(4.dp))
            Text("Play")
        }
        TextButton(onClick = { value = TextFieldValue(sample, TextRange(sample.length)) }) { Text("Use sample") }
        if (value.text.isNotEmpty()) {
            TextButton(onClick = { value = TextFieldValue("") }) { Text("Clear") }
        }
    }
}

@Composable
private fun SoundCard(s: AppSettings, vm: RemindersViewModel) {
    val context = LocalContext.current
    var exactAllowed by remember { mutableStateOf(WaterReminderScheduler.canUseExactAlarms(context)) }
    LifecycleResumeEffect(Unit) {
        exactAllowed = WaterReminderScheduler.canUseExactAlarms(context)
        onPauseOrDispose { }
    }
    SectionCard(title = "Sound and timing") {
        SettingSwitch(
            "Use alarm tone",
            "Your alarm sound plus stronger vibration, played at notification volume. Off uses the normal notification sound.",
            s.waterAlarmSound,
        ) { on -> vm.update { it.copy(waterAlarmSound = on) } }
        if (exactAllowed) {
            Text("Exact alarms are allowed, so reminders arrive on the minute.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        } else {
            Text(
                "Reminders may arrive a few minutes late until you allow exact alarms.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(onClick = {
                WaterReminderScheduler.exactAlarmSettingsIntent(context)?.let { runCatching { context.startActivity(it) } }
            }) { Text("Allow exact alarms") }
        }
    }
}

@Composable
private fun StepRemindersCard(s: AppSettings, vm: RemindersViewModel, onEnable: () -> Unit) {
    SectionCard(title = "Step reminders") {
        SettingSwitch("Close to goal", "Evening nudge when you're 70–95% there", s.remindGoal) { on ->
            if (on) onEnable()
            vm.update { it.copy(remindGoal = on) }
        }
        SettingSwitch("Streak at risk", "After 8 pm if a 3+ day streak is in danger", s.remindStreak) { on ->
            if (on) onEnable()
            vm.update { it.copy(remindStreak = on) }
        }
        SettingSwitch("Move reminder", "After an hour with almost no steps", s.remindSedentary) { on ->
            if (on) onEnable()
            vm.update { it.copy(remindSedentary = on) }
        }
        Spacer(Modifier.height(6.dp))
        Text("Active hours", style = MaterialTheme.typography.labelLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(7 to 21, 8 to 21, 9 to 22).forEach { (start, end) ->
                FilterChip(
                    selected = s.activeStartHour == start && s.activeEndHour == end,
                    onClick = { vm.update { it.copy(activeStartHour = start, activeEndHour = end) } },
                    label = { Text("$start:00–$end:00") },
                )
            }
        }
        Text(
            "At most 3 step reminders a day, never during Do Not Disturb.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SettingSwitch(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(8.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
