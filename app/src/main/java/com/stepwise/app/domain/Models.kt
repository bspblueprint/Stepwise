package com.stepwise.app.domain

enum class Sex { MALE, FEMALE, UNSPECIFIED }

enum class ActivityLevel(val label: String, val startingSteps: Int) {
    SEDENTARY("Mostly sitting", 5_000),
    LIGHT("Lightly active", 7_000),
    MODERATE("Moderately active", 8_500),
    ACTIVE("Very active", 10_000),
}

/** Daily targets derived from the user's profile. All values in kcal. */
data class GoalPlan(
    val bmr: Int,
    val baselineBurn: Int,
    val activeKcalGoal: Int,
    val deficitGoal: Int,
    val intakeTarget: Int,
    val weeksToGoal: Int?,
)

/** One merged day of activity, ready for the UI and the engines. */
data class DayView(
    val epochDay: Long,
    val steps: Int,
    val stepGoal: Int,
    val distanceM: Double,
    val activeKcal: Double,
    val intakeKcal: Int?,
    val waterMl: Int,
)

data class WeightPoint(val epochDay: Long, val kg: Double)

data class DayResult(val epochDay: Long, val steps: Int, val goal: Int) {
    val met: Boolean get() = goal > 0 && steps >= goal
}

data class StreakInfo(val current: Int, val best: Int)

data class LevelInfo(val level: Int, val xp: Int, val xpIntoLevel: Int, val xpForNextLevel: Int)
