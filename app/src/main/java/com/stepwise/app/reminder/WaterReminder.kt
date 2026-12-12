package com.stepwise.app.reminder

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import com.stepwise.app.data.settings.AppSettings
import com.stepwise.app.data.settings.SettingsRepository
import com.stepwise.app.domain.VoiceTemplate
import com.stepwise.app.di.AppEntryPoint
import com.stepwise.app.domain.ReminderMath
import com.stepwise.app.domain.WaterPlan
import com.stepwise.app.widget.StepWiseWidget
import com.stepwise.app.work.Notifications
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Schedules water reminders with AlarmManager so they fire on time even in Doze.
 * Two modes: the day plan (fixed times) or every N minutes inside a window.
 */
object WaterReminderScheduler {
    const val ACTION_REMIND = "com.stepwise.app.action.WATER_REMIND"
    const val ACTION_NAG = "com.stepwise.app.action.WATER_NAG"
    const val ACTION_SNOOZE_FIRE = "com.stepwise.app.action.WATER_SNOOZE_FIRE"
    const val ACTION_REFRESH = "com.stepwise.app.action.WATER_WIDGET_REFRESH"
    const val ACTION_DRANK = "com.stepwise.app.action.WATER_DRANK"
    const val ACTION_SKIP = "com.stepwise.app.action.WATER_SKIP"
    const val ACTION_SNOOZE = "com.stepwise.app.action.WATER_SNOOZE"
    const val ACTION_SILENCE = "com.stepwise.app.action.WATER_SILENCE"

    const val SNOOZE_MIN = 15L
    const val NAG_AFTER_MIN = 20L
    const val CELEBRATE_MS = 2 * 60_000L

    private const val RC_REMIND = 4001
    const val RC_DRANK = 4002
    const val RC_SNOOZE = 4003
    private const val RC_NAG = 4004
    private const val RC_SNOOZE_FIRE = 4005
    private const val RC_REFRESH = 4006
    const val RC_SKIP = 4007
    const val RC_SILENCE = 4008

    fun canUseExactAlarms(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        return context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()
    }

    fun exactAlarmSettingsIntent(context: Context): Intent? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
        return Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    /** Sets (or cancels) the next scheduled reminder from the current settings. */
    suspend fun reschedule(context: Context, settings: SettingsRepository) {
        val s = settings.current()
        cancel(context, RC_REMIND, ACTION_REMIND)
        if (!s.waterRemindEnabled || !s.onboarded) {
            settings.update { it.copy(nextWaterReminderAt = 0) }
            StepWiseWidget.refresh(context)
            return
        }
        val zone = ZoneId.systemDefault()
        val now = LocalDateTime.now(zone)
        val (next, ml, label) = if (s.waterMode == "plan") {
            val (time, slot) = WaterPlan.next(now, WaterPlan.wakeFromMinutes(s.wakeMinutes))
            Triple(time, slot.amountMl, slot.label)
        } else {
            Triple(ReminderMath.nextWaterReminder(now, s.waterIntervalMin, s.waterStartHour, s.waterEndHour), 250, "Water break")
        }
        val millis = next.atZone(zone).toInstant().toEpochMilli()
        setExact(context, millis, RC_REMIND, ACTION_REMIND)
        settings.update { it.copy(nextWaterReminderAt = millis, nextWaterMl = ml, nextWaterLabel = label) }
        StepWiseWidget.refresh(context)
    }

    fun scheduleNag(context: Context, minutes: Long = NAG_AFTER_MIN) =
        setExact(context, System.currentTimeMillis() + minutes * 60_000L, RC_NAG, ACTION_NAG)

    fun cancelNag(context: Context) = cancel(context, RC_NAG, ACTION_NAG)

    fun scheduleSnooze(context: Context) =
        setExact(context, System.currentTimeMillis() + SNOOZE_MIN * 60_000L, RC_SNOOZE_FIRE, ACTION_SNOOZE_FIRE)

    /** Redraws widgets after the short "thank you" animation ends. Inexact is fine here. */
    fun scheduleWidgetRefresh(context: Context, atMillis: Long) {
        context.getSystemService(AlarmManager::class.java)
            .set(AlarmManager.RTC, atMillis, pending(context, RC_REFRESH, ACTION_REFRESH))
    }

    fun cancelAll(context: Context) {
        cancel(context, RC_REMIND, ACTION_REMIND)
        cancel(context, RC_NAG, ACTION_NAG)
        cancel(context, RC_SNOOZE_FIRE, ACTION_SNOOZE_FIRE)
    }

    /** "Next reminder 15:00" or "Next reminder tomorrow 06:40"; null when off. */
    fun nextLabel(nextAtMillis: Long, enabled: Boolean): String? {
        if (!enabled || nextAtMillis <= 0) return null
        val zone = ZoneId.systemDefault()
        val next = Instant.ofEpochMilli(nextAtMillis).atZone(zone)
        val time = next.toLocalTime().format(DateTimeFormatter.ofPattern("HH:mm"))
        return if (next.toLocalDate() == LocalDate.now(zone)) "Next reminder $time" else "Next reminder tomorrow $time"
    }

    fun pending(context: Context, requestCode: Int, action: String): PendingIntent = PendingIntent.getBroadcast(
        context,
        requestCode,
        Intent(context, WaterReminderReceiver::class.java).setAction(action),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun setExact(context: Context, atMillis: Long, requestCode: Int, action: String) {
        val alarmManager = context.getSystemService(AlarmManager::class.java)
        val intent = pending(context, requestCode, action)
        try {
            if (canUseExactAlarms(context)) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, intent)
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, intent)
            }
        } catch (e: SecurityException) {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, intent)
        }
    }

    private fun cancel(context: Context, requestCode: Int, action: String) {
        context.getSystemService(AlarmManager::class.java).cancel(pending(context, requestCode, action))
    }
}

/**
 * What happens at each step of a reminder:
 *  1. Reminder time: ask "Did you drink?" in a notification, on the widget and out loud.
 *  2. "Drank it": log the water, say thanks with a happy animation.
 *  3. "Skip", or no answer within 20 minutes: Droppy gets more and more dramatic
 *     (fainting, then a raisin, then the desert) until you drink, with one nag.
 */
object WaterReminderController {
    private fun deps(context: Context) =
        EntryPointAccessors.fromApplication(context.applicationContext, AppEntryPoint::class.java)

    private fun today(): Long = LocalDate.now().toEpochDay()

    suspend fun onScheduledReminder(context: Context) {
        val ep = deps(context)
        val settings = ep.settings()
        val repository = ep.repository()
        val s = settings.current()
        val ml = s.nextWaterMl
        val label = s.nextWaterLabel.ifBlank { "Water break" }

        WaterReminderScheduler.reschedule(context, settings)
        if (!s.onboarded || !s.waterRemindEnabled) return

        val now = System.currentTimeMillis()
        val total = repository.waterToday()
        val last = repository.lastWaterAt()
        val drankRecently = last != null && now - last < 30 * 60_000L
        if (total >= s.waterGoalMl || drankRecently) return

        settings.update { it.copy(pendingWaterAt = now, pendingWaterMl = ml, pendingWaterLabel = label) }
        WaterReminderScheduler.scheduleNag(context)
        alert(context, nag = false)
    }

    /**
     * Notification + widget + voice. The voice reads exactly the text the notification shows:
     * the user's own message from Settings if they wrote one, otherwise one of Droppy's lines.
     */
    private suspend fun alert(context: Context, nag: Boolean) {
        val ep = deps(context)
        val s = ep.settings().current()
        val name = ep.accounts().activeUser.value?.firstName ?: ""
        val level = if (s.waterSkipDay == today()) s.waterSkipLevel else 0
        val message = message(s, name, nag, level)
        val title = if (nag) DroppyVoice.nagTitle(level) else DroppyVoice.askTitle(s.pendingWaterLabel, s.pendingWaterMl)
        Notifications.waterReminder(context, title, message, s.waterAlarmSound, nag)
        StepWiseWidget.refresh(context)
        if (s.waterVoice && VoiceAlarm.canSpeakNow(context)) {
            VoiceAlarm.speak(context, message, s.voiceRate, s.voicePitch)
        }
    }

    fun message(s: AppSettings, name: String, nag: Boolean, level: Int): String {
        val custom = if (nag) s.voiceNagText else s.voiceReminderText
        if (custom.isNotBlank()) {
            return VoiceTemplate.fill(
                template = custom,
                name = name.ifBlank { "friend" },
                amount = VoiceTemplate.amountWords(s.pendingWaterMl),
                ml = s.pendingWaterMl,
                time = LocalTime.now().format(DateTimeFormatter.ofPattern("h:mm a")),
                reminder = s.pendingWaterLabel.ifBlank { "Water break" },
            )
        }
        return if (nag) DroppyVoice.nagLine(name, level) else DroppyVoice.askLine(name, s.pendingWaterMl)
    }

    /** Logs the water. The repository clears the pending reminder and any skip state. */
    suspend fun drank(context: Context, ml: Int? = null) {
        VoiceAlarm.stop()
        val ep = deps(context)
        val amount = ml ?: ep.settings().current().pendingWaterMl.takeIf { it > 0 } ?: 250
        ep.repository().logWater(amount)
    }

    suspend fun skip(context: Context) {
        VoiceAlarm.stop()
        val settings = deps(context).settings()
        val day = today()
        settings.update {
            it.copy(
                pendingWaterAt = 0,
                waterSkipLevel = if (it.waterSkipDay == day) (it.waterSkipLevel + 1).coerceAtMost(3) else 1,
                waterSkipDay = day,
            )
        }
        Notifications.cancelWaterReminder(context)
        WaterReminderScheduler.scheduleNag(context)
        StepWiseWidget.refresh(context)
    }

    /** 20 minutes later: an unanswered reminder counts as a skip; then Droppy complains once. */
    suspend fun onNag(context: Context) {
        val settings = deps(context).settings()
        val s = settings.current()
        if (!s.onboarded || !s.waterRemindEnabled) return
        val day = today()
        if (s.pendingWaterAt > 0) {
            settings.update {
                it.copy(
                    pendingWaterAt = 0,
                    waterSkipLevel = if (it.waterSkipDay == day) (it.waterSkipLevel + 1).coerceAtMost(3) else 1,
                    waterSkipDay = day,
                )
            }
        }
        val after = settings.current()
        if (after.waterSkipDay == day && after.waterSkipLevel > 0) alert(context, nag = true)
    }

    suspend fun snooze(context: Context) {
        VoiceAlarm.stop()
        Notifications.cancelWaterReminder(context)
        WaterReminderScheduler.cancelNag(context)
        WaterReminderScheduler.scheduleSnooze(context)
    }

    suspend fun onSnoozeFire(context: Context) {
        val s = deps(context).settings().current()
        if (s.pendingWaterAt > 0) {
            WaterReminderScheduler.scheduleNag(context)
            alert(context, nag = false)
        }
    }

    /** Fires a reminder right now so the user can see the widget, hear the voice and try the buttons. */
    suspend fun test(context: Context) {
        val settings = deps(context).settings()
        settings.update {
            it.copy(pendingWaterAt = System.currentTimeMillis(), pendingWaterMl = 250, pendingWaterLabel = "Test reminder")
        }
        alert(context, nag = false)
    }

    /** Speaks [text] (or the saved reminder message) with the given or saved speed and pitch. */
    suspend fun testVoice(context: Context, text: String? = null, rate: Float? = null, pitch: Float? = null) {
        val ep = deps(context)
        val s = ep.settings().current()
        val name = ep.accounts().activeUser.value?.firstName ?: ""
        val line = text ?: message(s.copy(pendingWaterMl = 250, pendingWaterLabel = "Morning glass"), name, nag = false, level = 0)
        VoiceAlarm.speak(context, line, rate ?: s.voiceRate, pitch ?: s.voicePitch)
    }
}

/** Receives the alarms and the notification buttons. */
class WaterReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val appContext = context.applicationContext
        val action = intent.action ?: return
        // Any tap on the reminder (a button, or swiping it away) silences Droppy straight away.
        if (action in SILENCING_ACTIONS) VoiceAlarm.stop()
        if (action == WaterReminderScheduler.ACTION_SILENCE) return
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                handle(appContext, action)
            } finally {
                pending.finish()
            }
        }
    }

    private companion object {
        val SILENCING_ACTIONS = setOf(
            WaterReminderScheduler.ACTION_DRANK,
            WaterReminderScheduler.ACTION_SKIP,
            WaterReminderScheduler.ACTION_SNOOZE,
            WaterReminderScheduler.ACTION_SILENCE,
        )
    }

    private suspend fun handle(context: Context, action: String) {
        when (action) {
            WaterReminderScheduler.ACTION_REMIND -> WaterReminderController.onScheduledReminder(context)
            WaterReminderScheduler.ACTION_NAG -> WaterReminderController.onNag(context)
            WaterReminderScheduler.ACTION_SNOOZE_FIRE -> WaterReminderController.onSnoozeFire(context)
            WaterReminderScheduler.ACTION_DRANK -> WaterReminderController.drank(context)
            WaterReminderScheduler.ACTION_SKIP -> WaterReminderController.skip(context)
            WaterReminderScheduler.ACTION_SNOOZE -> WaterReminderController.snooze(context)
            WaterReminderScheduler.ACTION_REFRESH -> StepWiseWidget.refresh(context)
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_TIME_CHANGED,
            -> {
                val settings = EntryPointAccessors.fromApplication(context, AppEntryPoint::class.java).settings()
                WaterReminderScheduler.reschedule(context, settings)
            }
        }
    }
}
