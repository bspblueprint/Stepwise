package com.stepwise.app.domain

/**
 * The user's own voice-alarm messages, typed in Settings. Placeholders are filled in when the
 * reminder fires, so one message works for every reminder of the day.
 */
object VoiceTemplate {
    data class Token(val token: String, val meaning: String)

    val TOKENS: List<Token> = listOf(
        Token("{name}", "your name"),
        Token("{amount}", "a glass / 2 glasses / a few sips"),
        Token("{ml}", "amount in ml"),
        Token("{time}", "current time"),
        Token("{reminder}", "reminder name, e.g. Morning glass"),
    )

    const val SAMPLE_REMINDER =
        "Hey {name}! It's {time}. Time for {amount} of water. Did you drink it? Tap Drank it, or Skip."
    const val SAMPLE_NAG =
        "{name}, you skipped your water! Droppy is drying up. Please drink {amount} now."

    const val MAX_LENGTH = 240

    fun fill(template: String, name: String, amount: String, ml: Int, time: String, reminder: String): String =
        template
            .replace("{name}", name, ignoreCase = true)
            .replace("{amount}", amount, ignoreCase = true)
            .replace("{ml}", "$ml ml", ignoreCase = true)
            .replace("{time}", time, ignoreCase = true)
            .replace("{reminder}", reminder, ignoreCase = true)
            .replace(Regex("\\s+"), " ")
            .trim()

    /** "a glass", "2 glasses" or "a few sips" for an amount in ml. */
    fun amountWords(ml: Int): String = when {
        ml >= 500 -> "2 glasses"
        ml <= 150 -> "a few sips"
        else -> "a glass"
    }
}
