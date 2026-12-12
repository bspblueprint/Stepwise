package com.stepwise.app.workout

import com.stepwise.app.data.db.WorkoutSessionEntity
import com.stepwise.app.domain.TargetType
import com.stepwise.app.domain.WorkoutMath
import com.stepwise.app.domain.WorkoutType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class GpsStatus(val label: String) {
    OFF("GPS off"),
    SEARCHING("Finding GPS…"),
    GOOD("GPS good"),
    WEAK("GPS weak"),
}

/** Everything the screen and the notification show while a walk or ride is running. */
data class LiveWorkoutState(
    val type: WorkoutType,
    val target: TargetType,
    val targetValue: Int,
    val startedAt: Long,
    val activeSeconds: Long,
    val paused: Boolean,
    val steps: Int,
    val distanceM: Double,
    val currentSpeedKmh: Double,
    val kcal: Double,
    val gps: GpsStatus,
) {
    val progress: Double get() = WorkoutMath.progress(target, targetValue, activeSeconds, steps, distanceM)
    val reached: Boolean get() = progress >= 1.0
    val avgSpeedKmh: Double get() = WorkoutMath.speedKmh(distanceM, activeSeconds)
    val secondsToGo: Long? get() = WorkoutMath.secondsToGo(target, targetValue, activeSeconds, steps, distanceM)

    /** Short spoken/notification summary, e.g. "30 minutes, 3,100 steps, 2.4 km". */
    fun spokenSummary(): String {
        val minutes = activeSeconds / 60
        val parts = mutableListOf("$minutes minute${if (minutes == 1L) "" else "s"}")
        if (type == WorkoutType.WALK && steps > 0) parts += "%,d steps".format(steps)
        if (distanceM >= 100) parts += "%.1f kilometres".format(distanceM / 1000)
        return parts.joinToString(", ")
    }
}

/** A workout that just ended, for the summary card. [session] is null if it was too short to save. */
data class FinishedWorkout(val session: WorkoutSessionEntity?, val type: WorkoutType, val activeSeconds: Long)

/** Process-wide live state, written by [WorkoutService] and read by the UI. */
object LiveWorkout {
    internal val mutableState = MutableStateFlow<LiveWorkoutState?>(null)
    val state: StateFlow<LiveWorkoutState?> = mutableState.asStateFlow()

    internal val mutableFinished = MutableStateFlow<FinishedWorkout?>(null)
    val finished: StateFlow<FinishedWorkout?> = mutableFinished.asStateFlow()

    internal val mutableError = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = mutableError.asStateFlow()

    fun dismissFinished() {
        mutableFinished.value = null
    }

    fun dismissError() {
        mutableError.value = null
    }
}
