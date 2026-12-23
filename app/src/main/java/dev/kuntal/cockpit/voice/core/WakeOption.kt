package dev.kuntal.cockpit.voice.core

/**
 * One way to wake Meg: a greeting and a name ("hey meg"), or a name said on its own ("meg"). [WakePhrase.ALL] lists them; the
 * grammar the quick recogniser decodes and both matchers are built from these fields, so adding a phrase is one entry there.
 *
 * - [greetings] are said before the name; empty means the name alone, which only counts at the start of what was said and when
 *   nothing or a command follows ("Meg, play music"), because a bare name turns up in ordinary talk all the time ("I told Meg").
 * - [names] are the spellings the recognisers write for the name; the strict match and the grammar use them (the grammar skips
 *   words the small model lacks, [WakeWords.NOT_IN_VOCAB]).
 * - [looseGreetings] and [looseNames] are the extra sound-alikes the confirming pass forgives; [oneWordBetween] lets one stray word
 *   sit between greeting and name ("hey there make").
 * - [contested]: when the confirming pass did not write the phrase out, a contest against common words decides ([WakeContest]). Only
 *   for a phrase measured that way on recorded speech.
 * - [note] is the one short line Settings > Meg > Wake phrases shows under the phrase; [falseWakes] is the measured detail behind it
 *   (docs/VOICE.md 3.2), how often ordinary talk wakes her with this phrase.
 */
data class WakeOption(
    val id: String,
    val label: String,
    val greetings: List<String>,
    val names: List<String>,
    val looseGreetings: List<String> = greetings,
    val looseNames: List<String> = names,
    val oneWordBetween: Boolean = false,
    val contested: Boolean = false,
    val onByDefault: Boolean = false,
    val note: String,
    val falseWakes: String,
) {
    val alone: Boolean get() = greetings.isEmpty()

    /** The phrases this option puts into the Vosk grammar, greeting by greeting, in table order. */
    val grammar: List<String> = names.filter { n -> n.split(" ").none { it in WakeWords.NOT_IN_VOCAB } }
        .let { vocab -> if (alone) vocab else greetings.filter { it !in WakeWords.NOT_IN_VOCAB }.flatMap { g -> vocab.map { "$g $it" } } }

    private val strict = if (alone) Regex("^(?:${alt(names)})\\b") else Regex("\\b(?:${alt(greetings)})\\s+(?:${alt(names)})\\b")
    private val loose = when {
        // A hesitation first ("um meg ...") and the name said twice ("meg meg, play music": she did not answer the first) are still
        // the name said first; anything else before it is talk about someone.
        alone -> Regex(
            "^(?:(?:${alt(WakeWords.FILLERS)})\\s+)*(?:${alt(looseNames)})(?:\\s+(?:${alt(looseNames)}))*" +
                "(?:\\s*$|\\s+(?:${alt(WakeWords.COMMAND_OPENERS)})\\b)",
        )
        oneWordBetween -> Regex("\\b(?:${alt(looseGreetings)})\\s+(?:\\w+\\s+)?(?:${alt(looseNames)})\\b")
        else -> Regex("\\b(?:${alt(looseGreetings)})\\s+(?:${alt(looseNames)})\\b")
    }
    /** A cheap test before any regex: every spelling of the name holds one of these (the mic loop checks 5 results a second). */
    private val stems = (names + looseNames).map { it.take(STEM) }.distinct()

    /**
     * The strict match, which is also the grammar pass's proposal. [text] is lower case; for a lone name it must be only the words,
     * as the name has to come first ("[unk] meg" was other speech, then the name).
     */
    fun heard(text: String): Boolean = stems.any { text.contains(it) } && strict.containsMatchIn(text)

    /** The confirming pass on the free-form transcript (lower case, trimmed): the strict match, or a forgiven sound-alike. */
    fun heardLoosely(text: String): Boolean =
        stems.any { text.contains(it) } && if (alone) loose.containsMatchIn(text) else strict.containsMatchIn(text) || loose.containsMatchIn(text)

    private companion object {
        const val STEM = 3
        /** Words as regex alternatives; a spelling of two words ("a i") matches any spacing between them. */
        fun alt(words: List<String>) = words.joinToString("|") { w -> w.split(" ").joinToString("\\s+") { Regex.escape(it) } }
    }
}

/** Word lists the wake phrases share. */
object WakeWords {
    /**
     * Words vosk-model-small-en-in-0.4 does not know, checked by building a grammar of each candidate word with the real model
     * (Vosk logs "Ignoring word missing in vocabulary" and drops it). Everything else in [WakePhrase.ALL]'s grammars was accepted,
     * "ai", "a", "i", "aye" and "girl" included.
     */
    val NOT_IN_VOCAB = setOf("meggie", "meggy", "gurl", "meck", "hai", "emm")

    /**
     * The words a command to Meg starts with, English and Hinglish. A lone name wakes her only when one of these (or nothing) comes
     * right after it: "Meg, play music" does, "Meg is coming tomorrow" and "girl, you won't believe it" do not. Words that also start
     * ordinary remarks ("is", "can", "kya") are left out on purpose.
     */
    val COMMAND_OPENERS = listOf(
        "play", "pause", "stop", "resume", "next", "skip", "previous", "call", "dial", "message", "text", "send", "open", "close",
        "navigate", "take", "go", "find", "show", "start", "turn", "switch", "set", "increase", "decrease", "raise", "lower", "mute",
        "unmute", "volume", "what's", "what", "where", "tell", "read", "remind", "split", "music", "gaana", "song", "maps", "ac",
        "kitna", "kitni", "chalo", "please",
        // Hinglish commands often lead with the thing or the verb: "Meg, awaaz kam karo", "Meg, gaana bajao", "Meg, AC chalao".
        "awaaz", "bajao", "lagao", "chalao",
    )

    /** Hesitations a recogniser writes before the name ("um meg play music"); never words of their own. */
    val FILLERS = listOf("um", "umm", "uh", "uhh", "uhm", "hmm", "er", "erm")
}
