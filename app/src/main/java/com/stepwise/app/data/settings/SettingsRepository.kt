package com.stepwise.app.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import com.stepwise.app.data.account.AccountManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

data class AppSettings(
    val onboarded: Boolean = false,
    val metric: Boolean = true,
    val stepGoal: Int = 7_000,
    val autoStepGoal: Boolean = true,
    val waterGoalMl: Int = 2_500,
    val themeMode: String = "system",
    val dynamicColor: Boolean = true,
    val remindGoal: Boolean = true,
    val remindSedentary: Boolean = false,
    val remindStreak: Boolean = true,
    val activeStartHour: Int = 8,
    val activeEndHour: Int = 21,
    val lastGoalAdaptDay: Long = -1,
    val lastSyncAt: Long = 0,
    val lastCelebratedDay: Long = -1,
    val waterRemindEnabled: Boolean = false,
    val waterIntervalMin: Int = 90,
    val waterStartHour: Int = 8,
    val waterEndHour: Int = 21,
    val waterAlarmSound: Boolean = false,
    val nextWaterReminderAt: Long = 0,
    val waterMode: String = "plan",
    val wakeMinutes: Int = 390,
    val waterVoice: Boolean = true,
    val nextWaterMl: Int = 250,
    val nextWaterLabel: String = "",
    val pendingWaterAt: Long = 0,
    val pendingWaterMl: Int = 250,
    val pendingWaterLabel: String = "",
    val waterSkipLevel: Int = 0,
    val waterSkipDay: Long = -1,
    val waterCelebrateUntil: Long = 0,
    val voiceReminderText: String = "",
    val voiceNagText: String = "",
    val voiceRate: Float = 0.95f,
    val voicePitch: Float = 1.2f,
    val waterShakeUntil: Long = 0,
    val waterShakeFromMl: Int = 0,
    val stepRepairVersion: Int = 0,
    val workoutType: String = "WALK",
    val workoutTarget: String = "TIME",
    val workoutMinutes: Int = 60,
    val workoutSteps: Int = 6_000,
    val walkDistanceM: Int = 5_000,
    val cycleDistanceM: Int = 15_000,
    val workoutVoice: Boolean = true,
)

data class NudgeState(
    val day: Long = -1,
    val count: Int = 0,
    val fired: Set<String> = emptySet(),
    val lastSedentaryHour: Int = -10,
)

/** Settings are stored per user, in "settings_<userId>.preferences_pb". */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class SettingsRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val accounts: AccountManager,
) {
    private val stores = HashMap<String, DataStore<Preferences>>()

    @Synchronized
    private fun storeFor(userId: String): DataStore<Preferences> = stores.getOrPut(userId) {
        PreferenceDataStoreFactory.create(produceFile = { context.preferencesDataStoreFile("settings_$userId") })
    }

    private fun currentStore(): DataStore<Preferences> = storeFor(accounts.activeUserId ?: GUEST)

    private object Keys {
        val onboarded = booleanPreferencesKey("onboarded")
        val metric = booleanPreferencesKey("metric")
        val stepGoal = intPreferencesKey("step_goal")
        val autoStepGoal = booleanPreferencesKey("auto_step_goal")
        val waterGoalMl = intPreferencesKey("water_goal_ml")
        val themeMode = stringPreferencesKey("theme_mode")
        val dynamicColor = booleanPreferencesKey("dynamic_color")
        val remindGoal = booleanPreferencesKey("remind_goal")
        val remindSedentary = booleanPreferencesKey("remind_sedentary")
        val remindStreak = booleanPreferencesKey("remind_streak")
        val activeStartHour = intPreferencesKey("active_start_hour")
        val activeEndHour = intPreferencesKey("active_end_hour")
        val lastGoalAdaptDay = longPreferencesKey("last_goal_adapt_day")
        val lastSyncAt = longPreferencesKey("last_sync_at")
        val lastCelebratedDay = longPreferencesKey("last_celebrated_day")
        val waterRemindEnabled = booleanPreferencesKey("water_remind_enabled")
        val waterIntervalMin = intPreferencesKey("water_interval_min")
        val waterStartHour = intPreferencesKey("water_start_hour")
        val waterEndHour = intPreferencesKey("water_end_hour")
        val waterAlarmSound = booleanPreferencesKey("water_alarm_sound")
        val nextWaterReminderAt = longPreferencesKey("next_water_reminder_at")
        val waterMode = stringPreferencesKey("water_mode")
        val wakeMinutes = intPreferencesKey("wake_minutes")
        val waterVoice = booleanPreferencesKey("water_voice")
        val nextWaterMl = intPreferencesKey("next_water_ml")
        val nextWaterLabel = stringPreferencesKey("next_water_label")
        val pendingWaterAt = longPreferencesKey("pending_water_at")
        val pendingWaterMl = intPreferencesKey("pending_water_ml")
        val pendingWaterLabel = stringPreferencesKey("pending_water_label")
        val waterSkipLevel = intPreferencesKey("water_skip_level")
        val waterSkipDay = longPreferencesKey("water_skip_day")
        val waterCelebrateUntil = longPreferencesKey("water_celebrate_until")
        val voiceReminderText = stringPreferencesKey("voice_reminder_text")
        val voiceNagText = stringPreferencesKey("voice_nag_text")
        val voiceRate = floatPreferencesKey("voice_rate")
        val voicePitch = floatPreferencesKey("voice_pitch")
        val waterShakeUntil = longPreferencesKey("water_shake_until")
        val waterShakeFromMl = intPreferencesKey("water_shake_from_ml")
        val stepRepairVersion = intPreferencesKey("step_repair_version")
        val workoutType = stringPreferencesKey("workout_type")
        val workoutTarget = stringPreferencesKey("workout_target")
        val workoutMinutes = intPreferencesKey("workout_minutes")
        val workoutSteps = intPreferencesKey("workout_steps")
        val walkDistanceM = intPreferencesKey("walk_distance_m")
        val cycleDistanceM = intPreferencesKey("cycle_distance_m")
        val workoutVoice = booleanPreferencesKey("workout_voice")

        val nudgeDay = longPreferencesKey("nudge_day")
        val nudgeCount = intPreferencesKey("nudge_count")
        val nudgeFired = stringSetPreferencesKey("nudge_fired")
        val nudgeSedentaryHour = intPreferencesKey("nudge_sedentary_hour")
    }

    private val data: Flow<Preferences> = accounts.activeUser
        .map { it?.id ?: GUEST }
        .distinctUntilChanged()
        .flatMapLatest { id ->
            storeFor(id).data.catch { e ->
                if (e is IOException) emit(emptyPreferences()) else throw e
            }
        }

    val settings: Flow<AppSettings> = data.map { read(it) }

    suspend fun current(): AppSettings = settings.first()

    suspend fun update(transform: (AppSettings) -> AppSettings) {
        currentStore().edit { prefs ->
            write(prefs, transform(read(prefs)))
        }
    }

    suspend fun nudgeState(): NudgeState = data.map { p ->
        NudgeState(
            day = p[Keys.nudgeDay] ?: -1,
            count = p[Keys.nudgeCount] ?: 0,
            fired = p[Keys.nudgeFired] ?: emptySet(),
            lastSedentaryHour = p[Keys.nudgeSedentaryHour] ?: -10,
        )
    }.first()

    suspend fun saveNudgeState(state: NudgeState) {
        currentStore().edit { p ->
            p[Keys.nudgeDay] = state.day
            p[Keys.nudgeCount] = state.count
            p[Keys.nudgeFired] = state.fired
            p[Keys.nudgeSedentaryHour] = state.lastSedentaryHour
        }
    }

    suspend fun clear() {
        currentStore().edit { it.clear() }
    }

    @Synchronized
    fun deleteFor(userId: String) {
        stores.remove(userId)
        context.preferencesDataStoreFile("settings_$userId").delete()
    }

    private companion object {
        const val GUEST = "guest"
    }

    private fun read(p: Preferences): AppSettings {
        val d = AppSettings()
        return AppSettings(
            onboarded = p[Keys.onboarded] ?: d.onboarded,
            metric = p[Keys.metric] ?: d.metric,
            stepGoal = p[Keys.stepGoal] ?: d.stepGoal,
            autoStepGoal = p[Keys.autoStepGoal] ?: d.autoStepGoal,
            waterGoalMl = p[Keys.waterGoalMl] ?: d.waterGoalMl,
            themeMode = p[Keys.themeMode] ?: d.themeMode,
            dynamicColor = p[Keys.dynamicColor] ?: d.dynamicColor,
            remindGoal = p[Keys.remindGoal] ?: d.remindGoal,
            remindSedentary = p[Keys.remindSedentary] ?: d.remindSedentary,
            remindStreak = p[Keys.remindStreak] ?: d.remindStreak,
            activeStartHour = p[Keys.activeStartHour] ?: d.activeStartHour,
            activeEndHour = p[Keys.activeEndHour] ?: d.activeEndHour,
            lastGoalAdaptDay = p[Keys.lastGoalAdaptDay] ?: d.lastGoalAdaptDay,
            lastSyncAt = p[Keys.lastSyncAt] ?: d.lastSyncAt,
            lastCelebratedDay = p[Keys.lastCelebratedDay] ?: d.lastCelebratedDay,
            waterRemindEnabled = p[Keys.waterRemindEnabled] ?: d.waterRemindEnabled,
            waterIntervalMin = p[Keys.waterIntervalMin] ?: d.waterIntervalMin,
            waterStartHour = p[Keys.waterStartHour] ?: d.waterStartHour,
            waterEndHour = p[Keys.waterEndHour] ?: d.waterEndHour,
            waterAlarmSound = p[Keys.waterAlarmSound] ?: d.waterAlarmSound,
            nextWaterReminderAt = p[Keys.nextWaterReminderAt] ?: d.nextWaterReminderAt,
            waterMode = p[Keys.waterMode] ?: d.waterMode,
            wakeMinutes = p[Keys.wakeMinutes] ?: d.wakeMinutes,
            waterVoice = p[Keys.waterVoice] ?: d.waterVoice,
            nextWaterMl = p[Keys.nextWaterMl] ?: d.nextWaterMl,
            nextWaterLabel = p[Keys.nextWaterLabel] ?: d.nextWaterLabel,
            pendingWaterAt = p[Keys.pendingWaterAt] ?: d.pendingWaterAt,
            pendingWaterMl = p[Keys.pendingWaterMl] ?: d.pendingWaterMl,
            pendingWaterLabel = p[Keys.pendingWaterLabel] ?: d.pendingWaterLabel,
            waterSkipLevel = p[Keys.waterSkipLevel] ?: d.waterSkipLevel,
            waterSkipDay = p[Keys.waterSkipDay] ?: d.waterSkipDay,
            waterCelebrateUntil = p[Keys.waterCelebrateUntil] ?: d.waterCelebrateUntil,
            voiceReminderText = p[Keys.voiceReminderText] ?: d.voiceReminderText,
            voiceNagText = p[Keys.voiceNagText] ?: d.voiceNagText,
            voiceRate = p[Keys.voiceRate] ?: d.voiceRate,
            voicePitch = p[Keys.voicePitch] ?: d.voicePitch,
            waterShakeUntil = p[Keys.waterShakeUntil] ?: d.waterShakeUntil,
            waterShakeFromMl = p[Keys.waterShakeFromMl] ?: d.waterShakeFromMl,
            stepRepairVersion = p[Keys.stepRepairVersion] ?: d.stepRepairVersion,
            workoutType = p[Keys.workoutType] ?: d.workoutType,
            workoutTarget = p[Keys.workoutTarget] ?: d.workoutTarget,
            workoutMinutes = p[Keys.workoutMinutes] ?: d.workoutMinutes,
            workoutSteps = p[Keys.workoutSteps] ?: d.workoutSteps,
            walkDistanceM = p[Keys.walkDistanceM] ?: d.walkDistanceM,
            cycleDistanceM = p[Keys.cycleDistanceM] ?: d.cycleDistanceM,
            workoutVoice = p[Keys.workoutVoice] ?: d.workoutVoice,
        )
    }

    private fun write(p: MutablePreferences, s: AppSettings) {
        p[Keys.onboarded] = s.onboarded
        p[Keys.metric] = s.metric
        p[Keys.stepGoal] = s.stepGoal
        p[Keys.autoStepGoal] = s.autoStepGoal
        p[Keys.waterGoalMl] = s.waterGoalMl
        p[Keys.themeMode] = s.themeMode
        p[Keys.dynamicColor] = s.dynamicColor
        p[Keys.remindGoal] = s.remindGoal
        p[Keys.remindSedentary] = s.remindSedentary
        p[Keys.remindStreak] = s.remindStreak
        p[Keys.activeStartHour] = s.activeStartHour
        p[Keys.activeEndHour] = s.activeEndHour
        p[Keys.lastGoalAdaptDay] = s.lastGoalAdaptDay
        p[Keys.lastSyncAt] = s.lastSyncAt
        p[Keys.lastCelebratedDay] = s.lastCelebratedDay
        p[Keys.waterRemindEnabled] = s.waterRemindEnabled
        p[Keys.waterIntervalMin] = s.waterIntervalMin
        p[Keys.waterStartHour] = s.waterStartHour
        p[Keys.waterEndHour] = s.waterEndHour
        p[Keys.waterAlarmSound] = s.waterAlarmSound
        p[Keys.nextWaterReminderAt] = s.nextWaterReminderAt
        p[Keys.waterMode] = s.waterMode
        p[Keys.wakeMinutes] = s.wakeMinutes
        p[Keys.waterVoice] = s.waterVoice
        p[Keys.nextWaterMl] = s.nextWaterMl
        p[Keys.nextWaterLabel] = s.nextWaterLabel
        p[Keys.pendingWaterAt] = s.pendingWaterAt
        p[Keys.pendingWaterMl] = s.pendingWaterMl
        p[Keys.pendingWaterLabel] = s.pendingWaterLabel
        p[Keys.waterSkipLevel] = s.waterSkipLevel
        p[Keys.waterSkipDay] = s.waterSkipDay
        p[Keys.waterCelebrateUntil] = s.waterCelebrateUntil
        p[Keys.voiceReminderText] = s.voiceReminderText
        p[Keys.voiceNagText] = s.voiceNagText
        p[Keys.voiceRate] = s.voiceRate
        p[Keys.voicePitch] = s.voicePitch
        p[Keys.waterShakeUntil] = s.waterShakeUntil
        p[Keys.waterShakeFromMl] = s.waterShakeFromMl
        p[Keys.stepRepairVersion] = s.stepRepairVersion
        p[Keys.workoutType] = s.workoutType
        p[Keys.workoutTarget] = s.workoutTarget
        p[Keys.workoutMinutes] = s.workoutMinutes
        p[Keys.workoutSteps] = s.workoutSteps
        p[Keys.walkDistanceM] = s.walkDistanceM
        p[Keys.cycleDistanceM] = s.cycleDistanceM
        p[Keys.workoutVoice] = s.workoutVoice
    }
}
