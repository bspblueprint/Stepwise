package com.stepwise.app.ui.rewards

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.stepwise.app.data.StepWiseRepository
import com.stepwise.app.data.db.steps
import com.stepwise.app.data.settings.AppSettings
import com.stepwise.app.data.settings.SettingsRepository
import com.stepwise.app.domain.DayResult
import com.stepwise.app.domain.LevelInfo
import com.stepwise.app.domain.MotivationEngine
import com.stepwise.app.domain.Units
import com.stepwise.app.reminder.WaterReminderController
import com.stepwise.app.reminder.WaterReminderScheduler
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import javax.inject.Inject

data class BadgeUi(
    val id: String,
    val title: String,
    val description: String,
    val progress: Float,
    val unlockedLabel: String?,
)

data class RewardsUiState(
    val loading: Boolean = true,
    val level: LevelInfo = LevelInfo(1, 0, 0, 500),
    val currentStreak: Int = 0,
    val bestStreak: Int = 0,
    val totalStepsLabel: String = "0",
    val badges: List<BadgeUi> = emptyList(),
    val settings: AppSettings = AppSettings(),
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class RewardsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: StepWiseRepository,
    private val settingsRepository: SettingsRepository,
) : ViewModel() {

    val state: StateFlow<RewardsUiState> = combine(
        settingsRepository.settings,
        repository.achievements,
        repository.observeRange(0, repository.today() + 1),
        repository.observeFoodTotals(0, repository.today() + 1),
        repository.weights,
    ) { settings, achievements, rows, food, weights -> Snapshot(settings, achievements.associate { it.badgeId to it.unlockedAt }, rows, food, weights) }
        .mapLatest { snap ->
            val today = repository.today()
            val stats = repository.badgeStats()
            val streak = MotivationEngine.streak(snap.rows.map { DayResult(it.epochDay, it.steps, it.stepGoal) }, today)
            val loggingDays = (snap.food.map { it.epochDay } + snap.weights.map { it.epochDay }).toSet().size
            val xp = MotivationEngine.xp(stats.totalSteps, stats.goalDays, loggingDays)
            val fmt = DateTimeFormatter.ofPattern("d MMM yyyy")
            RewardsUiState(
                loading = false,
                level = MotivationEngine.level(xp),
                currentStreak = streak.current,
                bestStreak = streak.best,
                totalStepsLabel = Units.steps(stats.totalSteps.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()),
                badges = MotivationEngine.BADGES.map { badge ->
                    val unlockedAt = snap.unlocked[badge.id]
                    BadgeUi(
                        id = badge.id,
                        title = badge.title,
                        description = badge.description,
                        progress = if (unlockedAt != null) 1f else badge.progress(stats).toFloat(),
                        unlockedLabel = unlockedAt?.let {
                            "Unlocked " + Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate().format(fmt)
                        },
                    )
                },
                settings = snap.settings,
            )
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RewardsUiState())

    fun setReminder(goal: Boolean? = null, sedentary: Boolean? = null, streak: Boolean? = null) = viewModelScope.launch {
        settingsRepository.update {
            it.copy(
                remindGoal = goal ?: it.remindGoal,
                remindSedentary = sedentary ?: it.remindSedentary,
                remindStreak = streak ?: it.remindStreak,
            )
        }
    }

    fun setActiveHours(start: Int, end: Int) = viewModelScope.launch {
        settingsRepository.update { it.copy(activeStartHour = start, activeEndHour = end) }
    }

    fun setWaterReminder(
        enabled: Boolean? = null,
        mode: String? = null,
        wakeMinutes: Int? = null,
        intervalMin: Int? = null,
        hours: Pair<Int, Int>? = null,
        alarmTone: Boolean? = null,
        voice: Boolean? = null,
    ) = viewModelScope.launch {
        settingsRepository.update {
            it.copy(
                waterRemindEnabled = enabled ?: it.waterRemindEnabled,
                waterMode = mode ?: it.waterMode,
                wakeMinutes = wakeMinutes ?: it.wakeMinutes,
                waterIntervalMin = intervalMin ?: it.waterIntervalMin,
                waterStartHour = hours?.first ?: it.waterStartHour,
                waterEndHour = hours?.second ?: it.waterEndHour,
                waterAlarmSound = alarmTone ?: it.waterAlarmSound,
                waterVoice = voice ?: it.waterVoice,
            )
        }
        WaterReminderScheduler.reschedule(context, settingsRepository)
    }

    /** Fires a full reminder now: notification, widget animation and voice. */
    fun testWaterReminder() = viewModelScope.launch { WaterReminderController.test(context) }

    fun testVoice() = viewModelScope.launch { WaterReminderController.testVoice(context) }
}

private data class Snapshot(
    val settings: AppSettings,
    val unlocked: Map<String, Long>,
    val rows: List<com.stepwise.app.data.db.DailySummaryEntity>,
    val food: List<com.stepwise.app.data.db.DayTotal>,
    val weights: List<com.stepwise.app.data.db.WeightEntryEntity>,
)
