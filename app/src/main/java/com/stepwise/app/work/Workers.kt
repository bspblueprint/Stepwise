package com.stepwise.app.work

import android.app.NotificationManager
import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.stepwise.app.data.StepWiseRepository
import com.stepwise.app.data.db.DailySummaryEntity
import com.stepwise.app.data.db.steps
import com.stepwise.app.data.settings.NudgeState
import com.stepwise.app.data.settings.SettingsRepository
import com.stepwise.app.domain.DayResult
import com.stepwise.app.domain.MotivationEngine
import com.stepwise.app.domain.Units
import com.stepwise.app.widget.StepWiseWidget
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.flow.first
import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.concurrent.TimeUnit

object WorkScheduler {
    private const val SYNC = "hc-sync"
    private const val SYNC_NOW = "hc-sync-now"
    private const val DAILY = "daily-maintenance"
    private const val NUDGES = "nudges"

    fun schedule(context: Context) {
        val wm = WorkManager.getInstance(context)
        wm.enqueueUniquePeriodicWork(
            SYNC,
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<HealthSyncWorker>(15, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build())
                .build(),
        )
        wm.enqueueUniquePeriodicWork(
            DAILY,
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<DailyMaintenanceWorker>(1, TimeUnit.DAYS)
                .setInitialDelay(delayUntil(LocalTime.of(0, 15)).toMinutes(), TimeUnit.MINUTES)
                .build(),
        )
        wm.enqueueUniquePeriodicWork(
            NUDGES,
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<NudgeWorker>(1, TimeUnit.HOURS).build(),
        )
    }

    fun syncNow(context: Context) {
        WorkManager.getInstance(context).enqueueUniqueWork(
            SYNC_NOW,
            ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<HealthSyncWorker>().build(),
        )
    }

    private fun delayUntil(time: LocalTime): Duration {
        val now = LocalDateTime.now()
        var next = now.toLocalDate().atTime(time)
        if (!next.isAfter(now)) next = next.plusDays(1)
        return Duration.between(now, next)
    }
}

/** Pulls Health Connect data into Room, then refreshes badges and the widget. */
@HiltWorker
class HealthSyncWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val repository: StepWiseRepository,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        repository.syncHealthConnect()
        notifyBadges(applicationContext, repository)
        StepWiseWidget.refresh(applicationContext)
        return Result.success()
    }
}

/** Runs once a day just after midnight: adaptive goal, badges, widget. */
@HiltWorker
class DailyMaintenanceWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val repository: StepWiseRepository,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        repository.ensureDay(repository.today())
        repository.maybeAdaptGoal()
        notifyBadges(applicationContext, repository)
        StepWiseWidget.refresh(applicationContext)
        return Result.success()
    }
}

/**
 * Hourly reminder check. At most 3 a day, only inside the user's active hours, never during
 * Do Not Disturb, and each rule at most once a day (sedentary: every 2 hours at most).
 */
@HiltWorker
class NudgeWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val repository: StepWiseRepository,
    private val settingsRepository: SettingsRepository,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val s = settingsRepository.current()
        if (!s.onboarded || !Notifications.canPost(applicationContext)) return Result.success()
        val hour = LocalDateTime.now().hour
        if (hour < s.activeStartHour || hour >= s.activeEndHour) return Result.success()
        val nm = applicationContext.getSystemService(NotificationManager::class.java)
        if (nm.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL) return Result.success()

        repository.syncHealthConnect(days = 1)
        val today = repository.today()
        var state = settingsRepository.nudgeState()
        if (state.day != today) state = NudgeState(day = today)
        if (state.count >= 3) return Result.success()

        val todayRow = repository.observeDay(today).first()
        val steps = todayRow?.steps ?: 0
        val goal = todayRow?.stepGoal ?: s.stepGoal
        val history: List<DailySummaryEntity> = repository.observeRange(today - 60, today).first()
        val streak = MotivationEngine.streak(history.map { DayResult(it.epochDay, it.steps, it.stepGoal) }, today).current
        val buckets = repository.observeBuckets(today).first()
        val lastHourSteps = buckets.firstOrNull { it.hour == hour - 1 }?.steps ?: 0
        val remaining = goal - steps

        val fired: Pair<String, Pair<String, String>>? = when {
            s.remindStreak && "streak" !in state.fired && hour >= 20 && remaining > 0 && streak >= 3 ->
                "streak" to ("Keep your $streak-day streak" to "${Units.steps(remaining)} steps to go today. A short walk keeps it alive.")
            s.remindGoal && "goal" !in state.fired && hour >= 18 && goal > 0 && steps >= goal * 0.7 && steps < goal * 0.95 ->
                "goal" to ("Almost there!" to "You're ${Units.steps(remaining)} steps away from today's goal.")
            s.remindSedentary && hour - state.lastSedentaryHour >= 2 && hour > s.activeStartHour && lastHourSteps < 100 ->
                "sedentary" to ("Time to move" to "You've been still for about an hour. A 5-minute walk helps.")
            else -> null
        }

        if (fired != null) {
            val (rule, message) = fired
            Notifications.nudge(applicationContext, message.first, message.second)
            state = state.copy(
                count = state.count + 1,
                fired = if (rule == "sedentary") state.fired else state.fired + rule,
                lastSedentaryHour = if (rule == "sedentary") hour else state.lastSedentaryHour,
            )
            settingsRepository.saveNudgeState(state)
        }
        return Result.success()
    }
}

internal suspend fun notifyBadges(context: Context, repository: StepWiseRepository) {
    repository.evaluateAchievements().forEachIndexed { index, badge ->
        Notifications.achievement(context, index, "Badge unlocked: ${badge.title}", badge.description)
    }
}
