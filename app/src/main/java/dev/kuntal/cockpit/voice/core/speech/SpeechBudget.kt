package dev.kuntal.cockpit.voice.core.speech

/**
 * How much audio was sent to the paid recogniser on [day], in ms. Past [DAY_MS] it is used no more that day, so a microphone that
 * never falls silent, or a fault here, cannot run up a bill: an hour of audio is about 0.27 US dollars, and some 350 commands.
 */
data class SpeechBudget(val day: Long = 0, val sentMs: Long = 0) {
    fun left(today: Long): Boolean = day != today || sentMs < DAY_MS

    fun plus(today: Long, ms: Int): SpeechBudget = if (day == today) copy(sentMs = sentMs + ms) else SpeechBudget(today, ms.toLong())

    companion object { const val DAY_MS = 3_600_000L }
}
