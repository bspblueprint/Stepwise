package com.stepwise.app.reminder

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioManager
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import com.stepwise.app.domain.VoiceTemplate
import java.util.Locale
import kotlin.coroutines.resume

/**
 * Speaks a reminder out loud with the phone's text-to-speech engine, at media volume,
 * so the normal volume buttons control how loud Droppy is.
 * Stays quiet when the phone is on silent or vibrate, or Do Not Disturb is on.
 *
 * The voice stops at once when you press a volume or power button, pick up and wake
 * or unlock the phone, tap or dismiss the reminder, or touch or open the app.
 */
object VoiceAlarm {

    /** Screen-on and unlock right after the voice starts may be the phone waking for the reminder itself. */
    private const val WAKE_GRACE_MS = 3_000L
    private const val ACTION_VOLUME_CHANGED = "android.media.VOLUME_CHANGED_ACTION"

    private val lock = Any()
    private val speaking = mutableSetOf<TextToSpeech>()
    private var startedAt = 0L
    private var silencer: BroadcastReceiver? = null

    fun canSpeakNow(context: Context): Boolean {
        val audio = context.getSystemService(AudioManager::class.java)
        val notifications = context.getSystemService(NotificationManager::class.java)
        return audio.ringerMode == AudioManager.RINGER_MODE_NORMAL &&
            notifications.currentInterruptionFilter == NotificationManager.INTERRUPTION_FILTER_ALL
    }

    /** Silences Droppy right now, if it is talking. Safe to call from anywhere, any time. */
    fun stop() {
        val engines = synchronized(lock) { speaking.toList() }
        engines.forEach { runCatching { it.stop() } }
    }

    suspend fun speak(context: Context, text: String, rate: Float = 0.95f, pitch: Float = 1.2f): Boolean = withTimeoutOrNull(20_000L) {
        val tts = create(context) ?: return@withTimeoutOrNull false
        try {
            val india = Locale("en", "IN")
            val result = tts.setLanguage(india)
            if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                tts.setLanguage(Locale.getDefault())
            }
            tts.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            tts.setPitch(pitch.coerceIn(0.5f, 2f))
            tts.setSpeechRate(rate.coerceIn(0.5f, 2f))
            suspendCancellableCoroutine<Boolean> { cont ->
                tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) = Unit

                    override fun onDone(utteranceId: String?) {
                        if (cont.isActive) cont.resume(true)
                    }

                    override fun onStop(utteranceId: String?, interrupted: Boolean) {
                        if (cont.isActive) cont.resume(false)
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        if (cont.isActive) cont.resume(false)
                    }
                })
                cont.invokeOnCancellation { runCatching { tts.stop() } }
                track(context, tts)
                val started = tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "droppy")
                if (started != TextToSpeech.SUCCESS && cont.isActive) cont.resume(false)
            }
        } finally {
            untrack(context, tts)
            tts.shutdown()
        }
    } ?: false

    private fun track(context: Context, tts: TextToSpeech) {
        val app = context.applicationContext
        synchronized(lock) {
            speaking += tts
            startedAt = SystemClock.elapsedRealtime()
            if (silencer != null) return
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(c: Context, intent: Intent) {
                    val sinceStart = SystemClock.elapsedRealtime() - synchronized(lock) { startedAt }
                    when (intent.action) {
                        Intent.ACTION_SCREEN_ON,
                        Intent.ACTION_USER_PRESENT,
                        -> if (sinceStart > WAKE_GRACE_MS) stop()
                        else -> stop()
                    }
                }
            }
            val filter = IntentFilter().apply {
                addAction(ACTION_VOLUME_CHANGED)
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_USER_PRESENT)
            }
            runCatching {
                ContextCompat.registerReceiver(app, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
                silencer = receiver
            }
        }
    }

    private fun untrack(context: Context, tts: TextToSpeech) {
        val app = context.applicationContext
        synchronized(lock) {
            speaking -= tts
            if (speaking.isEmpty()) {
                silencer?.let { runCatching { app.unregisterReceiver(it) } }
                silencer = null
            }
        }
    }

    private suspend fun create(context: Context): TextToSpeech? = withContext(Dispatchers.Main) {
        suspendCancellableCoroutine<TextToSpeech?> { cont ->
            var engine: TextToSpeech? = null
            engine = TextToSpeech(context.applicationContext) { status ->
                if (!cont.isActive) return@TextToSpeech
                if (status == TextToSpeech.SUCCESS) {
                    cont.resume(engine)
                } else {
                    engine?.shutdown()
                    cont.resume(null)
                }
            }
        }
    }
}

/** Droppy's lines: spoken out loud and shown in notifications. */
object DroppyVoice {
    private fun pick(list: List<String>): String =
        list[Math.floorMod((System.currentTimeMillis() / 60_000L).toInt(), list.size)]

    private fun amountWords(ml: Int): String = VoiceTemplate.amountWords(ml) + " of water"

    fun askLine(name: String?, ml: Int): String {
        val who = name?.takeIf { it.isNotBlank() } ?: "friend"
        val amount = amountWords(ml)
        return pick(
            listOf(
                "Hey $who! Droppy here. Time for $amount. Did you drink it? Tap Drank it, or Skip.",
                "Attention please, $who. Your water tank is running low. Please drink $amount. Did you drink it?",
                "$who, this is your friendly water drop speaking. Drink $amount, or I will turn into a raisin! Did you drink it?",
                "Ding ding! Hydration time, $who. $amount, please. Then tap Drank it.",
            )
        )
    }

    fun nagLine(name: String?, level: Int): String {
        val who = name?.takeIf { it.isNotBlank() } ?: "friend"
        return when (level) {
            1 -> "Hello? $who? You skipped your water. Droppy is feeling dizzy. Please drink a glass now!"
            2 -> "Oh no, $who! I'm turning into a raisin. A wrinkly, sad raisin. Water, please!"
            else -> "Excuse me, $who. The desert called. It wants its human back. Drink some water right now!"
        }
    }

    /** Notification title for a reminder: the same yes/no question every time. */
    fun askTitle(label: String, ml: Int): String =
        "\uD83D\uDCA7 Did you drink ${VoiceTemplate.amountWords(ml)}? \u00B7 ${label.ifBlank { "Water break" }}"

    fun nagTitle(level: Int): String = when (level) {
        1 -> "\uD83D\uDE35 Droppy is fainting! Did you drink yet?"
        2 -> "\uD83C\uDF47 Droppy is a raisin now. Did you drink yet?"
        else -> "\uD83C\uDFDC\uFE0F Desert mode! Did you drink yet?"
    }
}
