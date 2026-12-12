package com.stepwise.app.data

import android.content.Context
import android.os.SystemClock
import com.stepwise.app.data.account.AccountManager
import com.stepwise.app.data.db.AchievementEntity
import com.stepwise.app.data.db.DailySummaryEntity
import com.stepwise.app.data.db.DayTotal
import com.stepwise.app.data.db.FoodLogEntity
import com.stepwise.app.data.db.StepBucketEntity
import com.stepwise.app.data.db.DatabaseHolder
import com.stepwise.app.data.db.UserProfileEntity
import com.stepwise.app.data.db.WaterLogEntity
import com.stepwise.app.data.db.WeightEntryEntity
import com.stepwise.app.data.db.WorkoutSessionEntity
import com.stepwise.app.data.db.steps
import com.stepwise.app.data.db.usesHealthConnect
import com.stepwise.app.data.health.HcStatus
import com.stepwise.app.data.health.HealthConnectManager
import com.stepwise.app.data.sensor.SensorPrefs
import com.stepwise.app.data.settings.SettingsRepository
import com.stepwise.app.domain.Badge
import com.stepwise.app.domain.BadgeStats
import com.stepwise.app.domain.CalorieEngine
import com.stepwise.app.domain.DayResult
import com.stepwise.app.domain.DayView
import com.stepwise.app.domain.GoalEngine
import com.stepwise.app.domain.MotivationEngine
import com.stepwise.app.domain.StepCounterMath
import com.stepwise.app.domain.WaterPlan
import com.stepwise.app.domain.WaterProgress
import com.stepwise.app.domain.WeightPoint
import com.stepwise.app.reminder.WaterReminderScheduler
import com.stepwise.app.widget.DroppyFrames
import com.stepwise.app.work.Notifications
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.OutputStream
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

data class WidgetSnapshot(
    val steps: Int,
    val stepGoal: Int,
    val activeKcal: Int,
    val activeKcalGoal: Int,
    val waterMl: Int,
    val waterGoalMl: Int,
    val metric: Boolean,
    val nextWaterReminder: String?,
    /** Droppy's animated scene on the water widget, or null for the calm glass. */
    val waterScene: DroppyFrames.Scene? = null,
    val pendingWaterLabel: String = "",
    val pendingWaterMl: Int = 250,
    val skipLevel: Int = 0,
    /** Water that should have been drunk by now, following the plan. */
    val plannedByNowMl: Int = 0,
    /** Set for ~1.5 s after a quick +250/+500: play the shaking-glass animation from this level. */
    val shakeFromMl: Int? = null,
)

/** Merges a stored day with logs into the numbers the UI shows. */
fun mergeDay(
    row: DailySummaryEntity?,
    epochDay: Long,
    defaultGoal: Int,
    strideM: Double,
    weightKg: Double,
    intakeKcal: Int?,
    waterMl: Int,
): DayView {
    val steps = row?.steps ?: 0
    val useHc = row?.usesHealthConnect == true
    val distance = if (useHc && row != null && row.hcDistanceM > 0) row.hcDistanceM else steps * strideM
    val measuredKcal = if (useHc) row?.hcActiveKcal?.takeIf { it > 0 } else null
    return DayView(
        epochDay = epochDay,
        steps = steps,
        stepGoal = row?.stepGoal ?: defaultGoal,
        distanceM = distance,
        activeKcal = measuredKcal ?: CalorieEngine.netStepKcal(steps, strideM, weightKg),
        intakeKcal = intakeKcal,
        waterMl = waterMl,
    )
}

@Singleton
class StepWiseRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val databases: DatabaseHolder,
    private val settings: SettingsRepository,
    private val health: HealthConnectManager,
    private val sensorPrefs: SensorPrefs,
    private val accounts: AccountManager,
) {
    // DAOs are looked up on each use so they always belong to the signed-in user's database.
    private val db get() = databases.db()
    private val profileDao get() = db.profileDao()
    private val dailyDao get() = db.dailyDao()
    private val bucketDao get() = db.bucketDao()
    private val weightDao get() = db.weightDao()
    private val foodDao get() = db.foodDao()
    private val waterDao get() = db.waterDao()
    private val achievementDao get() = db.achievementDao()
    private val workoutDao get() = db.workoutDao()

    private val sensorMutex = Mutex()
    private val background = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val syncMutex = Mutex()

    companion object {
        const val SHAKE_MS = 1_500L
        const val STEP_REPAIR_VERSION = 1
    }

    fun zone(): ZoneId = ZoneId.systemDefault()
    fun today(): Long = LocalDate.now(zone()).toEpochDay()

    // ---- Observation ----------------------------------------------------------------

    val profile: Flow<UserProfileEntity?> get() = profileDao.observe()
    val weights: Flow<List<WeightEntryEntity>> get() = weightDao.observeAll()
    val achievements: Flow<List<AchievementEntity>> get() = achievementDao.observeAll()

    fun observeDay(day: Long): Flow<DailySummaryEntity?> = dailyDao.observeDay(day)
    fun observeBuckets(day: Long): Flow<List<StepBucketEntity>> = bucketDao.observeDay(day)
    fun observeRange(from: Long, to: Long): Flow<List<DailySummaryEntity>> = dailyDao.observeRange(from, to)
    fun observeFoodTotal(day: Long): Flow<Int?> = foodDao.observeTotal(day)
    fun observeWaterTotal(day: Long): Flow<Int> = waterDao.observeTotal(day)
    fun observeFoodTotals(from: Long, to: Long): Flow<List<DayTotal>> = foodDao.observeTotals(from, to)
    fun observeWaterTotals(from: Long, to: Long): Flow<List<DayTotal>> = waterDao.observeTotals(from, to)

    // ---- Profile and goals -----------------------------------------------------------

    suspend fun saveProfile(profile: UserProfileEntity) = profileDao.upsert(profile)

    suspend fun currentWeightKg(): Double {
        val latest = weightDao.all().lastOrNull()?.weightKg
        return latest ?: profileDao.get()?.startWeightKg ?: 70.0
    }

    suspend fun strideMeters(): Double =
        profileDao.get()?.let { CalorieEngine.strideMeters(it.heightCm, it.sex, it.strideCmOverride) } ?: 0.72

    fun userFirstName(): String? = accounts.activeUser.value?.firstName

    // ---- Workouts ----------------------------------------------------------------------

    fun observeRecentWorkouts(limit: Int = 20): Flow<List<WorkoutSessionEntity>> = workoutDao.observeRecent(limit)
    fun observeWorkoutsSince(fromDay: Long): Flow<List<WorkoutSessionEntity>> = workoutDao.observeSince(fromDay)
    suspend fun saveWorkout(session: WorkoutSessionEntity): Long = workoutDao.insert(session)
    suspend fun deleteWorkout(id: Long) = workoutDao.delete(id)

    suspend fun setStepGoal(goal: Int, auto: Boolean) {
        val clamped = goal.coerceIn(GoalEngine.MIN_STEP_GOAL, 30_000)
        settings.update { it.copy(stepGoal = clamped, autoStepGoal = auto) }
        ensureDay(today())
        dailyDao.setGoal(today(), clamped)
    }

    /** Weekly adaptive goal, applied once each Monday. */
    suspend fun maybeAdaptGoal() {
        val s = settings.current()
        if (!s.onboarded || !s.autoStepGoal) return
        val today = LocalDate.now(zone())
        if (today.dayOfWeek != DayOfWeek.MONDAY || s.lastGoalAdaptDay == today.toEpochDay()) return
        val rows = dailyDao.range(today.minusDays(7).toEpochDay(), today.minusDays(1).toEpochDay())
        val newGoal = GoalEngine.adaptStepGoal(rows.map { it.steps }, s.stepGoal)
        settings.update { it.copy(stepGoal = newGoal, lastGoalAdaptDay = today.toEpochDay()) }
        ensureDay(today.toEpochDay())
        dailyDao.setGoal(today.toEpochDay(), newGoal)
    }

    suspend fun ensureDay(day: Long) {
        dailyDao.insertIfMissing(day, settings.current().stepGoal, System.currentTimeMillis())
    }

    // ---- Logging ---------------------------------------------------------------------

    suspend fun logFood(kcal: Int, label: String? = null) {
        if (kcal <= 0) return
        foodDao.insert(FoodLogEntity(epochDay = today(), loggedAt = System.currentTimeMillis(), kcal = kcal, label = label))
    }

    suspend fun undoLastFood() = foodDao.deleteLast(today())

    /**
     * Logs water from anywhere (app, widget, notification). It also answers any open water
     * reminder, clears Droppy's "you skipped" state and plays a short thank-you animation.
     */
    suspend fun logWater(ml: Int) {
        if (ml <= 0) return
        val now = System.currentTimeMillis()
        val before = waterDao.total(today())
        waterDao.insert(WaterLogEntity(epochDay = today(), loggedAt = now, ml = ml))
        val wasWaiting = settings.current().let { it.pendingWaterAt > 0 || it.waterSkipLevel > 0 }
        settings.update {
            if (wasWaiting) {
                // Answering a reminder (or making up for a skip): Droppy celebrates.
                it.copy(
                    pendingWaterAt = 0,
                    waterSkipLevel = 0,
                    waterCelebrateUntil = now + WaterReminderScheduler.CELEBRATE_MS,
                    waterShakeUntil = 0,
                )
            } else {
                // A quick top-up: the glass shakes and fills to the new level.
                it.copy(waterShakeUntil = now + SHAKE_MS, waterShakeFromMl = before)
            }
        }
        if (wasWaiting) {
            Notifications.cancelWaterReminder(context)
            WaterReminderScheduler.cancelNag(context)
            WaterReminderScheduler.scheduleWidgetRefresh(context, now + WaterReminderScheduler.CELEBRATE_MS + 5_000L)
        } else {
            // Settle the glass once the shake has played.
            background.launch {
                delay(SHAKE_MS + 100)
                settings.update { s -> if (s.waterShakeUntil in 1..System.currentTimeMillis()) s.copy(waterShakeUntil = 0) else s }
            }
        }
    }

    suspend fun logWeight(kg: Double) {
        if (kg !in 20.0..400.0) return
        weightDao.insert(
            WeightEntryEntity(
                measuredAt = System.currentTimeMillis(),
                epochDay = today(),
                weightKg = kg,
                source = "manual",
            )
        )
    }

    suspend fun deleteWeight(id: Long) = weightDao.delete(id)

    suspend fun waterToday(): Int = waterDao.total(today())

    /** Removes today's most recent water entry (the Undo button). */
    suspend fun undoLastWater() {
        waterDao.deleteLast(today())
        settings.update { it.copy(waterCelebrateUntil = 0) }
    }

    suspend fun lastWaterAt(): Long? = waterDao.lastLoggedAt(today())

    // ---- Phone step sensor (fallback) -----------------------------------------------

    /**
     * Turns a cumulative TYPE_STEP_COUNTER reading into new steps. Readings arrive one at a
     * time, in order (see StepCounterService). See [StepCounterMath] for the safety rules:
     * restarts and out-of-order readings never add the raw counter, and no reading can add
     * more steps than a person could walk since the previous one.
     */
    suspend fun recordSensorCounter(counter: Long, atMs: Long = System.currentTimeMillis()) = sensorMutex.withLock {
        val bootAt = System.currentTimeMillis() - SystemClock.elapsedRealtime()
        val rebooted = StepCounterMath.isReboot(sensorPrefs.lastBootAt, bootAt)
        val result = StepCounterMath.delta(
            lastCounter = sensorPrefs.lastCounter,
            counter = counter,
            rebooted = rebooted,
            lastAtMs = sensorPrefs.lastReadingAt,
            atMs = atMs,
        )
        if (result !is StepCounterMath.Result.Count) return@withLock
        sensorPrefs.lastCounter = counter
        sensorPrefs.lastBootAt = bootAt
        sensorPrefs.lastReadingAt = atMs

        val steps = result.steps.toInt()
        if (steps <= 0 || accounts.activeUserId == null) return@withLock
        val time = Instant.ofEpochMilli(atMs).atZone(zone())
        val day = time.toLocalDate().toEpochDay()
        ensureDay(day)
        dailyDao.addSensorSteps(day, steps, atMs)
        bucketDao.ensure(day, time.hour)
        bucketDao.addSensorSteps(day, time.hour, steps)
    }

    /**
     * One-time clean-up of step data saved by the old counter logic, which could add a
     * phone's lifetime step count to a day. Runs once per user.
     */
    suspend fun repairStepData() {
        if (accounts.activeUserId == null) return
        if (settings.current().stepRepairVersion >= STEP_REPAIR_VERSION) return
        bucketDao.clearImplausibleSensor(StepCounterMath.MAX_SENSOR_STEPS_PER_HOUR)
        dailyDao.recomputeSensorFromBuckets()
        dailyDao.clearImplausibleSensor(StepCounterMath.MAX_SENSOR_STEPS_PER_DAY)
        // Start the phone counter fresh from its next reading.
        sensorPrefs.lastCounter = -1
        sensorPrefs.lastReadingAt = 0
        // Remove badges that were only unlocked because of the wrong numbers.
        val stats = badgeStats()
        val earned = MotivationEngine.BADGES.filter { it.progress(stats) >= 1.0 }.map { it.id }
        if (earned.isEmpty()) achievementDao.deleteAll() else achievementDao.deleteNotIn(earned)
        settings.update { it.copy(stepRepairVersion = STEP_REPAIR_VERSION) }
    }

    suspend fun todaySteps(): Int = dailyDao.getDay(today())?.steps ?: 0

    // ---- Health Connect sync --------------------------------------------------------

    /** Pulls the last [days] days of totals, hourly buckets for today and yesterday, and weights. */
    suspend fun syncHealthConnect(days: Int = 7): Boolean = syncMutex.withLock {
        if (accounts.activeUserId == null) return@withLock false
        if (health.status() != HcStatus.AVAILABLE) return@withLock false
        val granted = health.grantedPermissions()
        if (health.stepsPermission !in granted) return@withLock false
        val zone = zone()
        val today = LocalDate.now(zone)
        try {
            val now = System.currentTimeMillis()
            for (d in health.readDays(today.minusDays(days - 1L), today, granted)) {
                ensureDay(d.epochDay)
                dailyDao.setHealthConnect(d.epochDay, d.steps, d.distanceM, d.activeKcal, now)
            }
            for (day in listOf(today.minusDays(1), today)) {
                val epochDay = day.toEpochDay()
                for ((hour, steps) in health.readHours(day, zone)) {
                    bucketDao.ensure(epochDay, hour)
                    bucketDao.setHealthConnect(epochDay, hour, steps)
                }
            }
            if (health.weightPermission in granted) {
                val since = today.minusDays(30).atStartOfDay(zone).toInstant()
                for (w in health.readWeights(since)) {
                    weightDao.insertIgnore(
                        WeightEntryEntity(
                            measuredAt = w.time.toEpochMilli(),
                            epochDay = w.time.atZone(zone).toLocalDate().toEpochDay(),
                            weightKg = w.kg,
                            source = w.source,
                            hcRecordId = w.recordId,
                        )
                    )
                }
            }
            settings.update { it.copy(lastSyncAt = now) }
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Typically a SecurityException when reading in the background without permission.
            false
        }
    }

    // ---- Achievements ---------------------------------------------------------------

    suspend fun badgeStats(): BadgeStats {
        val profile = profileDao.get()
        val s = settings.current()
        val rows = dailyDao.all()
        val today = today()
        val strideM = profile?.let { CalorieEngine.strideMeters(it.heightCm, it.sex, it.strideCmOverride) } ?: 0.72
        val weights = weightDao.all()
        val trend = GoalEngine.movingAverage(weights.map { WeightPoint(it.epochDay, it.weightKg) })
        val currentTrend = trend.lastOrNull()?.kg ?: weights.lastOrNull()?.weightKg
        val start = profile?.startWeightKg ?: currentTrend ?: 0.0
        val water = waterDao.allTotals()
        val streak = MotivationEngine.streak(rows.map { DayResult(it.epochDay, it.steps, it.stepGoal) }, today)
        val totalDistanceM = rows.sumOf { row ->
            if (row.usesHealthConnect && row.hcDistanceM > 0) row.hcDistanceM else row.steps * strideM
        }
        return BadgeStats(
            bestDaySteps = rows.maxOfOrNull { it.steps } ?: 0,
            goalDays = rows.count { it.stepGoal > 0 && it.steps >= it.stepGoal },
            bestStreak = streak.best,
            totalSteps = rows.sumOf { it.steps.toLong() },
            totalDistanceKm = totalDistanceM / 1000.0,
            weighIns = weights.size,
            lostKg = if (currentTrend != null) (start - currentTrend).coerceAtLeast(0.0) else 0.0,
            targetLossKg = profile?.let { (it.startWeightKg - it.goalWeightKg).coerceAtLeast(0.0) } ?: 0.0,
            waterGoalDays = water.count { it.total >= s.waterGoalMl },
        )
    }

    /** Unlocks every badge whose progress reached 100%. Returns the newly unlocked ones. */
    suspend fun evaluateAchievements(): List<Badge> {
        if (!settings.current().onboarded) return emptyList()
        val stats = badgeStats()
        val unlocked = achievementDao.all().map { it.badgeId }.toSet()
        val now = System.currentTimeMillis()
        return MotivationEngine.BADGES.filter { badge ->
            badge.id !in unlocked && badge.progress(stats) >= 1.0 &&
                achievementDao.unlock(AchievementEntity(badge.id, now)) != -1L
        }
    }

    // ---- Widget ---------------------------------------------------------------------

    /**
     * Live widget data. Widgets collect this while they are on screen, so a tap on +250 or
     * any change in the app shows up straight away instead of waiting for the next refresh.
     */
    fun widgetSnapshotFlow(): Flow<WidgetSnapshot> {
        val day = today()
        val parts = combine(
            settings.settings,
            dailyDao.observeDay(day),
            waterDao.observeTotal(day),
        ) { s, row, water -> Triple(s, row, water) }
        return combine(parts, profileDao.observe(), weightDao.observeAll()) { (s, row, water), profile, weights ->
            buildSnapshot(s, row, water, profile, weights, day)
        }
    }

    suspend fun widgetSnapshot(): WidgetSnapshot = widgetSnapshotFlow().first()

    private fun buildSnapshot(
        s: com.stepwise.app.data.settings.AppSettings,
        row: DailySummaryEntity?,
        waterMl: Int,
        profile: UserProfileEntity?,
        weights: List<WeightEntryEntity>,
        day: Long,
    ): WidgetSnapshot {
        val strideM = profile?.let { CalorieEngine.strideMeters(it.heightCm, it.sex, it.strideCmOverride) } ?: 0.72
        val weightKg = weights.lastOrNull()?.weightKg ?: profile?.startWeightKg ?: 70.0
        val view = mergeDay(row, day, s.stepGoal, strideM, weightKg, null, waterMl)
        val now = System.currentTimeMillis()
        val planned = WaterProgress.plannedByNow(
            dayPlan = s.waterMode == "plan",
            now = LocalTime.now(zone()),
            wake = WaterPlan.wakeFromMinutes(s.wakeMinutes),
            startHour = s.waterStartHour,
            endHour = s.waterEndHour,
            goalMl = s.waterGoalMl,
        )
        return WidgetSnapshot(
            steps = view.steps,
            stepGoal = view.stepGoal,
            activeKcal = view.activeKcal.toInt(),
            activeKcalGoal = CalorieEngine.netStepKcal(view.stepGoal, strideM, weightKg).toInt().coerceAtLeast(1),
            waterMl = view.waterMl,
            waterGoalMl = s.waterGoalMl,
            metric = s.metric,
            nextWaterReminder = WaterReminderScheduler.nextLabel(s.nextWaterReminderAt, s.waterRemindEnabled),
            waterScene = waterScene(s),
            pendingWaterLabel = s.pendingWaterLabel,
            pendingWaterMl = s.pendingWaterMl,
            skipLevel = if (s.waterSkipDay == day) s.waterSkipLevel else 0,
            plannedByNowMl = planned,
            shakeFromMl = if (now < s.waterShakeUntil) s.waterShakeFromMl else null,
        )
    }

    /**
     * Which Droppy scene the water widget plays right now. Ask and celebrate scenes rotate,
     * so each reminder and each "thank you" looks different.
     */
    private fun waterScene(s: com.stepwise.app.data.settings.AppSettings): DroppyFrames.Scene? {
        val now = System.currentTimeMillis()
        val skipLevel = if (s.waterSkipDay == today()) s.waterSkipLevel else 0
        val pendingFresh = s.pendingWaterAt > 0 && now - s.pendingWaterAt < 3 * 60 * 60_000L
        return when {
            now < s.waterCelebrateUntil ->
                DroppyFrames.CELEBRATE_SCENES[Math.floorMod((s.waterCelebrateUntil / 60_000L).toInt(), DroppyFrames.CELEBRATE_SCENES.size)]
            pendingFresh ->
                DroppyFrames.ASK_SCENES[Math.floorMod((s.pendingWaterAt / 60_000L).toInt(), DroppyFrames.ASK_SCENES.size)]
            skipLevel >= 3 -> DroppyFrames.Scene.DESERT
            skipLevel == 2 -> DroppyFrames.Scene.RAISIN
            skipLevel == 1 -> DroppyFrames.Scene.FAINT
            else -> null
        }
    }

    // ---- Export and delete ----------------------------------------------------------

    suspend fun exportCsv(out: OutputStream) = withContext(Dispatchers.IO) {
        val profile = profileDao.get()
        val s = settings.current()
        val strideM = profile?.let { CalorieEngine.strideMeters(it.heightCm, it.sex, it.strideCmOverride) } ?: 0.72
        val weightKg = currentWeightKg()
        val food = foodDao.allTotals().associate { it.epochDay to it.total }
        val water = waterDao.allTotals().associate { it.epochDay to it.total }
        val baseline = profile?.let {
            val age = LocalDate.now(zone()).year - it.birthYear
            (1.2 * CalorieEngine.bmr(weightKg, it.heightCm, age, it.sex)).toInt()
        } ?: 0

        out.bufferedWriter().use { w ->
            w.appendLine("# StepWise export,${LocalDateTime.now(zone())}")
            w.appendLine("# Daily summary")
            w.appendLine("date,steps,step_goal,distance_m,active_kcal,baseline_kcal,intake_kcal,deficit_kcal,water_ml")
            for (row in dailyDao.all()) {
                val view = mergeDay(row, row.epochDay, s.stepGoal, strideM, weightKg, food[row.epochDay], water[row.epochDay] ?: 0)
                val deficit = CalorieEngine.dayDeficit(baseline, view.activeKcal, view.intakeKcal)
                w.appendLine(
                    listOf(
                        LocalDate.ofEpochDay(row.epochDay),
                        view.steps,
                        view.stepGoal,
                        view.distanceM.toInt(),
                        view.activeKcal.toInt(),
                        baseline,
                        view.intakeKcal ?: "",
                        deficit ?: "",
                        view.waterMl,
                    ).joinToString(",")
                )
            }
            w.appendLine()
            w.appendLine("# Weight entries")
            w.appendLine("measured_at,weight_kg,source")
            for (entry in weightDao.all()) {
                w.appendLine("${Instant.ofEpochMilli(entry.measuredAt)},${"%.2f".format(entry.weightKg)},${entry.source}")
            }
        }
    }

    /** Clears the signed-in user's logs and settings. Other users are untouched. */
    suspend fun deleteAllData() {
        withContext(Dispatchers.IO) { db.clearAllTables() }
        settings.clear()
        sensorPrefs.clear()
    }

    /** Deletes another user's (or this user's) database and settings files entirely. */
    suspend fun deleteUserFiles(userId: String) = withContext(Dispatchers.IO) {
        databases.deleteFor(userId)
        settings.deleteFor(userId)
    }
}
