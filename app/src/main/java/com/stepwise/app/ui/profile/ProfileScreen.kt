@file:OptIn(ExperimentalMaterial3Api::class)

package com.stepwise.app.ui.profile

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.PermissionController
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.rememberCoroutineScope
import androidx.fragment.app.FragmentActivity
import com.stepwise.app.PrivacyPolicyContent
import com.stepwise.app.security.AppLock
import com.stepwise.app.security.AppRestart
import kotlinx.coroutines.launch
import com.stepwise.app.data.db.UserProfileEntity
import com.stepwise.app.data.health.HcStatus
import com.stepwise.app.data.health.HealthConnectManager
import com.stepwise.app.data.sensor.SensorPrefs
import com.stepwise.app.domain.CalorieEngine
import com.stepwise.app.domain.Sex
import com.stepwise.app.domain.Units
import com.stepwise.app.ui.components.NumberInputDialog
import com.stepwise.app.ui.components.ScreenScaffold
import com.stepwise.app.ui.components.SectionCard
import java.time.LocalDate

private enum class ProfileDialog { EDIT, STEP_GOAL, WATER_GOAL, DELETE, DELETE_USER, PRIVACY }

@Composable
fun ProfileScreen(onOpenReminders: () -> Unit = {}, vm: ProfileViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val account by vm.account.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val activity = context as? FragmentActivity
    val scope = rememberCoroutineScope()
    var lockError by remember { mutableStateOf<String?>(null) }
    var dialog by remember { mutableStateOf<ProfileDialog?>(null) }
    val s = state.settings

    val hcLauncher = rememberLauncherForActivityResult(
        PermissionController.createRequestPermissionResultContract()
    ) { vm.refreshDevice() }
    val activityLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> if (granted) vm.setSensor(true) }
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri -> if (uri != null) vm.export(uri) }

    LifecycleResumeEffect(Unit) {
        vm.refreshDevice()
        onPauseOrDispose { }
    }

    ScreenScaffold(title = "Profile") { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                SectionCard(title = "Account") {
                    val a = account
                    if (a != null) {
                        InfoRow("Name", a.name)
                    }
                    if (AppLock.isAvailable(context)) {
                        SwitchRow(
                            "Lock with fingerprint or pattern",
                            "Asks for your fingerprint, face, pattern or PIN when StepWise opens",
                            a?.lockEnabled == true,
                        ) { on ->
                            lockError = null
                            if (activity != null) {
                                AppLock.authenticate(
                                    activity,
                                    title = if (on) "Turn on app lock" else "Turn off app lock",
                                    subtitle = "Confirm it's you",
                                    onSuccess = { vm.setLock(on) },
                                    onFailure = { lockError = it },
                                )
                            }
                        }
                    } else {
                        Text(
                            "Set up a fingerprint or screen lock in your phone's settings to lock StepWise.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    lockError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                    Row {
                        TextButton(onClick = {
                            vm.signOut()
                            activity?.let { AppRestart.restart(it) }
                        }) { Text("Switch user / sign out") }
                    }
                    TextButton(onClick = { dialog = ProfileDialog.DELETE_USER }) {
                        Text("Delete this user", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
            item {
                SectionCard(title = "You") {
                    val p = state.profile
                    if (p != null) {
                        val age = LocalDate.now().year - p.birthYear
                        InfoRow("Age", "$age")
                        InfoRow("Height", heightLabel(p.heightCm, s.metric))
                        state.currentWeightKg?.let { InfoRow("Current weight", Units.weight(it, s.metric)) }
                        InfoRow("Goal weight", Units.weight(p.goalWeightKg, s.metric))
                        InfoRow("Pace", Units.pace(p.weeklyLossKg, s.metric))
                    }
                    state.plan?.let { plan ->
                        Spacer(Modifier.height(8.dp))
                        InfoRow("BMR", "${plan.bmr} kcal")
                        InfoRow("Daily deficit goal", "${plan.deficitGoal} kcal")
                        InfoRow("Suggested intake", "${plan.intakeTarget} kcal")
                        plan.weeksToGoal?.let { InfoRow("Estimated time to goal", "$it weeks") }
                    }
                    TextButton(onClick = { dialog = ProfileDialog.EDIT }) { Text("Edit profile") }
                }
            }
            item {
                SectionCard(title = "Reminders & voice") {
                    Text(
                        "Water day plan, voice alarm message, alarm tone and step reminders",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TextButton(onClick = onOpenReminders) { Text("Open reminder settings") }
                }
            }
            item {
                SectionCard(title = "Goals") {
                    InfoRow("Daily steps", "${Units.steps(s.stepGoal)}${if (s.autoStepGoal) " (adapts weekly)" else ""}")
                    InfoRow("Water", Units.water(s.waterGoalMl, s.metric))
                    Row {
                        TextButton(onClick = { dialog = ProfileDialog.STEP_GOAL }) { Text("Change step goal") }
                        TextButton(onClick = { dialog = ProfileDialog.WATER_GOAL }) { Text("Change water goal") }
                    }
                    SwitchRow("Adaptive step goal", "Adjusts every Monday from your last 7 days", s.autoStepGoal) {
                        vm.setStepGoal(s.stepGoal, it)
                    }
                }
            }
            item {
                SectionCard(title = "Units and appearance") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = s.metric, onClick = { vm.setMetric(true) }, label = { Text("kg · km") })
                        FilterChip(selected = !s.metric, onClick = { vm.setMetric(false) }, label = { Text("lb · mi") })
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("system" to "System", "light" to "Light", "dark" to "Dark").forEach { (mode, label) ->
                            FilterChip(selected = s.themeMode == mode, onClick = { vm.setTheme(mode) }, label = { Text(label) })
                        }
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        SwitchRow("Dynamic color", "Match your wallpaper colours", s.dynamicColor) { vm.setDynamicColor(it) }
                    }
                }
            }
            item {
                SectionCard(title = "Connected data") {
                    val hcText = when (state.hcStatus) {
                        HcStatus.AVAILABLE -> if (state.hcConnected) "Connected" else "Not connected"
                        HcStatus.NEEDS_UPDATE -> "Needs an update"
                        HcStatus.NOT_SUPPORTED -> "Not available on this phone"
                    }
                    InfoRow("Health Connect", hcText)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        when (state.hcStatus) {
                            HcStatus.AVAILABLE -> {
                                if (!state.hcConnected) {
                                    Button(onClick = { hcLauncher.launch(vm.hcPermissions) }) { Text("Connect") }
                                }
                                OutlinedButton(onClick = {
                                    runCatching { context.startActivity(HealthConnectManager(context).settingsIntent()) }
                                }) { Text("Manage") }
                            }
                            HcStatus.NEEDS_UPDATE -> Button(onClick = {
                                runCatching { context.startActivity(HealthConnectManager(context).installIntent()) }
                            }) { Text("Update") }
                            HcStatus.NOT_SUPPORTED -> Unit
                        }
                    }
                    Text(
                        "If your steps look wrong, set the phone or your watch as the top source for Steps in Health Connect's data-source priority.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (state.hasStepSensor) {
                        Spacer(Modifier.height(8.dp))
                        SwitchRow(
                            "Phone step counter (backup)",
                            "Use only if Health Connect has no phone steps. Shows a small notification while running.",
                            state.sensorEnabled,
                        ) { on ->
                            if (on && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && !SensorPrefs.hasActivityPermission(context)) {
                                activityLauncher.launch(Manifest.permission.ACTIVITY_RECOGNITION)
                            } else {
                                vm.setSensor(on)
                            }
                        }
                    }
                }
            }
            item {
                SectionCard(title = "Privacy and data") {
                    Text(
                        "All data stays on this phone. No account, no ads, nothing shared.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TextButton(onClick = { exportLauncher.launch("stepwise-export.csv") }) { Text("Export data (CSV)") }
                    TextButton(onClick = { dialog = ProfileDialog.PRIVACY }) { Text("Privacy policy") }
                    TextButton(onClick = { dialog = ProfileDialog.DELETE }) {
                        Text("Clear my data", color = MaterialTheme.colorScheme.error)
                    }
                    state.message?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                }
            }
            item {
                Text(
                    "Calorie numbers are estimates for general wellness, not medical advice.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 24.dp),
                )
            }
        }
    }

    state.message?.let {
        LaunchedEffect(it) {
            kotlinx.coroutines.delay(4_000)
            vm.clearMessage()
        }
    }

    when (dialog) {
        ProfileDialog.EDIT -> state.profile?.let { p ->
            EditProfileDialog(
                profile = p,
                metric = s.metric,
                onSave = { birthYear, sex, heightCm, goalKg, pace, stride ->
                    vm.saveProfile(birthYear, sex, heightCm, goalKg, pace, stride)
                    dialog = null
                },
                onDismiss = { dialog = null },
            )
        }
        ProfileDialog.STEP_GOAL -> NumberInputDialog(
            title = "Daily step goal",
            label = "Steps",
            initial = s.stepGoal.toString(),
            presets = listOf("6k" to 6_000.0, "8k" to 8_000.0, "10k" to 10_000.0),
            onConfirm = { vm.setStepGoal(it.toInt(), auto = false); dialog = null },
            onDismiss = { dialog = null },
        )
        ProfileDialog.WATER_GOAL -> NumberInputDialog(
            title = "Daily water goal",
            label = "Millilitres",
            initial = s.waterGoalMl.toString(),
            presets = listOf("2 L" to 2_000.0, "2.5 L" to 2_500.0, "3 L" to 3_000.0),
            onConfirm = { vm.setWaterGoal(it.toInt()); dialog = null },
            onDismiss = { dialog = null },
        )
        ProfileDialog.DELETE -> AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text("Clear your data?") },
            text = { Text("This removes your profile, steps, weights, food and water logs from this phone, and you'll go through setup again. Other users and Health Connect data are not touched. This can't be undone.") },
            confirmButton = {
                TextButton(onClick = { vm.deleteAll(); dialog = null }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { dialog = null }) { Text("Cancel") } },
        )
        ProfileDialog.DELETE_USER -> AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text("Delete ${account?.name ?: "this user"}?") },
            text = { Text("This deletes the account and all of its steps, water, food and weight logs from this phone. Other users are kept. This can't be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    dialog = null
                    scope.launch {
                        vm.deleteThisUser()
                        activity?.let { AppRestart.restart(it) }
                    }
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { dialog = null }) { Text("Cancel") } },
        )
        ProfileDialog.PRIVACY -> AlertDialog(
            onDismissRequest = { dialog = null },
            confirmButton = { TextButton(onClick = { dialog = null }) { Text("Close") } },
            text = {
                Column(Modifier.height(420.dp)) { PrivacyPolicyContent(onClose = null) }
            },
        )
        null -> Unit
    }
}

private fun heightLabel(cm: Double, metric: Boolean): String = if (metric) {
    "${cm.toInt()} cm"
} else {
    val (ft, inch) = Units.cmToFeetInches(cm)
    "$ft ft $inch in"
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun SwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun EditProfileDialog(
    profile: UserProfileEntity,
    metric: Boolean,
    onSave: (birthYear: Int, sex: Sex, heightCm: Double, goalKg: Double, pace: Double, strideCm: Double?) -> Unit,
    onDismiss: () -> Unit,
) {
    var birthYear by remember { mutableStateOf(profile.birthYear.toString()) }
    var sex by remember { mutableStateOf(profile.sex) }
    var height by remember { mutableStateOf(profile.heightCm.toInt().toString()) }
    var goal by remember { mutableStateOf("%.1f".format(Units.fromKg(profile.goalWeightKg, metric))) }
    var pace by remember { mutableStateOf(profile.weeklyLossKg) }
    var stride by remember { mutableStateOf(profile.strideCmOverride?.toInt()?.toString() ?: "") }

    val heightCm = height.toDoubleOrNull()
    val goalKg = goal.toDoubleOrNull()?.let { Units.toKg(it, metric) }
    val year = birthYear.toIntOrNull()
    val thisYear = LocalDate.now().year
    val minGoal = heightCm?.let { CalorieEngine.minHealthyWeightKg(it) }
    val error = when {
        year == null || year !in (thisYear - 100)..(thisYear - 18) -> "Enter a birth year (18+)"
        heightCm == null || heightCm !in 120.0..230.0 -> "Height must be 120–230 cm"
        goalKg == null -> "Enter a goal weight"
        minGoal != null && goalKg < minGoal -> "Goal is below a healthy weight for your height (min ${Units.weight(minGoal, metric)})"
        else -> null
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit profile") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = birthYear,
                    onValueChange = { birthYear = it.filter(Char::isDigit).take(4) },
                    label = { Text("Birth year") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(Sex.FEMALE to "Female", Sex.MALE to "Male", Sex.UNSPECIFIED to "Other").forEach { (v, label) ->
                        FilterChip(selected = sex == v, onClick = { sex = v }, label = { Text(label) })
                    }
                }
                OutlinedTextField(
                    value = height,
                    onValueChange = { height = it.filter(Char::isDigit).take(3) },
                    label = { Text("Height (cm)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                OutlinedTextField(
                    value = goal,
                    onValueChange = { v -> goal = v.filter { it.isDigit() || it == '.' }.take(5) },
                    label = { Text("Goal weight (${Units.weightUnit(metric)})") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                Text("Pace", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0.25 to "Gentle", 0.5 to "Steady").forEach { (v, label) ->
                        FilterChip(selected = pace == v, onClick = { pace = v }, label = { Text(label) })
                    }
                }
                OutlinedTextField(
                    value = stride,
                    onValueChange = { stride = it.filter(Char::isDigit).take(3) },
                    label = { Text("Stride length in cm (optional)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                if (error != null) Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton(
                enabled = error == null,
                onClick = {
                    if (year != null && heightCm != null && goalKg != null) {
                        onSave(year, sex, heightCm, goalKg, pace, stride.toDoubleOrNull()?.takeIf { it in 30.0..150.0 })
                    }
                },
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
