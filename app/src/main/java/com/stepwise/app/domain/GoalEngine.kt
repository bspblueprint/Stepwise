package com.stepwise.app.domain

import kotlin.math.roundToInt

object GoalEngine {
    const val MIN_STEP_GOAL = 3_000
    const val MAX_STEP_GOAL = 15_000

    /**
     * Weekly adaptive step goal from the last 7 complete days.
     * Hit 5+ days -> raise (max +1,000). Hit 2 or fewer -> ease off. Otherwise keep.
     */
    fun adaptStepGoal(last7: List<Int>, current: Int): Int {
        if (last7.size < 5) return current
        val median = median(last7)
        val hits = last7.count { it >= current }
        val next = when {
            hits >= 5 -> minOf(median * 1.10, current + 1_000.0)
            hits <= 2 -> maxOf(median * 1.05, MIN_STEP_GOAL.toDouble()).coerceAtMost(current.toDouble())
            else -> current.toDouble()
        }
        return roundTo250(next).coerceIn(MIN_STEP_GOAL, MAX_STEP_GOAL)
    }

    fun median(values: List<Int>): Double {
        val sorted = values.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) {
            sorted[mid].toDouble()
        } else {
            (sorted[mid - 1] + sorted[mid]) / 2.0
        }
    }

    fun roundTo250(value: Double): Int = ((value / 250.0).roundToInt() * 250)

    /**
     * Trailing moving average over [windowDays] days. A point is drawn only for days that
     * have a weigh-in and at least [minEntries] entries inside the window.
     */
    fun movingAverage(
        entries: List<WeightPoint>,
        windowDays: Int = 7,
        minEntries: Int = 3,
    ): List<WeightPoint> {
        val sorted = entries.sortedBy { it.epochDay }
        val days = sorted.map { it.epochDay }.distinct()
        return days.mapNotNull { day ->
            val window = sorted.filter { it.epochDay in (day - windowDays + 1)..day }
            if (window.size >= minEntries) WeightPoint(day, window.map { it.kg }.average()) else null
        }
    }
}
