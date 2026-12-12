package com.stepwise.app.workout

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.stepwise.app.MainActivity
import com.stepwise.app.R
import com.stepwise.app.data.StepWiseRepository
import com.stepwise.app.data.db.WorkoutSessionEntity
import com.stepwise.app.data.sensor.SensorPrefs
import com.stepwise.app.domain.FixVerdict
import com.stepwise.app.domain.StepCounterMath
import com.stepwise.app.domain.TargetType
import com.stepwise.app.domain.Units
import com.stepwise.app.domain.WorkoutMath
import com.stepwise.app.domain.WorkoutType
import com.stepwise.app.reminder.VoiceAlarm
import com.stepwise.app.work.Notifications
import dagger.hilt.android.AndroidEntryPoint
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Live walk or ride. Runs in the foreground with a lock-screen notification that ticks every
 * second. Steps come from the hardware step counter (walks only, reported per step), distance
 * and speed from GPS. All callbacks run on the main thread, so the state needs no locking.
 */
@AndroidEntryPoint
class WorkoutService : Service(), SensorEventListener, LocationListener {

    @Inject lateinit var repository: StepWiseRepository

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var ticker: Job? = null
    private var active = false

    // Session
    private var type = WorkoutType.WALK
    private var target = TargetType.TIME
    private var targetValue = 60
    private var voice = true
    private var startedAt = 0L
    private var accumulatedMs = 0L
    private var runningSince = -1L // elapsedRealtime, or -1 while paused

    // Steps
    private var steps = 0
    private var lastCounter = -1L
    private var lastCounterAt = 0L

    // GPS
    private var gpsDistanceM = 0.0
    private var anchor: Location? = null
    private var impossibleInARow = 0
    private var currentSpeedKmh = 0.0
    private var lastFixAt = 0L
    private var lastMoveAt = 0L
    private var lastAccuracy = 0f
    private var gpsOn = false
    private var providerEnabled = true

    // What the screen has shown so far: these never go down.
    private var shownDistanceM = 0.0
    private var kcal = 0.0
    private val recentDistance = ArrayDeque<Pair<Long, Double>>() // (elapsedRealtime, metres)
    private var profileLoaded = false
    private var lastKcalAt = 0L

    // Profile
    private var weightKg = 70.0
    private var strideM = 0.72
    private var name: String? = null

    private var lastProgress = 0.0
    private var lastNotifiedAt = 0L
    private var lastSnapshotAt = 0L
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> begin(
                WorkoutType.valueOf(intent.getStringExtra(EXTRA_TYPE) ?: WorkoutType.WALK.name),
                TargetType.valueOf(intent.getStringExtra(EXTRA_TARGET) ?: TargetType.TIME.name),
                intent.getIntExtra(EXTRA_VALUE, 60),
                intent.getBooleanExtra(EXTRA_VOICE, true),
                restored = null,
            )
            ACTION_PAUSE -> if (active) pause() else stopSelf()
            ACTION_RESUME -> if (active) resume() else stopSelf()
            ACTION_STOP -> if (active) finish() else stopSelf()
            ACTION_RESTORE, null -> restoreAfterRestart()
        }
        return START_STICKY
    }

    // ---- Lifecycle of a session ----------------------------------------------------------

    private fun begin(type: WorkoutType, target: TargetType, value: Int, voice: Boolean, restored: Snapshot?) {
        if (active) {
            // A second start while running: keep the current session, just re-confirm foreground.
            goForeground()
            return
        }
        this.type = type
        this.target = if (target in WorkoutMath.targetTypesFor(type)) target else TargetType.TIME
        this.targetValue = value.coerceIn(WorkoutMath.targetRange(this.target))
        this.voice = voice
        val now = SystemClock.elapsedRealtime()
        if (restored == null) {
            startedAt = System.currentTimeMillis()
            accumulatedMs = 0
            runningSince = now
            steps = 0
            gpsDistanceM = 0.0
            shownDistanceM = 0.0
            kcal = 0.0
        } else {
            startedAt = restored.startedAt
            steps = restored.steps
            gpsDistanceM = restored.gpsDistanceM
            shownDistanceM = restored.shownDistanceM
            kcal = restored.kcal
            // Time passed while the app was stopped by the system still counts if not paused.
            val gap = if (restored.paused) 0 else (System.currentTimeMillis() - restored.savedAt).coerceAtLeast(0)
            accumulatedMs = restored.accumulatedMs + gap
            runningSince = if (restored.paused) -1 else now
        }
        lastProgress = progress()

        Notifications.ensureChannels(this)
        if (!goForeground()) {
            LiveWorkout.mutableError.value =
                "StepWise needs permission for physical activity or location to track a workout."
            clearSnapshot()
            stopSelf()
            return
        }
        active = true
        LiveWorkout.mutableFinished.value = null
        LiveWorkout.mutableError.value = null

        acquireWakeLock()
        recentDistance.clear()
        publish()
        ticker = scope.launch {
            // Real weight and stride first, so no number changes basis a second after starting.
            weightKg = repository.currentWeightKg()
            strideM = repository.strideMeters()
            name = repository.userFirstName()
            profileLoaded = true
            if (type == WorkoutType.WALK) startStepSensor()
            startGps()
            publish(forceNotify = true)
            if (restored == null && voice) {
                speak("Starting your ${WorkoutMath.targetText(this@WorkoutService.target, targetValue)} ${type.label.lowercase()}. Let's go!")
            }
            while (isActive) {
                tick()
                delay(1_000)
            }
        }
    }

    private fun pause() {
        if (runningSince < 0) return
        accumulatedMs += SystemClock.elapsedRealtime() - runningSince
        runningSince = -1
        anchor = null
        currentSpeedKmh = 0.0
        publish(forceNotify = true)
        saveSnapshot()
    }

    private fun resume() {
        if (runningSince >= 0) return
        runningSince = SystemClock.elapsedRealtime()
        anchor = null
        publish(forceNotify = true)
        saveSnapshot()
    }

    private fun finish() {
        val seconds = activeSeconds()
        val distance = distanceM()
        val session = if (seconds < MIN_SAVE_SECONDS) {
            null
        } else {
            WorkoutSessionEntity(
                type = type.name,
                targetType = target.name,
                targetValue = targetValue,
                startedAt = startedAt,
                endedAt = System.currentTimeMillis(),
                epochDay = Instant.ofEpochMilli(startedAt).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay(),
                activeSeconds = seconds.toInt(),
                steps = steps,
                distanceM = distance,
                kcal = kcal,
                avgSpeedKmh = WorkoutMath.speedKmh(distance, seconds),
                reachedTarget = progress() >= 1.0,
            )
        }
        val summaryLine = LiveWorkout.state.value?.spokenSummary()
        val wantsVoice = voice
        val finishedType = type
        active = false
        clearSnapshot()
        LiveWorkout.mutableState.value = null
        LiveWorkout.mutableFinished.value = FinishedWorkout(session, finishedType, seconds)
        // Save and speak outside this service's scope, which ends when the service stops.
        val appContext = applicationContext
        val repo = repository
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            if (session != null) {
                val id = repo.saveWorkout(session)
                LiveWorkout.mutableFinished.value = FinishedWorkout(session.copy(id = id), finishedType, seconds)
            }
            if (wantsVoice && session != null && summaryLine != null) {
                VoiceAlarm.speak(appContext, "Workout saved. $summaryLine. Well done!")
            }
        }
        stopEverything()
    }

    private fun stopEverything() {
        ticker?.cancel()
        (getSystemService(Context.SENSOR_SERVICE) as SensorManager).unregisterListener(this)
        if (gpsOn) {
            runCatching { getSystemService(LocationManager::class.java).removeUpdates(this) }
            gpsOn = false
        }
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        if (active) saveSnapshot() // killed by the system: pick up again on restart
        scope.cancel()
        (getSystemService(Context.SENSOR_SERVICE) as SensorManager).unregisterListener(this)
        if (gpsOn) runCatching { getSystemService(LocationManager::class.java).removeUpdates(this) }
        wakeLock?.let { if (it.isHeld) it.release() }
        super.onDestroy()
    }

    // ---- Ticking ---------------------------------------------------------------------------

    private fun tick() {
        if (!active) return
        val now = SystemClock.elapsedRealtime()
        // Speed falls to zero if GPS has gone quiet (no fix, or no movement) for a while.
        if (now - maxOf(lastMoveAt, lastFixAt) > 8_000) currentSpeedKmh = 0.0
        if (runningSince >= 0 && profileLoaded) {
            // Calories are added second by second from the pace of the last ~10 s.
            val d = distanceM()
            recentDistance.addLast(now to d)
            while (recentDistance.size > 11) recentDistance.removeFirst()
            val (t0, d0) = recentDistance.first()
            val windowKmh = if (now > t0) (d - d0) / ((now - t0) / 1000.0) * 3.6 else 0.0
            val kmh = if (type == WorkoutType.CYCLE && currentSpeedKmh > 0) currentSpeedKmh else windowKmh
            val dt = if (lastKcalAt == 0L) 1.0 else ((now - lastKcalAt) / 1000.0).coerceIn(0.0, 5.0)
            lastKcalAt = now
            kcal += WorkoutMath.kcalFor(type, weightKg, kmh, dt)
        } else {
            recentDistance.clear()
            lastKcalAt = 0L
        }
        val p = progress()
        val milestone = if (runningSince >= 0) WorkoutMath.milestoneCrossed(lastProgress, p) else null
        lastProgress = p
        publish(forceNotify = milestone != null)
        if (milestone != null) onMilestone(milestone)
        if (now - lastSnapshotAt > 5_000) saveSnapshot()
    }

    private fun onMilestone(percent: Int) {
        vibrate(if (percent == 100) longArrayOf(0, 300, 150, 300, 150, 600) else longArrayOf(0, 250))
        if (voice) {
            val summary = LiveWorkout.state.value?.spokenSummary() ?: return
            speak(WorkoutMath.milestoneLine(name, type, percent, summary))
        }
    }

    private fun publish(forceNotify: Boolean = false) {
        val seconds = activeSeconds()
        val distance = distanceM()
        val state = LiveWorkoutState(
            type = type,
            target = target,
            targetValue = targetValue,
            startedAt = startedAt,
            activeSeconds = seconds,
            paused = runningSince < 0,
            steps = steps,
            distanceM = distance,
            currentSpeedKmh = currentSpeedKmh,
            kcal = kcal,
            gps = gpsStatus(),
        )
        LiveWorkout.mutableState.value = state
        val now = SystemClock.elapsedRealtime()
        if (forceNotify || now - lastNotifiedAt >= NOTIFY_EVERY_MS) {
            lastNotifiedAt = now
            getSystemService(NotificationManager::class.java).notify(Notifications.ID_WORKOUT, notification(state))
        }
    }

    private fun activeSeconds(): Long {
        val running = if (runningSince >= 0) SystemClock.elapsedRealtime() - runningSince else 0
        return (accumulatedMs + running) / 1000
    }

    /** Distance shown so far. It only ever grows, whichever source is ahead. */
    private fun distanceM(): Double {
        val candidate =
            if (type == WorkoutType.WALK) WorkoutMath.walkDistanceM(gpsDistanceM, steps, strideM) else gpsDistanceM
        if (candidate > shownDistanceM) shownDistanceM = candidate
        return shownDistanceM
    }

    private fun progress(): Double = WorkoutMath.progress(target, targetValue, activeSeconds(), steps, distanceM())

    private fun gpsStatus(): GpsStatus = when {
        !gpsOn || !providerEnabled -> GpsStatus.OFF
        lastFixAt == 0L || SystemClock.elapsedRealtime() - lastFixAt > 20_000 -> GpsStatus.SEARCHING
        lastAccuracy > WorkoutMath.MAX_ACCURACY_M -> GpsStatus.WEAK
        else -> GpsStatus.GOOD
    }

    // ---- Steps -----------------------------------------------------------------------------

    private val backgroundCounterOn: Boolean
        get() = getSharedPreferences("sensor_state", Context.MODE_PRIVATE).getBoolean("enabled", false)

    private fun startStepSensor() {
        if (!SensorPrefs.hasActivityPermission(this)) return
        val manager = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val sensor = manager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER) ?: return
        lastCounter = -1
        // Latency 0: report every step straight away for a live count.
        manager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_NORMAL, 0)
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (event.sensor.type != Sensor.TYPE_STEP_COUNTER) return
        val counter = event.values[0].toLong()
        val now = System.currentTimeMillis()
        val result = StepCounterMath.delta(lastCounter, counter, rebooted = false, lastAtMs = lastCounterAt, atMs = now)
        if (result !is StepCounterMath.Result.Count) return
        lastCounter = counter
        lastCounterAt = now
        // Keep the Today ring live during the walk (same baseline as the background counter,
        // so the same steps are never counted twice).
        if (backgroundCounterOn) scope.launch { repository.recordSensorCounter(counter, now) }
        if (runningSince >= 0 && result.steps > 0) {
            steps += result.steps.toInt()
            publish()
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    // ---- GPS -------------------------------------------------------------------------------

    @SuppressLint("MissingPermission")
    private fun startGps() {
        if (!hasLocationPermission(this)) return
        val manager = getSystemService(LocationManager::class.java) ?: return
        if (!manager.allProviders.contains(LocationManager.GPS_PROVIDER)) return
        providerEnabled = manager.isProviderEnabled(LocationManager.GPS_PROVIDER)
        runCatching {
            manager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1_000L, 0f, this, Looper.getMainLooper())
            gpsOn = true
        }
    }

    override fun onLocationChanged(location: Location) {
        val now = SystemClock.elapsedRealtime()
        lastFixAt = now
        lastAccuracy = location.accuracy
        // Doppler speed from the GPS chip is accurate even when position wobbles.
        if (runningSince >= 0 && location.hasSpeed() && location.accuracy <= WorkoutMath.MAX_ACCURACY_M) {
            val kmh = location.speed * 3.6
            currentSpeedKmh = if (kmh < 1.0) 0.0 else kmh
            if (kmh >= 1.0) lastMoveAt = now
        }
        if (runningSince < 0) {
            anchor = null
            return
        }
        val from = anchor
        if (from == null) {
            if (location.accuracy in 0.1f..WorkoutMath.MAX_ACCURACY_M) anchor = location
            return
        }
        val segment = WorkoutMath.haversineM(from.latitude, from.longitude, location.latitude, location.longitude)
        val seconds = (location.elapsedRealtimeNanos - from.elapsedRealtimeNanos) / 1e9
        when (WorkoutMath.judgeFix(type, location.accuracy, segment, seconds)) {
            FixVerdict.ACCEPT -> {
                gpsDistanceM += segment
                anchor = location
                impossibleInARow = 0
                lastMoveAt = now
                if (!location.hasSpeed()) currentSpeedKmh = segment / seconds * 3.6
            }
            FixVerdict.JITTER -> impossibleInARow = 0
            FixVerdict.REJECT -> {
                // If the anchor itself was a bad fix, every later fix looks impossible: re-anchor.
                if (location.accuracy <= WorkoutMath.MAX_ACCURACY_M && ++impossibleInARow >= 3) {
                    anchor = location
                    impossibleInARow = 0
                }
            }
        }
    }

    override fun onProviderEnabled(provider: String) {
        providerEnabled = true
    }

    override fun onProviderDisabled(provider: String) {
        providerEnabled = false
    }

    @Deprecated("Needed on Android 9 and 10, where this method has no default")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit

    // ---- Foreground, notification, voice ---------------------------------------------------

    private fun goForeground(): Boolean {
        var types = 0
        val hasActivity = SensorPrefs.hasActivityPermission(this)
        val hasLocation = hasLocationPermission(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && hasActivity) {
            types = types or ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && hasLocation) {
            types = types or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && types == 0) return false
        val first = LiveWorkoutState(
            type, target, targetValue, startedAt, accumulatedMs / 1000, runningSince < 0,
            steps, distanceM(), 0.0, 0.0, GpsStatus.SEARCHING,
        )
        return try {
            ServiceCompat.startForeground(this, Notifications.ID_WORKOUT, notification(first), types)
            true
        } catch (e: Exception) {
            false
        }
    }

    private fun notification(s: LiveWorkoutState): Notification {
        val icon = if (s.type == WorkoutType.CYCLE) "🚴" else "🚶"
        val pct = (s.progress * 100).roundToInt()
        val goal = WorkoutMath.targetText(s.target, s.targetValue)
        val title = when {
            s.paused -> "⏸ Paused · ${WorkoutMath.clock(s.activeSeconds)} · $pct% of $goal"
            s.reached -> "🎉 Target reached · $goal done!"
            else -> "$icon ${s.type.verb} · $pct% of $goal"
        }
        val details = buildList {
            if (s.type == WorkoutType.WALK) add("${Units.steps(s.steps)} steps")
            add(WorkoutMath.km(s.distanceM))
            if (s.type == WorkoutType.CYCLE) add("%.1f km/h".format(s.currentSpeedKmh))
            else add(WorkoutMath.pace(s.distanceM, s.activeSeconds))
            add("${s.kcal.roundToInt()} kcal")
        }.joinToString(" · ")

        val toggle = if (s.paused) {
            NotificationCompat.Action(R.drawable.ic_stat_steps, "Resume", serviceIntent(ACTION_RESUME, 2))
        } else {
            NotificationCompat.Action(R.drawable.ic_stat_steps, "Pause", serviceIntent(ACTION_PAUSE, 1))
        }
        val open = PendingIntent.getActivity(
            this,
            40,
            Intent(this, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_OPEN_WORKOUT, true)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, Notifications.CHANNEL_WORKOUT)
            .setSmallIcon(R.drawable.ic_stat_steps)
            .setContentTitle(title)
            .setContentText(details)
            .setStyle(NotificationCompat.BigTextStyle().bigText(details))
            .setProgress(100, pct.coerceIn(0, 100), false)
            .setUsesChronometer(!s.paused)
            .setShowWhen(!s.paused)
            .setWhen(System.currentTimeMillis() - s.activeSeconds * 1000)
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setCategory("workout")
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(open)
            .addAction(toggle)
            .addAction(NotificationCompat.Action(R.drawable.ic_stat_steps, "Finish", serviceIntent(ACTION_STOP, 3)))
            .build()
    }

    private fun serviceIntent(action: String, code: Int): PendingIntent = PendingIntent.getService(
        this,
        code,
        Intent(this, WorkoutService::class.java).setAction(action),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun speak(text: String) {
        val appContext = applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch { VoiceAlarm.speak(appContext, text) }
    }

    private fun vibrate(pattern: LongArray) {
        val vibrator = ContextCompat.getSystemService(this, Vibrator::class.java) ?: return
        runCatching { vibrator.vibrate(VibrationEffect.createWaveform(pattern, -1)) }
    }

    @SuppressLint("WakelockTimeout")
    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        val pm = getSystemService(PowerManager::class.java)
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "StepWise:workout").apply {
            setReferenceCounted(false)
            acquire(MAX_SESSION_MS)
        }
    }

    // ---- Surviving a restart by the system -------------------------------------------------

    private data class Snapshot(
        val type: WorkoutType,
        val target: TargetType,
        val value: Int,
        val voice: Boolean,
        val startedAt: Long,
        val accumulatedMs: Long,
        val paused: Boolean,
        val steps: Int,
        val gpsDistanceM: Double,
        val shownDistanceM: Double,
        val kcal: Double,
        val savedAt: Long,
    )

    private fun prefs() = getSharedPreferences(SNAPSHOT_PREFS, Context.MODE_PRIVATE)

    private fun saveSnapshot() {
        lastSnapshotAt = SystemClock.elapsedRealtime()
        val running = if (runningSince >= 0) SystemClock.elapsedRealtime() - runningSince else 0
        prefs().edit()
            .putString("type", type.name)
            .putString("target", target.name)
            .putInt("value", targetValue)
            .putBoolean("voice", voice)
            .putLong("startedAt", startedAt)
            .putLong("accumulatedMs", accumulatedMs + running)
            .putBoolean("paused", runningSince < 0)
            .putInt("steps", steps)
            .putFloat("gpsDistanceM", gpsDistanceM.toFloat())
            .putFloat("shownDistanceM", shownDistanceM.toFloat())
            .putFloat("kcal", kcal.toFloat())
            .putLong("savedAt", System.currentTimeMillis())
            .apply()
    }

    private fun clearSnapshot() {
        prefs().edit().clear().apply()
    }

    private fun restoreAfterRestart() {
        val p = prefs()
        val savedAt = p.getLong("savedAt", 0)
        if (savedAt == 0L || System.currentTimeMillis() - savedAt > MAX_SESSION_MS) {
            clearSnapshot()
            stopSelf()
            return
        }
        val snapshot = runCatching {
            Snapshot(
                type = WorkoutType.valueOf(p.getString("type", null)!!),
                target = TargetType.valueOf(p.getString("target", null)!!),
                value = p.getInt("value", 60),
                voice = p.getBoolean("voice", true),
                startedAt = p.getLong("startedAt", 0),
                accumulatedMs = p.getLong("accumulatedMs", 0),
                paused = p.getBoolean("paused", false),
                steps = p.getInt("steps", 0),
                gpsDistanceM = p.getFloat("gpsDistanceM", 0f).toDouble(),
                shownDistanceM = p.getFloat("shownDistanceM", 0f).toDouble(),
                kcal = p.getFloat("kcal", 0f).toDouble(),
                savedAt = savedAt,
            )
        }.getOrNull()
        if (snapshot == null) {
            clearSnapshot()
            stopSelf()
            return
        }
        begin(snapshot.type, snapshot.target, snapshot.value, snapshot.voice, restored = snapshot)
    }

    companion object {
        const val ACTION_START = "com.stepwise.app.workout.START"
        const val ACTION_PAUSE = "com.stepwise.app.workout.PAUSE"
        const val ACTION_RESUME = "com.stepwise.app.workout.RESUME"
        const val ACTION_STOP = "com.stepwise.app.workout.STOP"
        const val ACTION_RESTORE = "com.stepwise.app.workout.RESTORE"
        private const val SNAPSHOT_PREFS = "workout_live"
        private const val EXTRA_TYPE = "type"
        private const val EXTRA_TARGET = "target"
        private const val EXTRA_VALUE = "value"
        private const val EXTRA_VOICE = "voice"

        private const val NOTIFY_EVERY_MS = 5_000L
        private const val MIN_SAVE_SECONDS = 60L
        private const val MAX_SESSION_MS = 6 * 60 * 60 * 1000L

        fun hasLocationPermission(context: Context): Boolean =
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED

        fun start(context: Context, type: WorkoutType, target: TargetType, value: Int, voice: Boolean) {
            val intent = Intent(context, WorkoutService::class.java)
                .setAction(ACTION_START)
                .putExtra(EXTRA_TYPE, type.name)
                .putExtra(EXTRA_TARGET, target.name)
                .putExtra(EXTRA_VALUE, value)
                .putExtra(EXTRA_VOICE, voice)
            ContextCompat.startForegroundService(context, intent)
        }

        /** True if a walk or ride was still running when the app was stopped by the system. */
        fun hasUnfinished(context: Context): Boolean {
            val savedAt = context.getSharedPreferences(SNAPSHOT_PREFS, Context.MODE_PRIVATE).getLong("savedAt", 0)
            return savedAt > 0 && System.currentTimeMillis() - savedAt < MAX_SESSION_MS
        }

        /** Picks an unfinished session back up exactly where it was. */
        fun restore(context: Context) {
            ContextCompat.startForegroundService(context, Intent(context, WorkoutService::class.java).setAction(ACTION_RESTORE))
        }

        fun send(context: Context, action: String) {
            context.startService(Intent(context, WorkoutService::class.java).setAction(action))
        }
    }
}
