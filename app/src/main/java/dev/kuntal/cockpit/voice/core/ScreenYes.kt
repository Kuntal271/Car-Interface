package dev.kuntal.cockpit.voice.core

/**
 * An answer that starts like a yes and puts it off (guard G-04): "okay wait", "send it later", "haan ruko", "haan baad mein",
 * "ok leave it", "yes stop", "sure but change it", "go back". Any of these words anywhere in the answer, and it is not a yes: she
 * does nothing, and the driver can ask again when ready.
 */
object ScreenYes {
    private val PUT_OFF = setOf(
        "wait", "later", "hold", "hang", "moment", "minute", "min", "second", "sec", "seconds", "think", "leave", "forget", "back",
        "stop", "change", "but", "instead", "skip", "never", "tomorrow",
        "ruko", "ruk", "ruka", "rukiye", "baad", "rehne", "chhodo", "chodo", "chhod", "jaane", "pehle", "thoda",
        "kal", "badlo", "रुको", "बाद", "रहने", "छोड़ो", "पहले",
    )

    /** A question back, in any words around it ("ok how much is it", "haan kitna hai"): never a yes, even when her own question had the word. */
    private val ASKS = setOf(
        "what", "how", "which", "who", "whom", "when", "why", "where", "whose", "kya", "kitna", "kitne", "kitni", "kaun", "kaunsa", "kab",
        "kahan", "kyun", "kyon", "kaise", "kisko", "kise", "क्या", "कितना", "कितने", "कौन", "कब", "कहाँ", "कहां", "क्यों", "किसको", "कैसे",
    )

    /** Small words around a yes that add nothing to it. */
    private val FILLER = setOf(
        "it", "that", "this", "de", "do", "dijiye", "dena", "meg", "now", "please", "bhej", "bhejo", "bhejdo", "karo", "kar", "send",
        "ahead", "abhi", "hai", "ye", "yeh", "woh", "ise", "isko", "usko", "the", "just", "then", "bilkul", "jaldi", "of", "course",
        "thanks", "thank", "you", "one", "first", "अभी", "दो", "है",
    )

    /** The driver asked something back. */
    fun asks(words: List<String>): Boolean = words.any { it in ASKS }

    /** Nothing but a yes: every word is a yes word, a [FILLER], or one of her own [question]'s; "send it to Priya" is not, when she said Rahul. */
    fun onlyYes(words: List<String>, yes: Set<String>, question: String): Boolean {
        val hers = split(question).toSet()
        return !asks(words) && words.all { it in yes || it in FILLER || it in hers }
    }

    fun split(s: String): List<String> = s.lowercase().split(WORD_ENDS).map { it.trim('\'') }.filter { it.isNotEmpty() }
    private val WORD_ENDS = Regex("[^\\p{L}\\p{M}\\p{N}']+")

    /** [words]: the answer's words, lowercased. Nothing said, any no word, or any word that puts it off. */
    fun notYes(words: List<String>, no: Set<String>): Boolean = words.isEmpty() || words.any { it in no || it in PUT_OFF }
}
