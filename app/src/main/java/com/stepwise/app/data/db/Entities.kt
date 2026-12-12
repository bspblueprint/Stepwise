package com.stepwise.app.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.stepwise.app.domain.Sex
import com.stepwise.app.domain.StepCounterMath

@Entity(tableName = "user_profile")
data class UserProfileEntity(
    @PrimaryKey val id: Int = 1,
    val birthYear: Int,
    val sex: Sex,
    val heightCm: Double,
    val startWeightKg: Double,
    val goalWeightKg: Double,
    val weeklyLossKg: Double,
    val strideCmOverride: Double? = null,
    val createdAt: Long,
)

/**
 * One row per local day. Health Connect and the phone sensor are stored separately;
 * the app shows the larger of the two so steps are never added twice.
 */
@Entity(tableName = "daily_summary")
data class DailySummaryEntity(
    @PrimaryKey val epochDay: Long,
    val hcSteps: Int = 0,
    val sensorSteps: Int = 0,
    val hcDistanceM: Double = 0.0,
    val hcActiveKcal: Double? = null,
    val stepGoal: Int,
    val updatedAt: Long,
)

/**
 * Health Connect and the phone's own step sensor count the same steps, so the day shows the
 * larger of the two: Health Connect can lag behind by several minutes, and the live phone count
 * must never make the number jump down when it catches up. An impossible sensor value (from a
 * counter glitch) is ignored completely.
 */
private val DailySummaryEntity.saneSensorSteps: Int
    get() = if (sensorSteps in 0..StepCounterMath.MAX_SENSOR_STEPS_PER_DAY) sensorSteps else 0
val DailySummaryEntity.steps: Int get() = maxOf(hcSteps, saneSensorSteps)
val DailySummaryEntity.usesHealthConnect: Boolean get() = hcSteps > 0 && hcSteps >= saneSensorSteps

@Entity(tableName = "step_bucket", primaryKeys = ["epochDay", "hour"])
data class StepBucketEntity(
    val epochDay: Long,
    val hour: Int,
    val hcSteps: Int = 0,
    val sensorSteps: Int = 0,
)

val StepBucketEntity.steps: Int
    get() = maxOf(hcSteps, if (sensorSteps in 0..StepCounterMath.MAX_SENSOR_STEPS_PER_HOUR) sensorSteps else 0)

@Entity(
    tableName = "weight_entry",
    indices = [Index(value = ["hcRecordId"], unique = true), Index(value = ["measuredAt"])],
)
data class WeightEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val measuredAt: Long,
    val epochDay: Long,
    val weightKg: Double,
    val source: String,
    val hcRecordId: String? = null,
)

@Entity(tableName = "food_log", indices = [Index(value = ["epochDay"])])
data class FoodLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val epochDay: Long,
    val loggedAt: Long,
    val kcal: Int,
    val label: String? = null,
)

@Entity(tableName = "water_log", indices = [Index(value = ["epochDay"])])
data class WaterLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val epochDay: Long,
    val loggedAt: Long,
    val ml: Int,
)

@Entity(tableName = "achievement")
data class AchievementEntity(
    @PrimaryKey val badgeId: String,
    val unlockedAt: Long,
)

/** Result row for per-day SUM queries. */
data class DayTotal(val epochDay: Long, val total: Int)

/** One finished walk or ride. Type and target are stored as enum names. */
@Entity(tableName = "workout_session", indices = [Index("epochDay")])
data class WorkoutSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: String,
    val targetType: String,
    val targetValue: Int,
    val startedAt: Long,
    val endedAt: Long,
    val epochDay: Long,
    val activeSeconds: Int,
    val steps: Int,
    val distanceM: Double,
    val kcal: Double,
    val avgSpeedKmh: Double,
    val reachedTarget: Boolean,
)
