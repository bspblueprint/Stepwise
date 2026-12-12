package com.stepwise.app.domain

import java.time.LocalDateTime
import java.time.LocalTime

enum class SlotKind { WAKE, MORNING, AFTERNOON, EVENING, SIPS }

data class WaterSlot(val time: LocalTime, val amountMl: Int, val kind: SlotKind) {
    /** Short label for widgets and notifications. */
    val label: String
        get() = when (kind) {
            SlotKind.WAKE -> "Wake-up water"
            SlotKind.MORNING -> "Morning glass"
            SlotKind.AFTERNOON -> "Afternoon glass"
            SlotKind.EVENING -> "Evening glass"
            SlotKind.SIPS -> "Last sips"
        }

    /** How much, in words. */
    val amountText: String
        get() = when (kind) {
            SlotKind.WAKE -> "2 glasses"
            SlotKind.SIPS -> "just a few sips"
            else -> "a glass"
        }
}

/**
 * The day plan, about 16 waking hours:
 *  - wake up: 1–2 glasses
 *  - morning (8–12): 1 glass every hour
 *  - afternoon (12–5 pm): 1 glass every 1–1.5 hours
 *  - evening (5–8 pm): 2 glasses
 *  - after 8 pm: just a few sips, so you don't have to get up at night
 */
object WaterPlan {
    val WAKE_CHOICES: List<LocalTime> = listOf(LocalTime.of(6, 0), LocalTime.of(6, 30), LocalTime.of(7, 0))

    fun slots(wake: LocalTime = LocalTime.of(6, 30)): List<WaterSlot> = listOf(
        WaterSlot(wake.plusMinutes(10), 500, SlotKind.WAKE),
        WaterSlot(LocalTime.of(8, 0), 250, SlotKind.MORNING),
        WaterSlot(LocalTime.of(9, 0), 250, SlotKind.MORNING),
        WaterSlot(LocalTime.of(10, 0), 250, SlotKind.MORNING),
        WaterSlot(LocalTime.of(11, 0), 250, SlotKind.MORNING),
        WaterSlot(LocalTime.of(12, 30), 250, SlotKind.AFTERNOON),
        WaterSlot(LocalTime.of(13, 45), 250, SlotKind.AFTERNOON),
        WaterSlot(LocalTime.of(15, 0), 250, SlotKind.AFTERNOON),
        WaterSlot(LocalTime.of(16, 15), 250, SlotKind.AFTERNOON),
        WaterSlot(LocalTime.of(17, 30), 250, SlotKind.EVENING),
        WaterSlot(LocalTime.of(19, 0), 250, SlotKind.EVENING),
        WaterSlot(LocalTime.of(20, 30), 100, SlotKind.SIPS),
    )

    fun totalMl(wake: LocalTime = LocalTime.of(6, 30)): Int = slots(wake).sumOf { it.amountMl }

    /** The next slot strictly after [now]; after the last slot it is tomorrow's wake-up slot. */
    fun next(now: LocalDateTime, wake: LocalTime): Pair<LocalDateTime, WaterSlot> {
        val today = now.toLocalDate()
        val plan = slots(wake)
        plan.firstOrNull { today.atTime(it.time).isAfter(now) }?.let { return today.atTime(it.time) to it }
        val first = plan.first()
        return today.plusDays(1).atTime(first.time) to first
    }

    fun wakeFromMinutes(minutes: Int): LocalTime =
        LocalTime.of((minutes / 60).coerceIn(5, 8), (minutes % 60).coerceIn(0, 59))
}
