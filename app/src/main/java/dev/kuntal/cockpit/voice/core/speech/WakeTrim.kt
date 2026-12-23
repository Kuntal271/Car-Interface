package dev.kuntal.cockpit.voice.core.speech

import dev.kuntal.cockpit.voice.core.LocalGrammar
import dev.kuntal.cockpit.voice.core.WakePhrase

/**
 * Takes the wake phrase off the front of what was heard after a wake. The audio sent begins with the phrase itself, so that the word
 * right after it is never clipped, and a recogniser writes "Hey Meg" in many ways. Only for a listen the wake word opened: the phrase
 * is known to be there, so this can be far more forgiving than the wake word itself, which must not mistake talk for it.
 *
 * 1. A greeting and a name of the wake word's own sound-alikes, or any short word on "m" ("Hey man", "Hey mate", "Hey Mink": all
 *    heard for "Hey Meg" over road noise). A cut-off word said just before may come first; it goes too.
 * 2. The two run together as one ("Handmaid, volume 12", "Payback, volume 12"): when the sentence is no command and becomes one
 *    without its first word, that word was the phrase.
 */
object WakeTrim {
    fun strip(text: String): String {
        val words = RX_WORD.findAll(text).take(LOOK_IN).toList()
        val spelled = words.map { HinglishScript.toLatin(it.value).lowercase() }          // "हे मेग" and "Hey मेघ" too
        val at = (0 until words.size - 1).firstOrNull { i -> isWake(spelled[i], spelled[i + 1]) }
        if (at != null) return after(text, words[at + 1])
        if (words.size < 2) return text
        val rest = after(text, words[0])
        return if (!isCommand(text) && isCommand(rest)) rest else text
    }

    private fun isCommand(text: String) = LocalGrammar.parse(HinglishScript.forMeg(text)) != null

    /**
     * Whether what was heard after a wake shows that she was called: it begins with the phrase, however it was written, or is a command.
     * Neither: the wake was a mistake, somebody is talking to somebody else, and no more of it is to be sent.
     */
    fun wasCalled(text: String): Boolean = strip(text) != text || namesHer(text) || isCommand(text)

    /** A phrase that is a name alone ("Meg, next song"). */
    private fun namesHer(text: String) = RX_WORD.findAll(text).take(2).any { w ->
        HinglishScript.toLatin(w.value).lowercase().let { said -> WakePhrase.ALL.any { it.alone && said in it.looseNames } }
    }

    private fun after(text: String, word: MatchResult) = text.substring(word.range.last + 1).trimStart { !it.isLetterOrDigit() }

    private fun isWake(greeting: String, name: String) =
        WakePhrase.ALL.any { greeting in it.looseGreetings && name in it.looseNames } || (greeting in HEYS && RX_SHORT_M.matches(name))

    private const val LOOK_IN = 4
    private val HEYS = setOf("hey", "hay", "hi")
    private val RX_SHORT_M = Regex("m[a-z]{2,4}")
    private val RX_WORD = Regex("[\\p{L}\\p{M}\\p{N}]+")
}
