package com.stepwise.app.ui.reminders

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.stepwise.app.data.account.AccountManager
import com.stepwise.app.data.settings.AppSettings
import com.stepwise.app.data.settings.SettingsRepository
import com.stepwise.app.domain.VoiceTemplate
import com.stepwise.app.reminder.DroppyVoice
import com.stepwise.app.reminder.VoiceAlarm
import com.stepwise.app.reminder.WaterReminderController
import com.stepwise.app.reminder.WaterReminderScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import javax.inject.Inject

@HiltViewModel
class RemindersViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settingsRepository: SettingsRepository,
    accounts: AccountManager,
) : ViewModel() {

    val settings: StateFlow<AppSettings?> =
        settingsRepository.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val userName: String = accounts.activeUser.value?.firstName ?: ""

    /** Changes that affect timing also move the next alarm. */
    fun updateSchedule(transform: (AppSettings) -> AppSettings) = viewModelScope.launch {
        settingsRepository.update(transform)
        WaterReminderScheduler.reschedule(context, settingsRepository)
    }

    fun update(transform: (AppSettings) -> AppSettings) = viewModelScope.launch {
        settingsRepository.update(transform)
    }

    fun saveReminderText(text: String) = update { it.copy(voiceReminderText = text.take(VoiceTemplate.MAX_LENGTH)) }

    fun saveNagText(text: String) = update { it.copy(voiceNagText = text.take(VoiceTemplate.MAX_LENGTH)) }

    /** What Droppy will actually say for [template], filled with today's values. */
    fun preview(template: String, nag: Boolean): String {
        if (template.isBlank()) {
            return if (nag) DroppyVoice.nagLine(userName, 1) else DroppyVoice.askLine(userName, 250)
        }
        return VoiceTemplate.fill(
            template = template,
            name = userName.ifBlank { "friend" },
            amount = VoiceTemplate.amountWords(250),
            ml = 250,
            time = LocalTime.now().format(DateTimeFormatter.ofPattern("h:mm a")),
            reminder = "Morning glass",
        )
    }

    fun play(template: String, nag: Boolean, rate: Float, pitch: Float) = viewModelScope.launch {
        WaterReminderController.testVoice(context, preview(template, nag), rate, pitch)
    }

    fun canSpeakNow(): Boolean = VoiceAlarm.canSpeakNow(context)

    fun tryReminder() = viewModelScope.launch { WaterReminderController.test(context) }
}
