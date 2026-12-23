package dev.kuntal.cockpit.voice.core.speech

import dev.kuntal.cockpit.voice.core.WakeOption

/**
 * Where in the audio the wake phrase began, from the free-form recogniser's timed words
 * (`{"result" : [{"conf" : 1.0, "end" : 1.35, "start" : 1.02, "word" : "hey"}, ...], "text" : ...}`). What was said before it is nobody's
 * business but the driver's, and is cut off before anything is sent. The start and not the end: the recogniser puts the end up to
 * 0.1 s late (docs/SPEECH.md), which in "Hey Meg volume up" said in one breath is the beginning of "volume".
 */
object WakeSpan {
    /** Ms from the start of the audio, or null when the phrase is not among the words. The last one counts, when it was said twice. */
    fun startMs(json: String, phrases: List<WakeOption>): Int? {
        val words = RX_WORD.findAll(json).map { it.groupValues[2] to (it.groupValues[1].toDouble() * MS).toInt() }.toList()
        return words.indices.reversed().firstOrNull { i -> phrases.any { it.beginsAt(words.map { w -> w.first }, i) } }?.let { words[it].second }
    }

    private fun WakeOption.beginsAt(w: List<String>, i: Int): Boolean {
        val name = if (alone) i else i + 1
        if (!alone && w[i] !in looseGreetings) return false
        return nameAt(w, name) || (oneWordBetween && nameAt(w, name + 1))
    }

    private fun WakeOption.nameAt(w: List<String>, i: Int) =
        looseNames.any { n -> n.split(' ').let { parts -> parts.indices.all { w.getOrNull(i + it) == parts[it] } } }

    private const val MS = 1_000
    private val RX_WORD = Regex("\"start\"\\s*:\\s*([0-9.]+)\\s*,\\s*\"word\"\\s*:\\s*\"([^\"]*)\"")
}
