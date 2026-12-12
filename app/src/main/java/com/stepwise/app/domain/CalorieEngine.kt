package com.stepwise.app.domain

import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Energy maths. Baseline burn (BMR x 1.2) and step burn are kept separate so
 * activity is never counted twice.
 */
object CalorieEngine {
    const val KCAL_PER_KG = 7_700.0

    /** Typical walking cadence, used to turn steps into walking time. */
    const val CADENCE_SPM = 105.0

    /** Mifflin-St Jeor. "Unspecified" uses the midpoint of the male and female constants. */
    fun bmr(weightKg: Double, heightCm: Double, ageYears: Int, sex: Sex): Double {
        val s = when (sex) {
            Sex.MALE -> 5.0
            Sex.FEMALE -> -161.0
            Sex.UNSPECIFIED -> -78.0
        }
        return 10.0 * weightKg + 6.25 * heightCm - 5.0 * ageYears + s
    }

    fun strideMeters(heightCm: Double, sex: Sex, overrideCm: Double? = null): Double {
        if (overrideCm != null && overrideCm > 0) return overrideCm / 100.0
        val factor = if (sex == Sex.FEMALE) 0.413 else 0.415
        return heightCm * factor / 100.0
    }

    fun walkingSpeedKmh(strideM: Double): Double = strideM * CADENCE_SPM * 60.0 / 1000.0

    /** MET values for walking speeds (Compendium of Physical Activities). */
    fun metForSpeed(kmh: Double): Double = when {
        kmh < 2.5 -> 2.3
        kmh < 4.0 -> 2.8
        kmh < 5.2 -> 3.5
        kmh < 6.0 -> 4.3
        kmh < 7.0 -> 5.0
        else -> 7.0
    }

    /** Net active kcal for [steps]: (MET - 1) x kg x hours. Resting burn is already in BMR. */
    fun netStepKcal(steps: Int, strideM: Double, weightKg: Double): Double {
        if (steps <= 0 || weightKg <= 0) return 0.0
        val hours = steps / CADENCE_SPM / 60.0
        val met = metForSpeed(walkingSpeedKmh(strideM))
        return (met - 1.0) * weightKg * hours
    }

    /** Estimated brisk-walking minutes: hours with 1,000+ steps, at about 100 steps per minute. */
    fun activeMinutes(hourlySteps: List<Int>): Int =
        hourlySteps.filter { it >= 1_000 }.sumOf { min(60, it / 100) }

    fun intakeFloor(sex: Sex): Int = when (sex) {
        Sex.MALE -> 1_500
        Sex.FEMALE -> 1_200
        Sex.UNSPECIFIED -> 1_350
    }

    /** Lowest goal weight that keeps BMI at 18.5 or above. */
    fun minHealthyWeightKg(heightCm: Double): Double = 18.5 * (heightCm / 100.0).pow(2)

    /** Daily deficit for the chosen pace: 300-750 kcal and never more than 1% of body weight a week. */
    fun deficitGoal(weeklyLossKg: Double, weightKg: Double): Int {
        val wanted = weeklyLossKg * KCAL_PER_KG / 7.0
        val maxSafe = 0.01 * weightKg * KCAL_PER_KG / 7.0
        return wanted.coerceIn(300.0, 750.0).coerceAtMost(maxSafe).roundToInt()
    }

    fun plan(
        weightKg: Double,
        heightCm: Double,
        ageYears: Int,
        sex: Sex,
        weeklyLossKg: Double,
        goalWeightKg: Double,
        stepGoal: Int,
        strideM: Double,
    ): GoalPlan {
        val bmr = bmr(weightKg, heightCm, ageYears, sex)
        val baseline = 1.2 * bmr
        val activeGoal = netStepKcal(stepGoal, strideM, weightKg)
        val losing = goalWeightKg < weightKg - 0.1
        val wantedDeficit = if (losing) deficitGoal(weeklyLossKg, weightKg) else 0
        val intake = max(intakeFloor(sex), (baseline + activeGoal - wantedDeficit).roundToInt())
        val deficit = (baseline + activeGoal - intake).roundToInt().coerceAtLeast(0)
        val weeks = if (losing && deficit > 0) {
            ceil((weightKg - goalWeightKg) * KCAL_PER_KG / (deficit * 7.0)).toInt()
        } else {
            null
        }
        return GoalPlan(
            bmr = bmr.roundToInt(),
            baselineBurn = baseline.roundToInt(),
            activeKcalGoal = activeGoal.roundToInt(),
            deficitGoal = deficit,
            intakeTarget = intake,
            weeksToGoal = weeks,
        )
    }

    /** Deficit for a day, or null when nothing was logged. */
    fun dayDeficit(baselineBurn: Int, activeKcal: Double, intakeKcal: Int?): Int? =
        intakeKcal?.let { (baselineBurn + activeKcal - it).roundToInt() }
}
