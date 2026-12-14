package dev.kuntal.cockpit.voice.core

/*
 * "Tell Mom we'll be late", "message Rahul I'm on my way", "mom ko bolo ki hum late honge". Meg writes the text message and opens
 * it ready to send: sending it is one tap by the driver (sending by itself needs a permission Play Protect blocks on a sideloaded app).
 */

/** The phrases. Input is already normalised. */
object MessagePhrases {
    fun parse(s: String): MegCommand.Message? {
        RX_EN.matchEntire(s)?.let { m -> return m.groupValues[1].takeIf { it.split(' ').size >= 2 }?.let { MegCommand.Message(it) } }
        val hi = RX_HI.matchEntire(s) ?: RX_HI_MSG.matchEntire(s) ?: return null
        val body = hi.groupValues[2].trim().takeIf { it.isNotEmpty() } ?: return null
        return MegCommand.Message(body, name = hi.groupValues[1].trim())
    }

    private val RX_EN = Regex("^(?:tell|message|text|msg|sms|whatsapp|send a message to|send a text to|send a text message to) (?!me |us )(.+)$")
    private val RX_HI = Regex("^(.+?) ko (?:bolo|bol do|batao|bata do|message karo|msg karo|message bhejo|text karo|sms karo)(?: ki)? (.+)$")
    private val RX_HI_MSG = Regex("^(.+?) ko (?:message|msg|text|sms) (?:karo|bhejo|kar do|bhej do) (?:ki )?(.+)$")
}

/** Splitting "mom we ll be late" into the contact and the words, against the phone book. */
object MessageText {
    /** At most this many words of a name: "Rahul Kumar Sharma". */
    private const val MAX_NAME_WORDS = 3

    /**
     * The contact a message is for and its text: the longest start of [words] that names a contact. Null when no start names one
     * (then the first word is taken as the name Meg could not find).
     */
    fun split(words: String, contacts: List<Contact>): Pair<List<Contact>, String>? {
        val w = words.split(' ').filter { it.isNotEmpty() }
        for (k in minOf(MAX_NAME_WORDS, w.size - 1) downTo 1) {
            val found = ContactMatch.match(w.take(k).joinToString(" "), contacts)
            if (found.isNotEmpty()) return found to body(w.drop(k).joinToString(" "))
        }
        return null
    }

    /** The message as it is sent: without a leading "that", contractions put back, a capital letter, and a full stop. */
    fun body(text: String): String {
        val t = Memory.tidy(text.trim().removePrefix("that ").removePrefix("ki ").trim())
        if (t.isEmpty()) return t
        val cap = t.replaceFirstChar { it.uppercase() }
        return if (cap.last() in ".!?") cap else "$cap."
    }
}
