package com.stepwise.app.domain

import kotlin.math.ceil
import kotlin.math.roundToInt

data class BadgeStats(
    val bestDaySteps: Int = 0,
    val goalDays: Int = 0,
    val bestStreak: Int = 0,
    val totalSteps: Long = 0,
    val totalDistanceKm: Double = 0.0,
    val weighIns: Int = 0,
    val lostKg: Double = 0.0,
    val targetLossKg: Double = 0.0,
    val waterGoalDays: Int = 0,
)

class Badge(
    val id: String,
    val title: String,
    val description: String,
    private val rawProgress: (BadgeStats) -> Double,
) {
    fun progress(stats: BadgeStats): Double = rawProgress(stats).coerceIn(0.0, 1.0)
}

object MotivationEngine {

    val BADGES: List<Badge> = listOf(
        Badge("first_goal", "First goal", "Hit your step goal once") { it.goalDays / 1.0 },
        Badge("ten_k", "10K day", "Walk 10,000 steps in one day") { it.bestDaySteps / 10_000.0 },
        Badge("streak_3", "On a roll", "Reach a 3-day goal streak") { it.bestStreak / 3.0 },
        Badge("streak_7", "Week warrior", "Reach a 7-day goal streak") { it.bestStreak / 7.0 },
        Badge("streak_30", "Habit formed", "Reach a 30-day goal streak") { it.bestStreak / 30.0 },
        Badge("km_100", "100 km club", "Walk 100 km in total") { it.totalDistanceKm / 100.0 },
        Badge("steps_500k", "Half a million", "Walk 500,000 steps in total") { it.totalSteps / 500_000.0 },
        Badge("first_weigh", "Starting line", "Log your first weigh-in") { it.weighIns / 1.0 },
        Badge("lost_1", "First kilo", "Trend weight down by 1 kg") { it.lostKg / 1.0 },
        Badge("lost_5", "Five down", "Trend weight down by 5 kg") { it.lostKg / 5.0 },
        Badge("halfway", "Halfway there", "Reach half of your weight-loss goal") {
            if (it.targetLossKg > 0) it.lostKg / (it.targetLossKg / 2.0) else 0.0
        },
        Badge("hydrated", "Hydrated", "Hit your water goal on 7 days") { it.waterGoalDays / 7.0 },
    )

    /** Monday-based week index for an epoch day (epoch day 0 was a Thursday). */
    fun weekIndex(epochDay: Long): Long = Math.floorDiv(epochDay + 3, 7L)

    /**
     * Goal streaks with one automatic "freeze" per Monday-to-Sunday week.
     * Today counts only once the goal is met; an unfinished today never breaks the streak.
     */
    fun streak(days: List<DayResult>, today: Long): StreakInfo {
        if (days.isEmpty()) return StreakInfo(0, 0)
        val byDay = days.associateBy { it.epochDay }
        val earliest = days.minOf { it.epochDay }
        val todayMet = byDay[today]?.met == true

        // Current streak, walking backwards.
        var current = 0
        val frozenWeeks = mutableSetOf<Long>()
        var day = if (todayMet) today else today - 1
        while (day >= earliest) {
            if (byDay[day]?.met == true) {
                current++
            } else {
                val week = weekIndex(day)
                if (current > 0 && week !in frozenWeeks && byDay[day - 1]?.met == true) {
                    frozenWeeks += week
                } else {
                    break
                }
            }
            day--
        }

        // Best streak, walking forwards.
        var best = 0
        var run = 0
        val usedFreeze = mutableSetOf<Long>()
        day = earliest
        val last = if (todayMet) today else today - 1
        while (day <= last) {
            if (byDay[day]?.met == true) {
                run++
                if (run > best) best = run
            } else {
                val week = weekIndex(day)
                if (run > 0 && week !in usedFreeze && byDay[day + 1]?.met == true) {
                    usedFreeze += week
                } else {
                    run = 0
                }
            }
            day++
        }
        return StreakInfo(current = current, best = maxOf(best, current))
    }

    fun xp(totalSteps: Long, goalDays: Int, loggingDays: Int): Int =
        (totalSteps / 100L).toInt() + goalDays * 50 + loggingDays * 20

    /** Level n starts at 250 x n x (n - 1) XP: 0, 500, 1,500, 3,000, ... */
    fun xpForLevel(level: Int): Int = 250 * level * (level - 1)

    fun level(xp: Int): LevelInfo {
        var level = 1
        while (xp >= xpForLevel(level + 1)) level++
        val start = xpForLevel(level)
        val next = xpForLevel(level + 1)
        return LevelInfo(level = level, xp = xp, xpIntoLevel = xp - start, xpForNextLevel = next - start)
    }

    /** One short, positive line for the dashboard. */
    fun banner(steps: Int, goal: Int, hour: Int, streak: Int): String {
        val remaining = goal - steps
        return when {
            goal <= 0 -> "Every step counts. Let's get moving."
            remaining <= 0 -> "Goal done: ${"%,d".format(steps)} steps today. Nice work!"
            remaining <= 2_500 && hour >= 12 -> {
                val minutes = ceil(remaining / 100.0).toInt()
                "You're ${"%,d".format(remaining)} steps from your goal. A $minutes-minute walk does it."
            }
            hour < 11 && steps < goal * 0.2 -> "Good morning! A short walk now makes the evening easier."
            streak >= 3 -> "$streak-day streak. Keep it going today!"
            else -> {
                val percent = (steps * 100.0 / goal).roundToInt()
                "$percent% of today's goal so far. Every walk counts."
            }
        }
    }
}
