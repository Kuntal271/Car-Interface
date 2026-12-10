package dev.kuntal.cockpit.voice.core

/**
 * Decides whether a free-form transcript from the on-device recogniser contains the wake phrase. The small Indian-English model
 * writes "Meg" in a few ways; requiring a greeting word right before it keeps ordinary speech ("message", "mega", a song lyric with
 * "Meg" alone) from waking her. Tested against speech in docs/VOICE.md 3.2.
 */
object WakePhrase {
    private val RX = Regex("\\b(hey|hi|okay|ok|hay|he)\\s+(meg|mag|megan|meghan|meggie|meggy)\\b")
    fun heard(transcript: String): Boolean = RX.containsMatchIn(transcript.lowercase())
}
