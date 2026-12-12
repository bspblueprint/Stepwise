package com.stepwise.app.domain

/**
 * Turns raw TYPE_STEP_COUNTER readings into real new steps, safely.
 *
 * The hardware counter is cumulative ("steps since boot" on most phones, "lifetime steps" on
 * some). A wrong guess here once added a phone's whole lifetime count to a day, so every rule
 * below errs on the side of adding too little rather than too much.
 */
object StepCounterMath {
    /** Fastest believable pace: 4 steps a second is a sprint. */
    const val MAX_STEPS_PER_SECOND = 4L

    /** A little slack for the first reading after a short gap. */
    const val SLACK_STEPS = 50L

    /** No real person walks more than this in a day; anything above it is a counter glitch. */
    const val MAX_SENSOR_STEPS_PER_DAY = 100_000

    /** An hour above this is a counter glitch (a fast hour-long run is about 10–12k). */
    const val MAX_SENSOR_STEPS_PER_HOUR = 15_000

    sealed interface Result {
        /** Ignore this reading entirely (it's older than one already counted). */
        data object Stale : Result

        /** Save the reading as the new baseline and add [steps] (may be 0). */
        data class Count(val steps: Long) : Result
    }

    /**
     * @param lastCounter previous saved reading, or -1 if none yet
     * @param counter this reading
     * @param rebooted true if the phone restarted since [lastCounter] was saved
     * @param lastAtMs time of the previous reading, or 0 if unknown
     * @param atMs time of this reading
     */
    fun delta(lastCounter: Long, counter: Long, rebooted: Boolean, lastAtMs: Long, atMs: Long): Result {
        if (counter < 0) return Result.Stale
        // First reading, or a restart: just remember where the counter is. Never add the raw
        // value, because on many phones it is a lifetime total.
        if (lastCounter < 0 || rebooted) return Result.Count(0)
        // Going backwards without a restart means an out-of-order or duplicate reading.
        if (counter < lastCounter) return Result.Stale
        val raw = counter - lastCounter
        if (lastAtMs <= 0 || atMs < lastAtMs) return Result.Count(raw.coerceAtMost(SLACK_STEPS))
        val seconds = (atMs - lastAtMs) / 1000
        val plausible = seconds * MAX_STEPS_PER_SECOND + SLACK_STEPS
        return Result.Count(raw.coerceAtMost(plausible))
    }

    /** Restart check: boot time moved by more than a minute. */
    fun isReboot(lastBootAtMs: Long, bootAtMs: Long): Boolean =
        lastBootAtMs > 0 && kotlin.math.abs(bootAtMs - lastBootAtMs) > 60_000L
}
