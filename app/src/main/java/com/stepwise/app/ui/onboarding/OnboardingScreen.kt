@file:OptIn(ExperimentalMaterial3Api::class)

package com.stepwise.app.ui.onboarding

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.PermissionController
import androidx.hilt.navigation.compose.hiltViewModel
import com.stepwise.app.data.health.HcStatus
import com.stepwise.app.data.sensor.SensorPrefs
import com.stepwise.app.domain.ActivityLevel
import com.stepwise.app.domain.Sex
import com.stepwise.app.domain.Units
import com.stepwise.app.ui.components.SectionCard

private const val PAGE_COUNT = 5

@Composable
fun OnboardingScreen(userName: String = "", vm: OnboardingViewModel = hiltViewModel()) {
    LaunchedEffect(Unit) { vm.refreshHealthConnect() }

    Column(
        Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .padding(horizontal = 24.dp, vertical = 16.dp),
    ) {
        LinearProgressIndicator(
            progress = { (vm.page + 1) / PAGE_COUNT.toFloat() },
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(16.dp))
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when (vm.page) {
                0 -> WelcomePage(userName)
                1 -> AboutYouPage(vm)
                2 -> GoalPage(vm)
                3 -> HealthConnectPage(vm)
                else -> PermissionsPage(vm)
            }
        }
        Spacer(Modifier.height(12.dp))
        val (canContinue, error) = when (vm.page) {
            1 -> (vm.aboutError == null) to vm.aboutError
            2 -> (vm.goalError == null) to vm.goalError
            else -> true to null
        }
        if (error != null && vm.page in 1..2) {
            Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(8.dp))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            if (vm.page > 0) {
                TextButton(onClick = { vm.back() }) { Text("Back") }
            } else {
                Spacer(Modifier.width(1.dp))
            }
            if (vm.page < PAGE_COUNT - 1) {
                Button(onClick = { vm.next() }, enabled = canContinue) {
                    Text(if (vm.page == 0) "Get started" else "Next")
                }
            } else {
                Button(onClick = { vm.finish() }, enabled = !vm.finishing) { Text("Start walking") }
            }
        }
    }
}

@Composable
private fun WelcomePage(userName: String) {
    Spacer(Modifier.height(32.dp))
    Text(
        if (userName.isNotBlank()) "Welcome, $userName!" else "Welcome to StepWise",
        style = MaterialTheme.typography.displaySmall,
        fontWeight = FontWeight.Bold,
    )
    Text(
        "Walk more, see your calorie deficit, keep your streak.",
        style = MaterialTheme.typography.titleMedium,
    )
    Spacer(Modifier.height(8.dp))
    Bullet("Counts steps from your phone and watch through Health Connect, without double counting.")
    Bullet("Turns steps into calories burned and shows your daily deficit.")
    Bullet("Adapts your step goal each week, with streaks, badges and gentle reminders.")
    Bullet("Everything stays on this phone. No account needed.")
    Spacer(Modifier.height(8.dp))
    Text(
        "Setup takes about a minute.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun Bullet(text: String) {
    Row {
        Text("•  ", style = MaterialTheme.typography.bodyLarge)
        Text(text, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun AboutYouPage(vm: OnboardingViewModel) {
    val f = vm.form
    Text("About you", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
    Text(
        "Used to estimate how many calories you burn. You can change these later.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = f.metric, onClick = { vm.update { it.copy(metric = true) } }, label = { Text("kg · cm") })
        FilterChip(selected = !f.metric, onClick = { vm.update { it.copy(metric = false) } }, label = { Text("lb · ft") })
    }
    NumberField("Birth year", f.birthYear, decimals = false, maxLength = 4) { v -> vm.update { it.copy(birthYear = v) } }
    Text("Sex (for the BMR formula)", style = MaterialTheme.typography.labelLarge)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(Sex.FEMALE to "Female", Sex.MALE to "Male", Sex.UNSPECIFIED to "Prefer not to say").forEach { (sex, label) ->
            FilterChip(selected = f.sex == sex, onClick = { vm.update { it.copy(sex = sex) } }, label = { Text(label) })
        }
    }
    if (f.metric) {
        NumberField("Height (cm)", f.heightCm, decimals = false, maxLength = 3) { v -> vm.update { it.copy(heightCm = v) } }
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumberField("Feet", f.heightFt, decimals = false, maxLength = 1, modifier = Modifier.weight(1f)) { v ->
                vm.update { it.copy(heightFt = v) }
            }
            NumberField("Inches", f.heightIn, decimals = false, maxLength = 2, modifier = Modifier.weight(1f)) { v ->
                vm.update { it.copy(heightIn = v) }
            }
        }
    }
    NumberField("Current weight (${Units.weightUnit(f.metric)})", f.weight, decimals = true, maxLength = 5) { v ->
        vm.update { it.copy(weight = v) }
    }
}

@Composable
private fun GoalPage(vm: OnboardingViewModel) {
    val f = vm.form
    Text("Your goal", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
    NumberField("Goal weight (${Units.weightUnit(f.metric)})", f.goalWeight, decimals = true, maxLength = 5) { v ->
        vm.update { it.copy(goalWeight = v) }
    }
    Text("Pace", style = MaterialTheme.typography.labelLarge)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(0.25, 0.5).forEach { pace ->
            val label = "${if (pace == 0.25) "Gentle" else "Steady"} · ${Units.pace(pace, f.metric)}"
            FilterChip(selected = f.weeklyLossKg == pace, onClick = { vm.update { it.copy(weeklyLossKg = pace) } }, label = { Text(label) })
        }
    }
    Text("How active are you today?", style = MaterialTheme.typography.labelLarge)
    ActivityLevel.entries.forEach { level ->
        FilterChip(
            selected = f.activity == level,
            onClick = { vm.update { it.copy(activity = level) } },
            label = { Text("${level.label} · start at ${Units.steps(level.startingSteps)} steps") },
        )
    }
    vm.plan?.takeIf { vm.goalError == null }?.let { plan ->
        SectionCard(title = "Your starting plan") {
            PlanRow("Basal metabolic rate", "${plan.bmr} kcal/day")
            PlanRow("Daily step goal", Units.steps(f.activity.startingSteps))
            PlanRow("Active calories goal", "${plan.activeKcalGoal} kcal")
            PlanRow("Daily deficit", "${plan.deficitGoal} kcal")
            PlanRow("Suggested intake", "${plan.intakeTarget} kcal")
            plan.weeksToGoal?.let { PlanRow("Estimated time to goal", "about $it weeks") }
            Spacer(Modifier.height(8.dp))
            Text(
                "How we calculate this: BMR uses the Mifflin-St Jeor formula. Baseline burn is BMR × 1.2, and walking calories are added from your steps. " +
                    "The deficit is capped at 750 kcal a day and 1% of body weight a week, and intake never goes below a safe minimum. " +
                    "These are estimates, not medical advice.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun PlanRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun HealthConnectPage(vm: OnboardingViewModel) {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(
        PermissionController.createRequestPermissionResultContract()
    ) { vm.refreshHealthConnect() }

    Text("Connect your data", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
    Text(
        "Health Connect is Android's shared health store. StepWise reads from it so steps from your phone, watch and other apps are merged without double counting.",
        style = MaterialTheme.typography.bodyMedium,
    )
    SectionCard(title = "StepWise will read") {
        Text("• Steps and distance: your daily totals and charts", style = MaterialTheme.typography.bodyMedium)
        Text("• Active calories: your watch's numbers, when available", style = MaterialTheme.typography.bodyMedium)
        Text("• Weight: weigh-ins from scales and other apps", style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(4.dp))
        Text(
            "StepWise doesn't write anything to Health Connect, and your data never leaves this phone.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    when (vm.hcStatus) {
        HcStatus.AVAILABLE -> if (vm.hcConnected) {
            Text("Connected to Health Connect.", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
        } else {
            Button(onClick = { launcher.launch(vm.hcPermissions) }) { Text("Connect Health Connect") }
            Text(
                "You can skip this and connect later from Profile.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        HcStatus.NEEDS_UPDATE -> {
            Text("Health Connect needs to be installed or updated first.")
            OutlinedButton(onClick = {
                runCatching { context.startActivity(vm.healthConnect.installIntent()) }
            }) { Text("Open Play Store") }
            TextButton(onClick = { vm.refreshHealthConnect() }) { Text("I've updated it, check again") }
        }
        HcStatus.NOT_SUPPORTED -> Text(
            "Health Connect isn't available on this phone. StepWise will use the phone's own step sensor instead.",
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
private fun PermissionsPage(vm: OnboardingViewModel) {
    val context = LocalContext.current
    val f = vm.form
    val activityLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        vm.update { it.copy(useSensor = granted) }
    }
    val notificationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        vm.update { it.copy(reminders = granted) }
    }

    Text("Almost done", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
    if (vm.hasStepSensor) {
        ToggleRow(
            title = "Phone step counter (backup)",
            subtitle = if (vm.hcConnected) {
                "Only needed if Health Connect doesn't record your phone's steps. You can turn it on later if today's steps stay at 0."
            } else {
                "Counts steps with this phone's low-power sensor. Shows a small notification while it runs."
            },
            checked = f.useSensor,
        ) { on ->
            if (on && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && !SensorPrefs.hasActivityPermission(context)) {
                activityLauncher.launch(Manifest.permission.ACTIVITY_RECOGNITION)
            } else {
                vm.update { it.copy(useSensor = on) }
            }
        }
    }
    ToggleRow(
        title = "Water reminders",
        subtitle = "Follows a day plan: 2 glasses when you wake, hourly in the morning, every 1–1.5 h in the afternoon, 2 in the evening, sips at night. Droppy asks if you drank and says it out loud. Change the times or write your own voice message in Profile → Reminders & voice.",
        checked = f.waterReminders,
    ) { on ->
        if (on && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        vm.update { it.copy(waterReminders = on) }
    }
    ToggleRow(
        title = "Reminders",
        subtitle = "\"You're 800 steps from your goal\" and streak reminders. At most 3 a day, never at night.",
        checked = f.reminders,
    ) { on ->
        if (on && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            vm.update { it.copy(reminders = on) }
        }
    }
    Spacer(Modifier.height(8.dp))
    Text(
        "Calorie and goal numbers are estimates for general wellness, not medical advice. Check with a doctor before starting a weight-loss plan if you have a health condition.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun ToggleRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(8.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun NumberField(
    label: String,
    value: String,
    decimals: Boolean,
    maxLength: Int,
    modifier: Modifier = Modifier,
    onChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = { v -> onChange(v.filter { it.isDigit() || (decimals && it == '.') }.take(maxLength)) },
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = if (decimals) KeyboardType.Decimal else KeyboardType.Number),
        modifier = modifier.fillMaxWidth(),
    )
}
