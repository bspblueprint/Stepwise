package com.stepwise.app.work

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.stepwise.app.MainActivity
import com.stepwise.app.R
import com.stepwise.app.reminder.WaterReminderScheduler
import com.stepwise.app.widget.DroppyFrames

object Notifications {
    const val CHANNEL_TRACKING = "tracking"
    const val CHANNEL_NUDGES = "nudges"
    const val CHANNEL_ACHIEVEMENTS = "achievements"
    const val CHANNEL_WATER = "water_reminders"
    /** Old alarm-tone channel that played on the alarm volume; removed in favour of [CHANNEL_WATER_ALARM]. */
    private const val CHANNEL_WATER_ALARM_OLD = "water_reminders_alarm"
    const val CHANNEL_WATER_ALARM = "water_reminders_alarm_tone"
    const val CHANNEL_WORKOUT = "workout_live"

    const val ID_TRACKING = 1
    const val ID_NUDGE = 2
    const val ID_WATER = 3
    const val ID_WORKOUT = 4
    private const val ID_ACHIEVEMENT_BASE = 100

    fun ensureChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        // A channel's sound settings can't change once created, so the old alarm-volume one is replaced.
        manager.deleteNotificationChannel(CHANNEL_WATER_ALARM_OLD)
        manager.createNotificationChannels(
            listOf(
                NotificationChannel(CHANNEL_TRACKING, "Step counting", NotificationManager.IMPORTANCE_MIN).apply {
                    description = "Shown while the phone step counter is running"
                    setShowBadge(false)
                },
                NotificationChannel(CHANNEL_WORKOUT, "Live workout", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Live time, steps, distance and speed while you walk or cycle"
                    setShowBadge(false)
                    lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
                },
                NotificationChannel(CHANNEL_NUDGES, "Reminders", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "Goal, streak and move reminders"
                },
                NotificationChannel(CHANNEL_ACHIEVEMENTS, "Achievements", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "Badges you unlock"
                },
                NotificationChannel(CHANNEL_WATER, "Water reminders", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Reminders to drink water, with the normal notification sound"
                    enableVibration(true)
                    vibrationPattern = longArrayOf(0, 300, 200, 300)
                },
                NotificationChannel(CHANNEL_WATER_ALARM, "Water reminders (alarm tone)", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Reminders to drink water, using your alarm tone at notification volume"
                    setSound(
                        RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build(),
                    )
                    enableVibration(true)
                    vibrationPattern = longArrayOf(0, 500, 300, 500, 300, 500)
                },
            )
        )
    }

    private fun openAppIntent(context: Context): PendingIntent = PendingIntent.getActivity(
        context,
        0,
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun tracking(context: Context, text: String): Notification =
        NotificationCompat.Builder(context, CHANNEL_TRACKING)
            .setSmallIcon(R.drawable.ic_stat_steps)
            .setContentTitle("Counting steps")
            .setContentText(text)
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openAppIntent(context))
            .build()

    fun canPost(context: Context): Boolean {
        val permissionOk = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        return permissionOk && NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    fun nudge(context: Context, title: String, text: String) = post(context, ID_NUDGE, CHANNEL_NUDGES, title, text)

    fun achievement(context: Context, index: Int, title: String, text: String) =
        post(context, ID_ACHIEVEMENT_BASE + index, CHANNEL_ACHIEVEMENTS, title, text)

    /** Water reminder asking "Did you drink?" with Drank it / Skip / Snooze buttons. */
    fun waterReminder(context: Context, title: String, text: String, alarmTone: Boolean, nag: Boolean) {
        if (!canPost(context)) return
        ensureChannels(context)
        val openPopup = PendingIntent.getActivity(
            context,
            5,
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra(MainActivity.EXTRA_WATER_REMINDER, true),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val builder = NotificationCompat.Builder(context, if (alarmTone) CHANNEL_WATER_ALARM else CHANNEL_WATER)
            .setSmallIcon(R.drawable.ic_stat_water)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(false)
            .setOngoing(!nag)
            .setTimeoutAfter(WaterReminderScheduler.NAG_AFTER_MIN * 60_000L)
            .setColor(0xFF00A8E8.toInt())
            .setLargeIcon(DroppyFrames.notificationPortrait(nag))
            .setContentIntent(openPopup)
            .setDeleteIntent(
                WaterReminderScheduler.pending(context, WaterReminderScheduler.RC_SILENCE, WaterReminderScheduler.ACTION_SILENCE),
            )
            .addAction(
                R.drawable.ic_stat_water,
                "Drank it \u2713",
                WaterReminderScheduler.pending(context, WaterReminderScheduler.RC_DRANK, WaterReminderScheduler.ACTION_DRANK),
            )
        if (!nag) {
            builder.addAction(
                R.drawable.ic_stat_water,
                "Skip",
                WaterReminderScheduler.pending(context, WaterReminderScheduler.RC_SKIP, WaterReminderScheduler.ACTION_SKIP),
            )
        }
        builder.addAction(
            R.drawable.ic_stat_water,
            "Snooze ${WaterReminderScheduler.SNOOZE_MIN} min",
            WaterReminderScheduler.pending(context, WaterReminderScheduler.RC_SNOOZE, WaterReminderScheduler.ACTION_SNOOZE),
        )
        try {
            NotificationManagerCompat.from(context).notify(ID_WATER, builder.build())
        } catch (e: SecurityException) {
            // Permission revoked between the check and the post.
        }
    }

    fun cancelWaterReminder(context: Context) {
        NotificationManagerCompat.from(context).cancel(ID_WATER)
    }

    private fun post(context: Context, id: Int, channel: String, title: String, text: String) {
        if (!canPost(context)) return
        ensureChannels(context)
        val notification = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_stat_steps)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setContentIntent(openAppIntent(context))
            .build()
        try {
            NotificationManagerCompat.from(context).notify(id, notification)
        } catch (e: SecurityException) {
            // Permission revoked between the check and the post.
        }
    }
}
