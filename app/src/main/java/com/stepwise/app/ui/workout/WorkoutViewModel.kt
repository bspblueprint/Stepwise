package com.stepwise.app.ui.workout

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.stepwise.app.data.StepWiseRepository
import com.stepwise.app.data.db.WorkoutSessionEntity
import com.stepwise.app.data.settings.AppSettings
import com.stepwise.app.data.settings.SettingsRepository
import com.stepwise.app.domain.TargetType
import com.stepwise.app.domain.WorkoutMath
import com.stepwise.app.domain.WorkoutType
import com.stepwise.app.workout.FinishedWorkout
import com.stepwise.app.workout.LiveWorkout
import com.stepwise.app.workout.LiveWorkoutState
import com.stepwise.app.workout.WorkoutService
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** The choices on the start screen, remembered between sessions. */
data class WorkoutSetup(val type: WorkoutType, val target: TargetType, val value: Int, val voice: Boolean)

fun AppSettings.workoutSetup(): WorkoutSetup {
    val type = runCatching { WorkoutType.valueOf(workoutType) }.getOrDefault(WorkoutType.WALK)
    val target = runCatching { TargetType.valueOf(workoutTarget) }.getOrDefault(TargetType.TIME)
        .takeIf { it in WorkoutMath.targetTypesFor(type) } ?: TargetType.TIME
    val value = when (target) {
        TargetType.TIME -> workoutMinutes
        TargetType.STEPS -> workoutSteps
        TargetType.DISTANCE -> if (type == WorkoutType.CYCLE) cycleDistanceM else walkDistanceM
    }
    return WorkoutSetup(type, target, value, workoutVoice)
}

data class WorkoutWeek(val sessions: Int, val seconds: Long, val distanceM: Double, val kcal: Double, val streakDays: Int)

@HiltViewModel
class WorkoutViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settingsRepository: SettingsRepository,
    private val repository: StepWiseRepository,
) : ViewModel() {
    val setup: StateFlow<WorkoutSetup?> = settingsRepository.settings
        .map { it.workoutSetup() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val live: StateFlow<LiveWorkoutState?> = LiveWorkout.state
    val finished: StateFlow<FinishedWorkout?> = LiveWorkout.finished
    val error: StateFlow<String?> = LiveWorkout.error

    val recent: StateFlow<List<WorkoutSessionEntity>> = repository.observeRecentWorkouts(60)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val week: StateFlow<WorkoutWeek> = repository.observeRecentWorkouts(60)
        .map { summarise(it, repository.today()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), WorkoutWeek(0, 0, 0.0, 0.0, 0))

    init {
        // The system stopped the app mid-walk: carry on from where it was, don't start over.
        if (LiveWorkout.state.value == null && WorkoutService.hasUnfinished(context)) {
            runCatching { WorkoutService.restore(context) }
        }
    }

    fun setType(type: WorkoutType) = viewModelScope.launch {
        settingsRepository.update {
            val keepTarget = runCatching { TargetType.valueOf(it.workoutTarget) }.getOrNull()
            val target = keepTarget?.takeIf { t -> t in WorkoutMath.targetTypesFor(type) } ?: TargetType.TIME
            it.copy(workoutType = type.name, workoutTarget = target.name)
        }
    }

    fun setTarget(target: TargetType) = viewModelScope.launch {
        settingsRepository.update { it.copy(workoutTarget = target.name) }
    }

    fun setValue(value: Int) = viewModelScope.launch {
        settingsRepository.update {
            val s = it.workoutSetup()
            val v = value.coerceIn(WorkoutMath.targetRange(s.target))
            when (s.target) {
                TargetType.TIME -> it.copy(workoutMinutes = v)
                TargetType.STEPS -> it.copy(workoutSteps = v)
                TargetType.DISTANCE ->
                    if (s.type == WorkoutType.CYCLE) it.copy(cycleDistanceM = v) else it.copy(walkDistanceM = v)
            }
        }
    }

    fun setVoice(on: Boolean) = viewModelScope.launch {
        settingsRepository.update { it.copy(workoutVoice = on) }
    }

    fun start() {
        if (LiveWorkout.state.value != null) return
        if (WorkoutService.hasUnfinished(context)) {
            WorkoutService.restore(context)
            return
        }
        val s = setup.value ?: return
        WorkoutService.start(context, s.type, s.target, s.value, s.voice)
    }

    fun pause() = WorkoutService.send(context, WorkoutService.ACTION_PAUSE)
    fun resume() = WorkoutService.send(context, WorkoutService.ACTION_RESUME)
    fun finish() = WorkoutService.send(context, WorkoutService.ACTION_STOP)

    fun dismissFinished() = LiveWorkout.dismissFinished()
    fun dismissError() = LiveWorkout.dismissError()

    fun delete(id: Long) = viewModelScope.launch { repository.deleteWorkout(id) }

    companion object {
        fun summarise(sessions: List<WorkoutSessionEntity>, today: Long): WorkoutWeek {
            val week = sessions.filter { it.epochDay > today - 7 }
            val days = sessions.map { it.epochDay }.toSet()
            var day = if (today in days) today else today - 1
            var streak = 0
            while (day in days) {
                streak++
                day--
            }
            return WorkoutWeek(
                sessions = week.size,
                seconds = week.sumOf { it.activeSeconds.toLong() },
                distanceM = week.sumOf { it.distanceM },
                kcal = week.sumOf { it.kcal },
                streakDays = streak,
            )
        }

        fun dayLabel(epochDay: Long, today: Long): String = when (epochDay) {
            today -> "Today"
            today - 1 -> "Yesterday"
            else -> LocalDate.ofEpochDay(epochDay).let { "${it.dayOfMonth} ${it.month.name.take(3).lowercase().replaceFirstChar { c -> c.uppercase() }}" }
        }
    }
}
