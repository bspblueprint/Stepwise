package com.stepwise.app.ui.onboarding

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.stepwise.app.data.StepWiseRepository
import com.stepwise.app.data.db.UserProfileEntity
import com.stepwise.app.data.health.HcStatus
import com.stepwise.app.data.health.HealthConnectManager
import com.stepwise.app.data.sensor.SensorPrefs
import com.stepwise.app.data.sensor.StepCounterService
import com.stepwise.app.data.settings.SettingsRepository
import com.stepwise.app.domain.ActivityLevel
import com.stepwise.app.domain.CalorieEngine
import com.stepwise.app.domain.GoalPlan
import com.stepwise.app.domain.Sex
import com.stepwise.app.domain.Units
import com.stepwise.app.reminder.WaterReminderScheduler
import com.stepwise.app.work.WorkScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

data class OnboardingForm(
    val metric: Boolean = true,
    val birthYear: String = "",
    val sex: Sex? = null,
    val heightCm: String = "",
    val heightFt: String = "",
    val heightIn: String = "",
    val weight: String = "",
    val goalWeight: String = "",
    val weeklyLossKg: Double = 0.5,
    val activity: ActivityLevel = ActivityLevel.LIGHT,
    val useSensor: Boolean = false,
    val reminders: Boolean = true,
    val waterReminders: Boolean = true,
)

@HiltViewModel
class OnboardingViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: StepWiseRepository,
    private val settingsRepository: SettingsRepository,
    private val health: HealthConnectManager,
    private val sensorPrefs: SensorPrefs,
) : ViewModel() {

    var page by mutableStateOf(0)
        private set
    var form by mutableStateOf(OnboardingForm())
        private set
    var hcStatus by mutableStateOf(health.status())
        private set
    var hcConnected by mutableStateOf(false)
        private set
    var finishing by mutableStateOf(false)
        private set

    val hcPermissions: Set<String> = health.permissions
    val hasStepSensor: Boolean = SensorPrefs.hasStepSensor(context)
    val healthConnect: HealthConnectManager get() = health

    private val thisYear = LocalDate.now().year

    fun update(transform: (OnboardingForm) -> OnboardingForm) {
        form = transform(form)
    }

    fun next() {
        page++
    }

    fun back() {
        if (page > 0) page--
    }

    fun refreshHealthConnect() = viewModelScope.launch {
        hcStatus = health.status()
        hcConnected = hcStatus == HcStatus.AVAILABLE && health.hasStepsPermission()
        if (!hcConnected && hasStepSensor) form = form.copy(useSensor = true)
    }

    // ---- Parsed values and validation ------------------------------------------------

    val heightCmValue: Double?
        get() = if (form.metric) {
            form.heightCm.toDoubleOrNull()
        } else {
            val ft = form.heightFt.toIntOrNull()
            val inch = form.heightIn.toIntOrNull() ?: 0
            ft?.let { Units.feetInchesToCm(it, inch) }
        }

    val weightKgValue: Double? get() = form.weight.toDoubleOrNull()?.let { Units.toKg(it, form.metric) }
    val goalKgValue: Double? get() = form.goalWeight.toDoubleOrNull()?.let { Units.toKg(it, form.metric) }

    val aboutError: String?
        get() {
            val year = form.birthYear.toIntOrNull()
            val h = heightCmValue
            val w = weightKgValue
            return when {
                year == null || year !in (thisYear - 100)..(thisYear - 18) -> "StepWise is for adults 18 and over. Enter your birth year."
                form.sex == null -> "Choose an option for sex (used for the BMR formula)."
                h == null || h !in 120.0..230.0 -> "Enter a height between 120 and 230 cm (4 ft 0 in – 7 ft 6 in)."
                w == null || w !in 35.0..300.0 -> "Enter a weight between 35 and 300 kg (77 – 660 lb)."
                else -> null
            }
        }

    val goalError: String?
        get() {
            val g = goalKgValue ?: return "Enter your goal weight."
            val w = weightKgValue ?: return null
            val h = heightCmValue ?: return null
            val min = CalorieEngine.minHealthyWeightKg(h)
            return when {
                g > w -> "This app is built for weight loss or maintenance: the goal can't be above your current weight."
                g < min -> "That's below a healthy weight for your height. The lowest goal we support is ${Units.weight(min, form.metric)}."
                else -> null
            }
        }

    val plan: GoalPlan?
        get() {
            val w = weightKgValue ?: return null
            val h = heightCmValue ?: return null
            val g = goalKgValue ?: w
            val year = form.birthYear.toIntOrNull() ?: return null
            val sex = form.sex ?: Sex.UNSPECIFIED
            return CalorieEngine.plan(
                weightKg = w,
                heightCm = h,
                ageYears = thisYear - year,
                sex = sex,
                weeklyLossKg = form.weeklyLossKg,
                goalWeightKg = g,
                stepGoal = form.activity.startingSteps,
                strideM = CalorieEngine.strideMeters(h, sex),
            )
        }

    fun finish() {
        if (finishing) return
        val w = weightKgValue ?: return
        val h = heightCmValue ?: return
        val g = goalKgValue ?: return
        val year = form.birthYear.toIntOrNull() ?: return
        finishing = true
        viewModelScope.launch {
            repository.saveProfile(
                UserProfileEntity(
                    birthYear = year,
                    sex = form.sex ?: Sex.UNSPECIFIED,
                    heightCm = h,
                    startWeightKg = w,
                    goalWeightKg = g,
                    weeklyLossKg = form.weeklyLossKg,
                    createdAt = System.currentTimeMillis(),
                )
            )
            repository.logWeight(w)
            val remind = form.reminders
            val water = form.waterReminders
            settingsRepository.update {
                it.copy(
                    metric = form.metric,
                    stepGoal = form.activity.startingSteps,
                    autoStepGoal = true,
                    remindGoal = remind,
                    remindStreak = remind,
                    remindSedentary = false,
                    waterRemindEnabled = water,
                )
            }
            repository.ensureDay(repository.today())
            if (form.useSensor && SensorPrefs.hasActivityPermission(context)) {
                sensorPrefs.enabled = true
                StepCounterService.start(context)
            }
            WorkScheduler.schedule(context)
            WorkScheduler.syncNow(context)
            // Flipping this flag switches MainActivity to the main app.
            settingsRepository.update { it.copy(onboarded = true) }
            WaterReminderScheduler.reschedule(context, settingsRepository)
        }
    }
}
