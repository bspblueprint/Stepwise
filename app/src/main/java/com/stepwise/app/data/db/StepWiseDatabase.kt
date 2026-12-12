package com.stepwise.app.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        UserProfileEntity::class,
        DailySummaryEntity::class,
        StepBucketEntity::class,
        WeightEntryEntity::class,
        FoodLogEntity::class,
        WaterLogEntity::class,
        AchievementEntity::class,
        WorkoutSessionEntity::class,
    ],
    version = 2,
    exportSchema = true,
)
abstract class StepWiseDatabase : RoomDatabase() {
    abstract fun profileDao(): ProfileDao
    abstract fun dailyDao(): DailyDao
    abstract fun bucketDao(): BucketDao
    abstract fun weightDao(): WeightDao
    abstract fun foodDao(): FoodDao
    abstract fun waterDao(): WaterDao
    abstract fun achievementDao(): AchievementDao
    abstract fun workoutDao(): WorkoutDao

    companion object {
        /** v2 adds workout sessions. Existing data is kept. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `workout_session` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `type` TEXT NOT NULL, " +
                        "`targetType` TEXT NOT NULL, `targetValue` INTEGER NOT NULL, `startedAt` INTEGER NOT NULL, " +
                        "`endedAt` INTEGER NOT NULL, `epochDay` INTEGER NOT NULL, `activeSeconds` INTEGER NOT NULL, " +
                        "`steps` INTEGER NOT NULL, `distanceM` REAL NOT NULL, `kcal` REAL NOT NULL, " +
                        "`avgSpeedKmh` REAL NOT NULL, `reachedTarget` INTEGER NOT NULL)"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_workout_session_epochDay` ON `workout_session` (`epochDay`)")
            }
        }
    }
}
