package com.stepwise.app.data.sensor

import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.stepwise.app.data.StepWiseRepository
import com.stepwise.app.domain.Units
import com.stepwise.app.widget.StepWiseWidget
import com.stepwise.app.work.Notifications
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Fallback step counter, used only when Health Connect does not provide phone steps.
 * The hardware counter keeps counting in the sensor hub while the CPU sleeps; events are
 * batched for up to 5 minutes so the app wakes rarely.
 */
@AndroidEntryPoint
class StepCounterService : Service(), SensorEventListener {

    @Inject lateinit var repository: StepWiseRepository

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var sensorManager: SensorManager? = null
    private var registered = false
    private var lastNotificationUpdate = 0L
    private var lastWidgetUpdate = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val manager = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        sensorManager = manager
        val sensor = manager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)
        if (sensor == null || !SensorPrefs.hasActivityPermission(this)) {
            stopSelf()
            return START_NOT_STICKY
        }

        Notifications.ensureChannels(this)
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH
        } else {
            0
        }
        ServiceCompat.startForeground(
            this,
            Notifications.ID_TRACKING,
            Notifications.tracking(this, "Starting…"),
            type,
        )

        if (!registered) {
            registered = manager.registerListener(
                this,
                sensor,
                SensorManager.SENSOR_DELAY_NORMAL,
                MAX_REPORT_LATENCY_US,
            )
        }
        scope.launch { refreshNotification(force = true) }
        return START_STICKY
    }

    /** Readings are queued and handled strictly one after another, in arrival order. */
    private val readings = Channel<Pair<Long, Long>>(Channel.UNLIMITED)

    override fun onCreate() {
        super.onCreate()
        scope.launch {
            for ((counter, atMs) in readings) {
                repository.recordSensorCounter(counter, atMs)
                refreshNotification(force = false)
            }
        }
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (event.sensor.type != Sensor.TYPE_STEP_COUNTER) return
        val counter = event.values[0].toLong()
        // Batched readings carry the time they were counted, not the time they arrived.
        val ageMs = (SystemClock.elapsedRealtimeNanos() - event.timestamp) / 1_000_000L
        val atMs = System.currentTimeMillis() - ageMs.coerceAtLeast(0L)
        readings.trySend(counter to atMs)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private suspend fun refreshNotification(force: Boolean) {
        val now = System.currentTimeMillis()
        if (!force && now - lastNotificationUpdate < 60_000) return
        lastNotificationUpdate = now
        val text = "${Units.steps(repository.todaySteps())} steps today"
        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(Notifications.ID_TRACKING, Notifications.tracking(this, text))
        if (now - lastWidgetUpdate > 5 * 60_000L) {
            lastWidgetUpdate = now
            StepWiseWidget.refresh(applicationContext)
        }
    }

    override fun onDestroy() {
        sensorManager?.unregisterListener(this)
        registered = false
        readings.close()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val MAX_REPORT_LATENCY_US = 5 * 60 * 1_000_000

        fun start(context: Context) {
            if (!SensorPrefs.hasStepSensor(context) || !SensorPrefs.hasActivityPermission(context)) return
            try {
                ContextCompat.startForegroundService(context, Intent(context, StepCounterService::class.java))
            } catch (e: Exception) {
                // Background-start restrictions: the app will start it again next time it opens.
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, StepCounterService::class.java))
        }
    }
}

/** Restarts the fallback counter after a reboot or app update if the user turned it on. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if ((action == Intent.ACTION_BOOT_COMPLETED || action == Intent.ACTION_MY_PACKAGE_REPLACED) &&
            SensorPrefs(context).enabled
        ) {
            StepCounterService.start(context)
        }
    }
}
