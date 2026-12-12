package com.stepwise.app.domain

import java.time.LocalDateTime
import java.time.LocalTime

object ReminderMath {

    /**
     * Next water reminder after [now], every [intervalMin] minutes between [startHour]:00 and
     * [endHour]:00. Before the window it fires at the start; past the window it moves to the
     * next day's start.
     */
    fun nextWaterReminder(now: LocalDateTime, intervalMin: Int, startHour: Int, endHour: Int): LocalDateTime {
        val start = LocalTime.of(startHour.coerceIn(0, 23), 0)
        val end = LocalTime.of(endHour.coerceIn(0, 23), 0)
        val todayStart = now.toLocalDate().atTime(start)
        if (now.isBefore(todayStart)) return todayStart

        val candidate = now.plusMinutes(intervalMin.coerceAtLeast(15).toLong())
        val sameDay = candidate.toLocalDate() == now.toLocalDate()
        return if (sameDay && !candidate.toLocalTime().isAfter(end)) {
            candidate
        } else {
            now.toLocalDate().plusDays(1).atTime(start)
        }
    }

    fun isInsideWindow(time: LocalTime, startHour: Int, endHour: Int): Boolean =
        !time.isBefore(LocalTime.of(startHour, 0)) && !time.isAfter(LocalTime.of(endHour, 0))
}
