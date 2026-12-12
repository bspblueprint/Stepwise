package com.stepwise.app.domain

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

enum class WorkoutType(val label: String, val verb: String) {
    WALK("Walk", "Walking"),
    CYCLE("Cycle", "Cycling"),
}

enum class TargetType(val label: String) {
    TIME("Time"),
    STEPS("Steps"),
    DISTANCE("Distance"),
}

/** What a GPS fix should do to the running distance. */
enum class FixVerdict {
    /** Real movement: add the segment and move the anchor. */
    ACCEPT,

    /** Too small to be movement (standing still, GPS wobble): keep the anchor, add nothing. */
    JITTER,

    /** Bad fix (poor accuracy or impossible speed): ignore it. */
    REJECT,
}

/**
 * Pure maths for a live walk or ride. Time is the recommended target: it works the same for
 * walking and cycling, and cycling produces almost no steps.
 */
object WorkoutMath {
    const val MAX_ACCURACY_M = 25f
    const val MIN_SEGMENT_M = 3.0
    private const val EARTH_RADIUS_M = 6_371_000.0

    fun targetTypesFor(type: WorkoutType): List<TargetType> = when (type) {
        WorkoutType.WALK -> listOf(TargetType.TIME, TargetType.STEPS, TargetType.DISTANCE)
        WorkoutType.CYCLE -> listOf(TargetType.TIME, TargetType.DISTANCE)
    }

    /** Target value units: minutes for TIME, steps for STEPS, metres for DISTANCE. */
    fun defaultTarget(type: WorkoutType, target: TargetType): Int = when (target) {
        TargetType.TIME -> 60
        TargetType.STEPS -> 6_000
        TargetType.DISTANCE -> if (type == WorkoutType.CYCLE) 15_000 else 5_000
    }

    fun increment(type: WorkoutType, target: TargetType): Int = when (target) {
        TargetType.TIME -> 5
        TargetType.STEPS -> 500
        TargetType.DISTANCE -> if (type == WorkoutType.CYCLE) 1_000 else 500
    }

    fun targetRange(target: TargetType): IntRange = when (target) {
        TargetType.TIME -> 5..240
        TargetType.STEPS -> 500..40_000
        TargetType.DISTANCE -> 500..150_000
    }

    fun quickPicks(type: WorkoutType, target: TargetType): List<Int> = when (target) {
        TargetType.TIME -> listOf(30, 45, 60, 90)
        TargetType.STEPS -> listOf(4_000, 6_000, 8_000, 10_000)
        TargetType.DISTANCE ->
            if (type == WorkoutType.CYCLE) listOf(10_000, 15_000, 20_000, 30_000) else listOf(3_000, 5_000, 6_000, 8_000)
    }

    fun targetText(target: TargetType, value: Int): String = when (target) {
        TargetType.TIME -> if (value % 60 == 0 && value >= 60) "${value / 60} h" else "$value min"
        TargetType.STEPS -> "${Units.steps(value)} steps"
        TargetType.DISTANCE -> km(value.toDouble())
    }

    /** 0.0 at the start, 1.0 when the target is reached, above 1.0 for extra. */
    fun progress(target: TargetType, value: Int, activeSeconds: Long, steps: Int, distanceM: Double): Double {
        if (value <= 0) return 0.0
        return when (target) {
            TargetType.TIME -> activeSeconds / (value * 60.0)
            TargetType.STEPS -> steps / value.toDouble()
            TargetType.DISTANCE -> distanceM / value
        }.coerceAtLeast(0.0)
    }

    /** Highest 25 % milestone crossed between two progress values, or null. */
    fun milestoneCrossed(before: Double, after: Double): Int? {
        val b = (before * 4).toInt().coerceAtMost(4)
        val a = (after * 4).toInt().coerceAtMost(4)
        return if (a > b && a >= 1) a * 25 else null
    }

    /** Seconds left at the current rate, or null if it can't be estimated yet. */
    fun secondsToGo(target: TargetType, value: Int, activeSeconds: Long, steps: Int, distanceM: Double): Long? {
        val p = progress(target, value, activeSeconds, steps, distanceM)
        if (p >= 1.0) return 0
        if (target == TargetType.TIME) return value * 60L - activeSeconds
        if (p <= 0.02 || activeSeconds < 60) return null
        return (activeSeconds * (1.0 - p) / p).roundToInt().toLong()
    }

    fun haversineM(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2).let { it * it } +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).let { it * it }
        return 2 * EARTH_RADIUS_M * asin(sqrt(a.coerceIn(0.0, 1.0)))
    }

    /** Top believable speed in m/s: a brisk run on foot, a fast descent on a bike. */
    fun maxSpeedMs(type: WorkoutType): Double = if (type == WorkoutType.CYCLE) 22.0 else 5.0

    fun judgeFix(type: WorkoutType, accuracyM: Float, segmentM: Double, segmentSeconds: Double): FixVerdict {
        if (accuracyM <= 0f || accuracyM > MAX_ACCURACY_M) return FixVerdict.REJECT
        if (segmentM < maxOf(MIN_SEGMENT_M, accuracyM * 0.5)) return FixVerdict.JITTER
        if (segmentSeconds <= 0) return FixVerdict.REJECT
        return if (segmentM / segmentSeconds > maxSpeedMs(type)) FixVerdict.REJECT else FixVerdict.ACCEPT
    }

    /**
     * Walking distance: the larger of GPS and steps x stride. Both only ever grow, so the result
     * never jumps down (GPS reads low while it warms up; steps undercount a long stride).
     */
    fun walkDistanceM(gpsM: Double, steps: Int, strideM: Double): Double = maxOf(gpsM, steps * strideM)

    /**
     * Net MET for the last few seconds at [kmh]. Standing still burns nothing extra, so calories
     * are added second by second and the total can only go up.
     */
    fun netMet(type: WorkoutType, kmh: Double): Double = when (type) {
        WorkoutType.CYCLE -> if (kmh < 3) 0.0 else cyclingMet(kmh) - 1.0
        WorkoutType.WALK -> if (kmh < 1) 0.0 else CalorieEngine.metForSpeed(kmh) - 1.0
    }

    /** Active kcal for [seconds] at [kmh]. */
    fun kcalFor(type: WorkoutType, weightKg: Double, kmh: Double, seconds: Double): Double =
        if (weightKg <= 0 || seconds <= 0) 0.0 else netMet(type, kmh) * weightKg * seconds / 3600.0

    fun speedKmh(distanceM: Double, seconds: Long): Double =
        if (seconds <= 0) 0.0 else distanceM / seconds * 3.6

    /** Compendium of Physical Activities, leisure cycling by speed. */
    fun cyclingMet(kmh: Double): Double = when {
        kmh < 10 -> 3.5
        kmh < 16 -> 4.0
        kmh < 19.3 -> 6.8
        kmh < 22.5 -> 8.0
        kmh < 25.7 -> 10.0
        else -> 12.0
    }

    /**
     * Net active kcal ((MET - 1) x kg x hours), the same basis as the rest of the app, so
     * resting burn is never counted twice.
     */
    fun activeKcal(type: WorkoutType, weightKg: Double, activeSeconds: Long, distanceM: Double): Double {
        if (activeSeconds <= 0 || weightKg <= 0) return 0.0
        val kmh = speedKmh(distanceM, activeSeconds)
        val met = when (type) {
            WorkoutType.CYCLE -> cyclingMet(kmh)
            WorkoutType.WALK -> if (distanceM <= 0) 3.5 else CalorieEngine.metForSpeed(kmh)
        }
        return (met - 1.0) * weightKg * activeSeconds / 3600.0
    }

    /** "5:42 /km", or "--" when there's not enough distance yet. */
    fun pace(distanceM: Double, seconds: Long): String {
        if (distanceM < 50 || seconds <= 0) return "--"
        val secPerKm = (seconds / (distanceM / 1000.0)).roundToInt()
        if (secPerKm >= 60 * 60) return "--"
        return "%d:%02d /km".format(secPerKm / 60, secPerKm % 60)
    }

    /** "8:05" or "1:02:09". */
    fun clock(seconds: Long): String {
        val s = seconds.coerceAtLeast(0)
        val h = s / 3600
        val m = (s % 3600) / 60
        val sec = s % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
    }

    fun km(distanceM: Double): String =
        if (distanceM < 10_000) "%.2f km".format(distanceM / 1000) else "%.1f km".format(distanceM / 1000)

    /** Spoken coaching line for a milestone. */
    fun milestoneLine(name: String?, type: WorkoutType, percent: Int, summary: String): String {
        val who = name?.takeIf { it.isNotBlank() }?.let { "$it, " } ?: ""
        return when (percent) {
            25 -> "${who}a quarter done. $summary. Nice and steady."
            50 -> "${who}halfway there! $summary. Keep it going."
            75 -> "${who}three quarters done. $summary. Almost there!"
            else -> "${who}target reached! $summary. Great ${if (type == WorkoutType.CYCLE) "ride" else "walk"}!"
        }
    }
}
