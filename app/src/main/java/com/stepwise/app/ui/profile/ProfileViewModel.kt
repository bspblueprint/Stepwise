package com.stepwise.app.ui.profile

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.stepwise.app.data.StepWiseRepository
import com.stepwise.app.data.account.AccountManager
import com.stepwise.app.data.account.UserAccount
import com.stepwise.app.data.db.UserProfileEntity
import com.stepwise.app.data.health.HcStatus
import com.stepwise.app.data.health.HealthConnectManager
import com.stepwise.app.data.sensor.SensorPrefs
import com.stepwise.app.data.sensor.StepCounterService
import com.stepwise.app.data.settings.AppSettings
import com.stepwise.app.data.settings.SettingsRepository
import com.stepwise.app.domain.CalorieEngine
import com.stepwise.app.domain.GoalPlan
import com.stepwise.app.domain.Sex
import com.stepwise.app.reminder.WaterReminderScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

data class ProfileUiState(
    val profile: UserProfileEntity? = null,
    val settings: AppSettings = AppSettings(),
    val currentWeightKg: Double? = null,
    val plan: GoalPlan? = null,
    val hcStatus: HcStatus = HcStatus.NOT_SUPPORTED,
    val hcConnected: Boolean = false,
    val sensorEnabled: Boolean = false,
    val hasStepSensor: Boolean = false,
    val message: String? = null,
)

private data class Device(val hc: HcStatus, val connected: Boolean, val sensor: Boolean, val message: String?)

@HiltViewModel
class ProfileViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: StepWiseRepository,
    private val settingsRepository: SettingsRepository,
    private val health: HealthConnectManager,
    private val sensorPrefs: SensorPrefs,
    private val accounts: AccountManager,
) : ViewModel() {

    val account: StateFlow<UserAccount?> = accounts.activeUser
    val otherUsers: Int get() = accounts.accounts.value.size - 1

    val hcPermissions: Set<String> = health.permissions
    private val hasStepSensor = SensorPrefs.hasStepSensor(context)
    private val device = MutableStateFlow(Device(health.status(), false, sensorPrefs.enabled, null))

    val state: StateFlow<ProfileUiState> = combine(
        repository.profile,
        settingsRepository.settings,
        repository.weights,
        device,
    ) { profile, settings, weights, d ->
        val weightKg = weights.lastOrNull()?.weightKg ?: profile?.startWeightKg
        val plan = if (profile != null && weightKg != null) {
            CalorieEngine.plan(
                weightKg = weightKg,
                heightCm = profile.heightCm,
                ageYears = LocalDate.now().year - profile.birthYear,
                sex = profile.sex,
                weeklyLossKg = profile.weeklyLossKg,
                goalWeightKg = profile.goalWeightKg,
                stepGoal = settings.stepGoal,
                strideM = CalorieEngine.strideMeters(profile.heightCm, profile.sex, profile.strideCmOverride),
            )
        } else {
            null
        }
        ProfileUiState(
            profile = profile,
            settings = settings,
            currentWeightKg = weightKg,
            plan = plan,
            hcStatus = d.hc,
            hcConnected = d.connected,
            sensorEnabled = d.sensor,
            hasStepSensor = hasStepSensor,
            message = d.message,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ProfileUiState())

    fun refreshDevice() = viewModelScope.launch {
        val status = health.status()
        val connected = status == HcStatus.AVAILABLE && health.hasStepsPermission()
        device.value = device.value.copy(hc = status, connected = connected, sensor = sensorPrefs.enabled)
    }

    fun saveProfile(
        birthYear: Int,
        sex: Sex,
        heightCm: Double,
        goalWeightKg: Double,
        weeklyLossKg: Double,
        strideCm: Double?,
    ) = viewModelScope.launch {
        val current = state.value.profile ?: return@launch
        repository.saveProfile(
            current.copy(
                birthYear = birthYear,
                sex = sex,
                heightCm = heightCm,
                goalWeightKg = goalWeightKg,
                weeklyLossKg = weeklyLossKg,
                strideCmOverride = strideCm,
            )
        )
    }

    fun setMetric(metric: Boolean) = update { it.copy(metric = metric) }
    fun setTheme(mode: String) = update { it.copy(themeMode = mode) }
    fun setDynamicColor(on: Boolean) = update { it.copy(dynamicColor = on) }
    fun setWaterGoal(ml: Int) = viewModelScope.launch {
        settingsRepository.update { it.copy(waterGoalMl = ml.coerceIn(500, 6_000)) }
        com.stepwise.app.widget.StepWiseWidget.refresh(context)
    }

    fun setStepGoal(goal: Int, auto: Boolean) = viewModelScope.launch { repository.setStepGoal(goal, auto) }

    private fun update(transform: (AppSettings) -> AppSettings) = viewModelScope.launch {
        settingsRepository.update(transform)
    }

    fun setSensor(on: Boolean) {
        sensorPrefs.enabled = on
        if (on) StepCounterService.start(context) else StepCounterService.stop(context)
        device.value = device.value.copy(sensor = on)
    }

    fun export(uri: Uri) = viewModelScope.launch {
        val message = try {
            context.contentResolver.openOutputStream(uri)?.let { repository.exportCsv(it) }
            "Export saved"
        } catch (e: Exception) {
            "Export failed: ${e.message ?: "unknown error"}"
        }
        device.value = device.value.copy(message = message)
    }

    fun clearMessage() {
        device.value = device.value.copy(message = null)
    }

    fun setLock(enabled: Boolean) {
        val id = accounts.activeUserId ?: return
        accounts.setLockEnabled(id, enabled)
    }

    /** Signs out; the screen then restarts the app to show the sign-in screen. */
    fun signOut() {
        StepCounterService.stop(context)
        WaterReminderScheduler.cancelAll(context)
        accounts.signOut()
    }

    /** Deletes this user's account, database and settings. Other users are kept. */
    suspend fun deleteThisUser() {
        val id = accounts.activeUserId ?: return
        StepCounterService.stop(context)
        WaterReminderScheduler.cancelAll(context)
        sensorPrefs.enabled = false
        repository.deleteUserFiles(id)
        accounts.remove(id)
    }

    fun deleteAll() = viewModelScope.launch {
        StepCounterService.stop(context)
        WaterReminderScheduler.cancelAll(context)
        repository.deleteAllData()
    }
}
