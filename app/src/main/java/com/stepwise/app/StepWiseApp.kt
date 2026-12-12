package com.stepwise.app

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.stepwise.app.data.sensor.SensorPrefs
import com.stepwise.app.data.sensor.StepCounterService
import com.stepwise.app.data.settings.SettingsRepository
import com.stepwise.app.reminder.WaterReminderScheduler
import com.stepwise.app.work.Notifications
import com.stepwise.app.work.WorkScheduler
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class StepWiseApp : Application(), Configuration.Provider {

    @Inject lateinit var workerFactory: HiltWorkerFactory
    @Inject lateinit var sensorPrefs: SensorPrefs
    @Inject lateinit var settingsRepository: SettingsRepository
    @Inject lateinit var repository: com.stepwise.app.data.StepWiseRepository

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()

    override fun onCreate() {
        super.onCreate()
        Notifications.ensureChannels(this)
        WorkScheduler.schedule(this)
        if (sensorPrefs.enabled) StepCounterService.start(this)
        appScope.launch {
            repository.repairStepData()
            WaterReminderScheduler.reschedule(this@StepWiseApp, settingsRepository)
        }
    }
}
