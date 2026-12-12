package com.stepwise.app.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface ProfileDao {
    @Query("SELECT * FROM user_profile WHERE id = 1")
    fun observe(): Flow<UserProfileEntity?>

    @Query("SELECT * FROM user_profile WHERE id = 1")
    suspend fun get(): UserProfileEntity?

    @Upsert
    suspend fun upsert(profile: UserProfileEntity)
}

@Dao
interface DailyDao {
    @Query("SELECT * FROM daily_summary WHERE epochDay = :day")
    fun observeDay(day: Long): Flow<DailySummaryEntity?>

    @Query("SELECT * FROM daily_summary WHERE epochDay = :day")
    suspend fun getDay(day: Long): DailySummaryEntity?

    @Query("SELECT * FROM daily_summary WHERE epochDay BETWEEN :from AND :to ORDER BY epochDay")
    fun observeRange(from: Long, to: Long): Flow<List<DailySummaryEntity>>

    @Query("SELECT * FROM daily_summary WHERE epochDay BETWEEN :from AND :to ORDER BY epochDay")
    suspend fun range(from: Long, to: Long): List<DailySummaryEntity>

    @Query("SELECT * FROM daily_summary ORDER BY epochDay")
    suspend fun all(): List<DailySummaryEntity>

    @Query(
        "INSERT OR IGNORE INTO daily_summary (epochDay, hcSteps, sensorSteps, hcDistanceM, hcActiveKcal, stepGoal, updatedAt) " +
            "VALUES (:day, 0, 0, 0, NULL, :goal, :now)"
    )
    suspend fun insertIfMissing(day: Long, goal: Int, now: Long)

    @Query(
        "UPDATE daily_summary SET hcSteps = :steps, hcDistanceM = :distanceM, hcActiveKcal = :activeKcal, " +
            "updatedAt = :now WHERE epochDay = :day"
    )
    suspend fun setHealthConnect(day: Long, steps: Int, distanceM: Double, activeKcal: Double?, now: Long)

    @Query("UPDATE daily_summary SET sensorSteps = sensorSteps + :delta, updatedAt = :now WHERE epochDay = :day")
    suspend fun addSensorSteps(day: Long, delta: Int, now: Long)

    @Query("UPDATE daily_summary SET sensorSteps = 0 WHERE sensorSteps > :max")
    suspend fun clearImplausibleSensor(max: Int)

    /** Rebuilds each day's phone-sensor total from its hourly buckets. */
    @Query(
        "UPDATE daily_summary SET sensorSteps = " +
            "(SELECT COALESCE(SUM(b.sensorSteps), 0) FROM step_bucket b WHERE b.epochDay = daily_summary.epochDay)"
    )
    suspend fun recomputeSensorFromBuckets()

    @Query("UPDATE daily_summary SET stepGoal = :goal WHERE epochDay = :day")
    suspend fun setGoal(day: Long, goal: Int)
}

@Dao
interface BucketDao {
    @Query("SELECT * FROM step_bucket WHERE epochDay = :day ORDER BY hour")
    fun observeDay(day: Long): Flow<List<StepBucketEntity>>

    @Query("SELECT * FROM step_bucket WHERE epochDay = :day ORDER BY hour")
    suspend fun getDay(day: Long): List<StepBucketEntity>

    @Query("INSERT OR IGNORE INTO step_bucket (epochDay, hour, hcSteps, sensorSteps) VALUES (:day, :hour, 0, 0)")
    suspend fun ensure(day: Long, hour: Int)

    @Query("UPDATE step_bucket SET sensorSteps = 0 WHERE sensorSteps > :max")
    suspend fun clearImplausibleSensor(max: Int)

    @Query("UPDATE step_bucket SET hcSteps = :steps WHERE epochDay = :day AND hour = :hour")
    suspend fun setHealthConnect(day: Long, hour: Int, steps: Int)

    @Query("UPDATE step_bucket SET sensorSteps = sensorSteps + :delta WHERE epochDay = :day AND hour = :hour")
    suspend fun addSensorSteps(day: Long, hour: Int, delta: Int)
}

@Dao
interface WeightDao {
    @Query("SELECT * FROM weight_entry ORDER BY measuredAt")
    fun observeAll(): Flow<List<WeightEntryEntity>>

    @Query("SELECT * FROM weight_entry ORDER BY measuredAt")
    suspend fun all(): List<WeightEntryEntity>

    @Insert
    suspend fun insert(entry: WeightEntryEntity): Long

    /** Skips Health Connect records that were already imported (unique hcRecordId). */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(entry: WeightEntryEntity): Long

    @Query("DELETE FROM weight_entry WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface FoodDao {
    @Insert
    suspend fun insert(entry: FoodLogEntity): Long

    /** Null when nothing was logged that day. */
    @Query("SELECT SUM(kcal) FROM food_log WHERE epochDay = :day")
    fun observeTotal(day: Long): Flow<Int?>

    @Query("SELECT epochDay, SUM(kcal) AS total FROM food_log WHERE epochDay BETWEEN :from AND :to GROUP BY epochDay")
    fun observeTotals(from: Long, to: Long): Flow<List<DayTotal>>

    @Query("SELECT epochDay, SUM(kcal) AS total FROM food_log GROUP BY epochDay ORDER BY epochDay")
    suspend fun allTotals(): List<DayTotal>

    @Query("DELETE FROM food_log WHERE id = (SELECT MAX(id) FROM food_log WHERE epochDay = :day)")
    suspend fun deleteLast(day: Long)
}

@Dao
interface WaterDao {
    @Insert
    suspend fun insert(entry: WaterLogEntity): Long

    @Query("SELECT COALESCE(SUM(ml), 0) FROM water_log WHERE epochDay = :day")
    fun observeTotal(day: Long): Flow<Int>

    @Query("SELECT COALESCE(SUM(ml), 0) FROM water_log WHERE epochDay = :day")
    suspend fun total(day: Long): Int

    @Query("DELETE FROM water_log WHERE id = (SELECT MAX(id) FROM water_log WHERE epochDay = :day)")
    suspend fun deleteLast(day: Long)

    @Query("SELECT MAX(loggedAt) FROM water_log WHERE epochDay = :day")
    suspend fun lastLoggedAt(day: Long): Long?

    @Query("SELECT epochDay, SUM(ml) AS total FROM water_log WHERE epochDay BETWEEN :from AND :to GROUP BY epochDay")
    fun observeTotals(from: Long, to: Long): Flow<List<DayTotal>>

    @Query("SELECT epochDay, SUM(ml) AS total FROM water_log GROUP BY epochDay ORDER BY epochDay")
    suspend fun allTotals(): List<DayTotal>
}

@Dao
interface AchievementDao {
    @Query("SELECT * FROM achievement")
    fun observeAll(): Flow<List<AchievementEntity>>

    @Query("SELECT * FROM achievement")
    suspend fun all(): List<AchievementEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun unlock(entry: AchievementEntity): Long

    @Query("DELETE FROM achievement WHERE badgeId NOT IN (:keep)")
    suspend fun deleteNotIn(keep: List<String>)

    @Query("DELETE FROM achievement")
    suspend fun deleteAll()
}

@Dao
interface WorkoutDao {
    @Insert
    suspend fun insert(session: WorkoutSessionEntity): Long

    @Query("SELECT * FROM workout_session ORDER BY startedAt DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<WorkoutSessionEntity>>

    @Query("SELECT * FROM workout_session WHERE epochDay >= :fromDay ORDER BY startedAt DESC")
    fun observeSince(fromDay: Long): Flow<List<WorkoutSessionEntity>>

    @Query("DELETE FROM workout_session WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT * FROM workout_session ORDER BY startedAt")
    suspend fun all(): List<WorkoutSessionEntity>
}
