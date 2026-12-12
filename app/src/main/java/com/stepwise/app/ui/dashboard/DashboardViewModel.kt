package com.stepwise.app.ui.dashboard

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.stepwise.app.data.StepWiseRepository
import com.stepwise.app.data.account.AccountManager
import com.stepwise.app.data.db.DailySummaryEntity
import com.stepwise.app.data.db.StepBucketEntity
import com.stepwise.app.data.db.UserProfileEntity
import com.stepwise.app.data.db.WeightEntryEntity
import com.stepwise.app.data.db.steps
import com.stepwise.app.data.db.usesHealthConnect
import com.stepwise.app.data.health.HcStatus
import com.stepwise.app.data.health.HealthConnectManager
import com.stepwise.app.data.mergeDay
import com.stepwise.app.data.sensor.SensorPrefs
import com.stepwise.app.data.sensor.StepCounterService
import com.stepwise.app.data.settings.AppSettings
import com.stepwise.app.data.settings.SettingsRepository
import com.stepwise.app.domain.CalorieEngine
import com.stepwise.app.domain.DayResult
import com.stepwise.app.domain.GoalEngine
import com.stepwise.app.domain.MotivationEngine
import com.stepwise.app.domain.Sex
import com.stepwise.app.domain.Units
import com.stepwise.app.domain.WaterPlan
import com.stepwise.app.domain.WaterProgress
import com.stepwise.app.domain.WeightPoint
import com.stepwise.app.reminder.WaterReminderController
import com.stepwise.app.reminder.WaterReminderScheduler
import com.stepwise.app.ui.water.DroppyMood
import com.stepwise.app.widget.StepWiseWidget
import com.stepwise.app.work.notifyBadges
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import javax.inject.Inject

data class DashboardUiState(
    val loading: Boolean = true,
    val metric: Boolean = true,
    val dateLabel: String = "",
    val steps: Int = 0,
    val stepGoal: Int = 7_000,
    val activeKcal: Int = 0,
    val activeKcalGoal: Int = 300,
    val deficit: Int? = null,
    val deficitGoal: Int = 500,
    val intakeKcal: Int? = null,
    val intakeTarget: Int = 0,
    val baselineBurn: Int = 0,
    val distanceM: Double = 0.0,
    val activeMinutes: Int = 0,
    val streak: Int = 0,
    val waterMl: Int = 0,
    val waterGoalMl: Int = 2_500,
    val weightKg: Double? = null,
    val weightLabel: String? = null,
    val weightChangeLabel: String? = null,
    val hourly: List<Int> = List(24) { 0 },
    val banner: String = "",
    val hcStatus: HcStatus = HcStatus.NOT_SUPPORTED,
    val hcConnected: Boolean = false,
    val showSensorSuggestion: Boolean = false,
    val sensorActive: Boolean = false,
    val syncing: Boolean = false,
    val lastSyncLabel: String? = null,
    val userName: String = "",
    val goalReached: Boolean = false,
    val celebrate: Boolean = false,
    val waterMood: DroppyMood = DroppyMood.OK,
    val waterReminderOn: Boolean = false,
    val waterReminderLabel: String? = null,
    val waterPending: Boolean = false,
    val pendingWaterLabel: String = "",
    val pendingWaterMl: Int = 250,
    val waterSkipLevel: Int = 0,
    val plannedByNowMl: Int = 0,
)

private data class HcInfo(val status: HcStatus, val connected: Boolean)

private data class Base(
    val profile: UserProfileEntity?,
    val settings: AppSettings,
    val row: DailySummaryEntity?,
    val buckets: List<StepBucketEntity>,
    val food: Int?,
)

private data class Extras(val hc: HcInfo, val syncing: Boolean, val sensorEnabled: Boolean)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class DashboardViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: StepWiseRepository,
    private val settingsRepository: SettingsRepository,
    private val health: HealthConnectManager,
    private val sensorPrefs: SensorPrefs,
    private val accounts: AccountManager,
) : ViewModel() {

    val hcPermissions: Set<String> = health.permissions
    private val hasStepSensor = SensorPrefs.hasStepSensor(context)

    private val day = MutableStateFlow(repository.today())
    private val hcInfo = MutableStateFlow(HcInfo(health.status(), connected = false))
    private val syncing = MutableStateFlow(false)
    private val sensorEnabled = MutableStateFlow(sensorPrefs.enabled)

    val state: StateFlow<DashboardUiState> = day.flatMapLatest { d ->
        val base = combine(
            repository.profile,
            settingsRepository.settings,
            repository.observeDay(d),
            repository.observeBuckets(d),
            repository.observeFoodTotal(d),
        ) { profile, settings, row, buckets, food -> Base(profile, settings, row, buckets, food) }
        val extras = combine(hcInfo, syncing, sensorEnabled) { hc, sync, sensor -> Extras(hc, sync, sensor) }
        combine(
            base,
            repository.observeWaterTotal(d),
            repository.weights,
            repository.observeRange(d - 120, d),
            extras,
        ) { b, water, weights, history, x -> build(d, b, water, weights, history, x) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DashboardUiState())

    private fun build(
        day: Long,
        b: Base,
        waterMl: Int,
        weights: List<WeightEntryEntity>,
        history: List<DailySummaryEntity>,
        x: Extras,
    ): DashboardUiState {
        val s = b.settings
        val p = b.profile
        val date = LocalDate.ofEpochDay(day)
        val weightKg = weights.lastOrNull()?.weightKg ?: p?.startWeightKg ?: 70.0
        val age = p?.let { date.year - it.birthYear } ?: 35
        val sex = p?.sex ?: Sex.UNSPECIFIED
        val stride = p?.let { CalorieEngine.strideMeters(it.heightCm, it.sex, it.strideCmOverride) } ?: 0.72
        val view = mergeDay(b.row, day, s.stepGoal, stride, weightKg, b.food, waterMl)
        val plan = CalorieEngine.plan(
            weightKg = weightKg,
            heightCm = p?.heightCm ?: 170.0,
            ageYears = age,
            sex = sex,
            weeklyLossKg = p?.weeklyLossKg ?: 0.5,
            goalWeightKg = p?.goalWeightKg ?: weightKg,
            stepGoal = view.stepGoal,
            strideM = stride,
        )

        val hourly = IntArray(24)
        b.buckets.forEach { if (it.hour in 0..23) hourly[it.hour] = it.steps }
        val streak = MotivationEngine.streak(history.map { DayResult(it.epochDay, it.steps, it.stepGoal) }, day).current

        val trend = GoalEngine.movingAverage(weights.map { WeightPoint(it.epochDay, it.weightKg) })
        val latestTrend = trend.lastOrNull()
        val weekAgo = trend.lastOrNull { it.epochDay <= day - 7 }
        val change = if (latestTrend != null && weekAgo != null) latestTrend.kg - weekAgo.kg else null
        val shownWeight = latestTrend?.kg ?: weights.lastOrNull()?.weightKg

        val hour = LocalTime.now(repository.zone()).hour
        val noHcStepsToday = b.row?.usesHealthConnect != true
        val showSensor = hasStepSensor && !x.sensorEnabled &&
            (!x.hc.connected || (noHcStepsToday && hour >= 11))

        val syncLabel = if (s.lastSyncAt > 0) {
            val time = Instant.ofEpochMilli(s.lastSyncAt).atZone(repository.zone()).toLocalTime()
            "Health Connect synced at ${time.format(DateTimeFormatter.ofPattern("HH:mm"))}"
        } else {
            null
        }

        val nowMs = System.currentTimeMillis()
        val pending = s.pendingWaterAt > 0 && nowMs - s.pendingWaterAt < 3 * 60 * 60_000L
        val skipLevel = if (s.waterSkipDay == day) s.waterSkipLevel else 0
        val mood = if (pending || skipLevel > 0) {
            DroppyMood.THIRSTY
        } else {
            computeWaterMood(waterMl, s.waterGoalMl, s.waterStartHour, s.waterEndHour)
        }
        val goalReached = view.stepGoal > 0 && view.steps >= view.stepGoal

        return DashboardUiState(
            userName = accounts.activeUser.value?.firstName ?: "",
            goalReached = goalReached,
            celebrate = goalReached && s.lastCelebratedDay != day,
            waterMood = mood,
            waterPending = pending,
            pendingWaterLabel = s.pendingWaterLabel,
            pendingWaterMl = s.pendingWaterMl,
            waterSkipLevel = skipLevel,
            plannedByNowMl = WaterProgress.plannedByNow(
                dayPlan = s.waterMode == "plan",
                now = LocalTime.now(repository.zone()),
                wake = WaterPlan.wakeFromMinutes(s.wakeMinutes),
                startHour = s.waterStartHour,
                endHour = s.waterEndHour,
                goalMl = s.waterGoalMl,
            ),
            waterReminderOn = s.waterRemindEnabled,
            waterReminderLabel = WaterReminderScheduler.nextLabel(s.nextWaterReminderAt, s.waterRemindEnabled),
            loading = false,
            metric = s.metric,
            dateLabel = date.format(DateTimeFormatter.ofPattern("EEE, d MMM")),
            steps = view.steps,
            stepGoal = view.stepGoal,
            activeKcal = view.activeKcal.toInt(),
            activeKcalGoal = plan.activeKcalGoal.coerceAtLeast(1),
            deficit = CalorieEngine.dayDeficit(plan.baselineBurn, view.activeKcal, view.intakeKcal),
            deficitGoal = plan.deficitGoal.coerceAtLeast(1),
            intakeKcal = view.intakeKcal,
            intakeTarget = plan.intakeTarget,
            baselineBurn = plan.baselineBurn,
            distanceM = view.distanceM,
            activeMinutes = CalorieEngine.activeMinutes(hourly.toList()),
            streak = streak,
            waterMl = waterMl,
            waterGoalMl = s.waterGoalMl,
            weightKg = shownWeight,
            weightLabel = shownWeight?.let { Units.weight(it, s.metric) },
            weightChangeLabel = change?.let { "${Units.signedWeight(it, s.metric)} this week" },
            hourly = hourly.toList(),
            banner = MotivationEngine.banner(view.steps, view.stepGoal, hour, streak),
            hcStatus = x.hc.status,
            hcConnected = x.hc.connected,
            showSensorSuggestion = showSensor,
            sensorActive = x.sensorEnabled,
            syncing = x.syncing,
            lastSyncLabel = syncLabel,
        )
    }

    /** Thirsty when more than a glass behind the steady pace through the reminder hours. */
    private fun computeWaterMood(waterMl: Int, goalMl: Int, startHour: Int, endHour: Int): DroppyMood {
        if (goalMl > 0 && waterMl >= goalMl) return DroppyMood.CELEBRATING
        val now = LocalTime.now(repository.zone())
        val minutes = now.hour * 60 + now.minute
        val span = ((endHour - startHour) * 60).coerceAtLeast(60)
        val fraction = ((minutes - startHour * 60).toFloat() / span).coerceIn(0f, 1f)
        val expected = goalMl * fraction
        return when {
            waterMl + 250 < expected -> DroppyMood.THIRSTY
            waterMl > 0 && waterMl >= expected -> DroppyMood.HAPPY
            else -> DroppyMood.OK
        }
    }

    fun markCelebrated() = viewModelScope.launch {
        settingsRepository.update { it.copy(lastCelebratedDay = repository.today()) }
    }

    fun drankFromReminder() = viewModelScope.launch {
        WaterReminderController.drank(context)
        StepWiseWidget.refresh(context)
    }

    fun skipReminder() = viewModelScope.launch { WaterReminderController.skip(context) }

    fun undoWater() = viewModelScope.launch {
        repository.undoLastWater()
        StepWiseWidget.refresh(context)
    }

    fun enableWaterReminder() = viewModelScope.launch {
        settingsRepository.update { it.copy(waterRemindEnabled = true) }
        WaterReminderScheduler.reschedule(context, settingsRepository)
    }

    fun refresh() {
        day.value = repository.today()
        viewModelScope.launch {
            syncing.value = true
            val status = health.status()
            val connected = status == HcStatus.AVAILABLE && health.hasStepsPermission()
            hcInfo.value = HcInfo(status, connected)
            repository.repairStepData()
            repository.ensureDay(repository.today())
            if (connected) repository.syncHealthConnect()
            repository.maybeAdaptGoal()
            notifyBadges(context, repository)
            StepWiseWidget.refresh(context)
            syncing.value = false
        }
    }

    fun addWater(ml: Int) = viewModelScope.launch {
        repository.logWater(ml)
        StepWiseWidget.refresh(context)
    }

    fun logFood(kcal: Int) = viewModelScope.launch { repository.logFood(kcal) }

    fun undoFood() = viewModelScope.launch { repository.undoLastFood() }

    fun logWeight(value: Double, metric: Boolean) = viewModelScope.launch {
        repository.logWeight(Units.toKg(value, metric))
        notifyBadges(context, repository)
    }

    fun enableSensor() {
        sensorPrefs.enabled = true
        sensorEnabled.value = true
        StepCounterService.start(context)
    }
}
