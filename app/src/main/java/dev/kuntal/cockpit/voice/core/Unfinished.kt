package dev.kuntal.cockpit.voice.core

/**
 * Whether the driver stopped in the middle of a sentence: a pause to think of a place or a name ("set the destination to … Indiranagar",
 * "call … Rahul", "play some … Arijit"). The recogniser ends an utterance at the first pause of a second or so, whatever its settings
 * say on some phones, and Meg then acted on half a sentence: she said "Where to?" or answered the half. When this says unfinished,
 * the microphone stays open for the rest and the two parts are read as one.
 *
 * Unfinished: the last word leaves the sentence hanging ("to", "and", "the", "ko", "aur"), or the whole is a command still missing
 * what it acts on ("set the destination", "call", "play some", "remind me"). A complete command ("volume up", "navigate to
 * Indiranagar", "play" to resume, "forget that") or a question is finished: it must not wait.
 */
object Unfinished {
    fun isUnfinished(text: String): Boolean {
        val s = LocalGrammar.normalize(text)
        if (s.isEmpty()) return false
        val last = s.substringAfterLast(' ')
        val parsed = LocalGrammar.parse(text)?.command
        // "30 litre petrol dalwaya 3200 ka": with the price said, the "ka" ends the sentence
        if (last in OF && (parsed as? MegCommand.LogFuel)?.rupees != null) return false
        if (last in ENDS_TOO && whole(parsed, last)) return false
        return last in HANGING || s in OPENINGS || parsed == MegCommand.AskDestination || (parsed == null && namesOnly(s))
    }

    /**
     * "Tell Mom", "message Rahul Sharma": who, and nothing yet of what to say. The grammar takes no message without its words, so
     * this half went to the chat model as it was.
     */
    private fun namesOnly(s: String): Boolean {
        val w = s.split(' ')
        return w.first() in MESSAGE_VERBS && w.size in 2..MAX_NAME_WORDS + 1
    }

    /** "Turn bluetooth on", "kitna time aur": all of it is said. Not a song, a place or a name, which may hold the "on" ("play music on ..."). */
    private fun whole(c: MegCommand?, last: String): Boolean = when (c) {
        is MegCommand.Cockpit, is MegCommand.Mute, is MegCommand.Control, is MegCommand.ScreenSwitch, is MegCommand.SetPref,
        is MegCommand.TripAsk -> true
        is MegCommand.Media -> last == "on"
        else -> false
    }

    private val ENDS_TOO = setOf("on", "aur")
    private const val MAX_NAME_WORDS = 2
    private val MESSAGE_VERBS = setOf("tell", "message", "text", "msg", "sms", "whatsapp")

    private val OF = setOf("ka", "ki", "ke")

    /** Words a sentence does not end on. */
    private val HANGING = setOf(
        "to", "and", "the", "a", "an", "for", "of", "at", "with", "then", "or", "from", "near", "on", "in", "into", "my", "our",
        "towards", "via", "is", "are", "about", "set", "called", "named",
        "ko", "ki", "ka", "ke", "se", "mein", "aur", "phir", "tak", "par", "wala", "wali", "liye",
    )

    /** Commands said up to the thing they need, and no further. */
    private val OPENINGS = setOf(
        "call", "phone", "dial", "ring", "message", "text", "send a message", "tell", "play some", "play the song", "put on",
        "navigate", "take me", "go", "remind me", "remind me to", "remember", "remember that", "find", "search", "search for", "look for",
        "open", "show me", "mujhe", "gaana bajao", "call karo", "phone karo",
        // a fill-up said up to the fuel word: "filled ... forty litres" was answered by the chat on "filled" alone
        "filled", "fill", "filled up", "i filled", "log fuel", "refuelled", "refueled", "petrol bharwaya", "petrol dalwaya", "petrol dala",
        // "volume … 12": the level comes after the pause ("volume" alone is no command at all).
        "volume", "set volume", "set the volume", "turn the volume", "awaaz",
    )
}
