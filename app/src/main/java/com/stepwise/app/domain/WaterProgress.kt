package com.stepwise.app.domain

import java.time.LocalTime
import kotlin.math.roundToInt

/** How today's water compares with the plan: planned so far vs actually drunk. */
object WaterProgress {

    /**
     * Water that should have been drunk by [now]. In day-plan mode it follows the plan's
     * slots (scaled to [goalMl]); otherwise it grows evenly between the reminder hours.
     */
    fun plannedByNow(
        dayPlan: Boolean,
        now: LocalTime,
        wake: LocalTime,
        startHour: Int,
        endHour: Int,
        goalMl: Int,
    ): Int {
        if (goalMl <= 0) return 0
        return if (dayPlan) {
            val slots = WaterPlan.slots(wake)
            val total = slots.sumOf { it.amountMl }.toDouble()
            val due = slots.filter { !it.time.isAfter(now) }.sumOf { it.amountMl }
            (goalMl * due / total).roundToInt()
        } else {
            val start = startHour * 60
            val end = (endHour * 60).coerceAtLeast(start + 60)
            val minute = now.hour * 60 + now.minute
            val fraction = ((minute - start).toDouble() / (end - start)).coerceIn(0.0, 1.0)
            (goalMl * fraction).roundToInt()
        }
    }

    /** Short status: "On track", "250 ml ahead" or "500 ml behind plan". */
    fun status(consumedMl: Int, plannedMl: Int, goalMl: Int, metric: Boolean): String {
        if (goalMl in 1..consumedMl) return "Goal reached!"
        val diff = consumedMl - plannedMl
        return when {
            diff >= 100 -> "${amount(diff, metric)} ahead of plan"
            diff > -100 -> "On track"
            else -> "${amount(-diff, metric)} behind plan"
        }
    }

    fun isBehind(consumedMl: Int, plannedMl: Int): Boolean = consumedMl - plannedMl <= -100

    private fun amount(ml: Int, metric: Boolean): String =
        if (metric) "$ml ml" else "%.0f fl oz".format(ml / 29.5735)
}
