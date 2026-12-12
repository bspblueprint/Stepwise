package com.stepwise.app.data.sensor

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorManager
import android.os.Build
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Small synchronous store for the phone step-counter fallback. SharedPreferences is used
 * (not DataStore) because the boot receiver and sensor callbacks need instant reads.
 */
@Singleton
class SensorPrefs @Inject constructor(@ApplicationContext context: Context) {
    private val prefs = context.getSharedPreferences("sensor_state", Context.MODE_PRIVATE)

    var enabled: Boolean
        get() = prefs.getBoolean("enabled", false)
        set(value) = prefs.edit().putBoolean("enabled", value).apply()

    /** Last raw TYPE_STEP_COUNTER value (steps since boot), or -1 if none yet. */
    var lastCounter: Long
        get() = prefs.getLong("last_counter", -1L)
        set(value) = prefs.edit().putLong("last_counter", value).apply()

    /** Wall-clock time the phone last booted, used to spot restarts. */
    var lastBootAt: Long
        get() = prefs.getLong("last_boot_at", 0L)
        set(value) = prefs.edit().putLong("last_boot_at", value).apply()

    /** When the last counter reading was taken (wall clock, ms). */
    var lastReadingAt: Long
        get() = prefs.getLong("last_reading_at", 0L)
        set(value) = prefs.edit().putLong("last_reading_at", value).apply()

    fun clear() = prefs.edit().clear().apply()

    companion object {
        fun hasStepSensor(context: Context): Boolean {
            val sm = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
            return sm.getDefaultSensor(Sensor.TYPE_STEP_COUNTER) != null
        }

        fun hasActivityPermission(context: Context): Boolean =
            Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.ACTIVITY_RECOGNITION,
                ) == PackageManager.PERMISSION_GRANTED
    }
}
