package dev.kuntal.cockpit.voice.core

/*
 * "Tell Mom we'll be late", "message Rahul I'm on my way", "mom ko bolo ki hum late honge". Meg writes the text message and opens
 * it ready to send: sending it is one tap by the driver (sending by itself needs a permission Play Protect blocks on a sideloaded app).
 */

/** "That is fine", "that works": the message's own first word, not the "that" between a name and the text. */
private const val NOT_THAT_IS = "(?! (?:is|s|was|will|would|sounds|works|one) )"

/** The phrases. Input is already normalised. */
object MessagePhrases {
    /** WhatsApp first, when the driver named it: otherwise the text messages. */
    fun any(s: String): MegCommand? = WhatsAppPhrases.parse(s) ?: parse(s)

    fun parse(s: String): MegCommand.Message? {
        RX_EN.matchEntire(s)?.let { m -> return english(m.groupValues[2], texting = m.groupValues[1] != "tell") }
        val hi = RX_HI.matchEntire(s) ?: RX_HI_MSG.matchEntire(s) ?: return null
        val body = hi.groupValues[2].trim().takeIf { it.isNotEmpty() } ?: return null
        return MegCommand.Message(body, name = hi.groupValues[1].trim())
    }

    /**
     * "Rahul saying I'm on my way", "my wife that I'm stuck": the name ends at the joiner, when what comes before it can be a name.
     * Without one ("Rahul I'll be late") the words stay together and the phone book finds where the name ends when it is planned.
     * "My" goes: "my wife" is saved as "Wife", and "my" alone was taken as a contact called "My".
     */
    internal fun english(rest: String, texting: Boolean): MegCommand.Message? {
        val r = rest.removePrefix("my ")
        RX_JOINER.find(r)?.let { j ->
            val name = r.substring(0, j.range.first).trim()
            val body = r.substring(j.range.last + 1).trim()
            val words = name.split(' ')
            // "tell Mom I said that it's fine": "mom i said" is not a name, so the "that" belongs to the message.
            if (words.size <= MessageText.MAX_NAME_WORDS && words.none { it in NOT_A_NAME } && body.isNotEmpty()) {
                return MegCommand.Message(body, name = name)
            }
        }
        // "text mom": only a name, so she asks what to write. ("tell Rahul" alone stays out: it is as often the start of chat.)
        if (texting && onlyAName(r.removePrefix("the "))) return MegCommand.Message("", name = r)
        // "tell the doctor" is only a name too: "the" is no word of it
        return r.takeIf { it.removePrefix("the ").split(' ').size >= 2 }?.let { MegCommand.Message(it) }
    }

    /** One word that could be a contact ("mom"), not an app being opened ("kholo"). */
    private fun onlyAName(r: String): Boolean = r.isNotEmpty() && ' ' !in r && r !in OPEN_WORDS

    /** "Tell me a joke", "tell us a story", "tell a joke": talk for Meg, nobody to message. */
    private val RX_EN = Regex(
        "^(tell|message|text|msg|sms|send a message to|send a text to|send a text message to) (?!me |us |a |an |something |anything )(.+)$",
    )
    private val RX_JOINER = Regex(" (?:saying|that$NOT_THAT_IS|to say|and say|ki|ke) ")
    /** "WhatsApp kholo", "WhatsApp open karo": the app opened, not a message to someone called "kholo". */
    private val OPEN_WORDS = setOf("kholo", "khol", "open", "dikhao", "chalao", "launch", "start", "karo", "kholiye", "खोलो")
    /** Words of a sentence, never of a contact's name. */
    private val NOT_A_NAME = setOf(
        "i", "we", "you", "he", "she", "they", "it", "m", "s", "ll", "re", "ve", "d", "t", "am", "is", "are", "was", "were", "will",
        "said", "say", "not", "be", "have", "has", "can", "just", "also", "main", "hum",
    )
    private val RX_HI = Regex("^(.+?) ko (?:bolo|bol do|batao|bata do|message karo|msg karo|message bhejo|text karo|sms karo)(?: ki| ke)? (.+)$")
    private val RX_HI_MSG = Regex("^(.+?) ko (?:message|msg|text|sms) (?:karo|bhejo|kar do|bhej do) (?:ki |ke )?(.+)$")
}

/** A message whose person is settled ("which Rahul?" was answered for the call before it): [body] as it is sent. */
data class MessageTo(val contact: Contact, val body: String, val whatsApp: Boolean) : MegCommand

/** Splitting "mom we ll be late" into the contact and the words, against the phone book. */
object MessageText {
    /** At most this many words of a name: "Rahul Kumar Sharma". */
    const val MAX_NAME_WORDS = 3

    /** "saying", "that", "ki": the word between a name and the text, never part of the text. */
    private val RX_LEAD_JOINER = Regex("^(?:saying|that$NOT_THAT_IS|to say|ki|ke)(?: |$)")

    /** Who [m] may be for and its words: nobody when no contact is named in it. */
    fun of(m: MegCommand.Message, contacts: List<Contact>): Pair<List<Contact>, String> =
        if (m.name != null) CallPlan.lookUp(m.name, contacts).second to body(m.text)
        // "the doctor I'm late": Doctor, unless "The Doctor" is saved so
        else split(m.text, contacts) ?: split(m.text.removePrefix("the "), contacts) ?: (emptyList<Contact>() to "")

    /**
     * The contact a message is for and its text: the longest start of [words] that names a contact. Null when no start names one
     * (then the first word is taken as the name Meg could not find).
     */
    fun split(words: String, contacts: List<Contact>): Pair<List<Contact>, String>? {
        val w = words.split(' ').filter { it.isNotEmpty() }
        val least = if (w.firstOrNull() == "the") 2 else 1            // "the" alone names nobody, though "The Dentist" starts with it
        for (k in minOf(MAX_NAME_WORDS, w.size - 1) downTo least) {
            val found = ContactMatch.match(w.take(k).joinToString(" "), contacts)
            if (found.isNotEmpty()) return found to body(w.drop(k).joinToString(" "))
        }
        return null
    }

    /**
     * The message as it is sent: without a leading joiner ("saying", "that", "ki"), contractions put back, a capital letter, and
     * a full stop. The chat model writes "message Mom saying I'm on my way", and the body was "Saying I'm on my way."
     */
    fun body(text: String): String {
        val t = Memory.tidy(text.trim().replaceFirst(RX_LEAD_JOINER, "").trim())
        if (t.isEmpty()) return t
        val cap = t.replaceFirstChar { it.uppercase() }
        return if (cap.last() in ".!?") cap else "$cap."
    }
}
