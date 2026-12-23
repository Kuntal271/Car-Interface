package dev.kuntal.cockpit.voice.core

/**
 * Commands understood by what their words mean, not by whole sentences: a rule names the groups of words it needs one of each from
 * ("screen" and "off"), and what else may stand beside them. Every word of the sentence must be accounted for: one it does not know
 * ("play dark mode playlist", "navigate to panel board market") makes it some other sentence. So a new way of putting words together
 * is understood without being written down, in either word order (English puts the verb first, Hinglish last).
 */
internal class WordRule<T>(val means: T, vararg needs: String, also: String = "") {
    private val groups = needs.map(::words)
    private val known = groups.flatten().toSet() + words(also) + SMALL

    fun matches(said: List<String>): Boolean = said.all { it in known } && groups.all { g -> said.any { it in g } }

    companion object {
        fun words(s: String): Set<String> = s.split(' ').filter { it.isNotEmpty() }.toSet()

        /** Words that say how something is asked, not what. */
        private val SMALL = words(
            "the a an my our this please ko ka ki ke se pe par mein to of for me us it now abhi just thoda thodi zara little bit slightly some more " +
                "na yaar karo kar kardo do de dena dijiye kijiye karna wala wali wale jao turn switch set put make go get change want i chahiye dikha",
        )

        /** "wifi band mat karo", "don't go back": the opposite of a command. */
        private val NOT = words("mat nahi nahin don dont never not without नहीं मत")
        /** "is bluetooth on", "how do I", "did you": a question about it. ("is app ko" is Hindi: this app.) */
        private val ASKS = words("is are was were does did how why what when where which who kya kyun kaise kab")

        /** The words of a control as the rules know them, or null when it is no request: a negation, a question, or a whole story. */
        fun of(s: String): List<String>? = if (s.length > LONGEST) null else last.takeIf { it.said == s }?.words ?: read(s).also { last = Read(s, it) }

        /** The sentence read last: every phrase book asks about the same one, one after the other. */
        private class Read(val said: String, val words: List<String>?)
        @Volatile private var last = Read("", null)
        private const val LONGEST = 120

        private fun read(s: String): List<String>? {
            val glued = GLUE.fold(HindiWords.latin(s)) { t, (rx, to) -> t.replace(rx, to) }
            val w = glued.split(' ').filter { it.isNotEmpty() }
            return w.takeUnless { it.isEmpty() || it.any { x -> x in NOT } || (it.first() in ASKS && it.getOrNull(1) !in HINDI_THIS) || it.last() == "kya" }
        }

        private val HINDI_THIS = words("app ko video screen page window area map")

        /** What is one thing in several words, and one word in several spellings. */
        private val GLUE = listOf(
            "\\b(?:can|could) ?(?:t|not) see\\b|\\bdikh nahi\\b|\\bnahi dikh\\b" to "cantsee",
            "\\ba{1,2}nkhon mein (?:lag|chubh)\\b" to "glare",
            "^i am done with\\b" to "close",
            "^i (?:don|do) ?(?:t|not) want (.+) anymore\\b" to "close $1",
            "\\bcolou?rs?\\b" to "colour",
            "\\bwi fi\\b" to "wifi", "\\bblue tooth\\b" to "bluetooth", "\\bhot spot\\b|\\b(?:mobile|personal) hotspot\\b" to "hotspot",
            "\\bdash ?cam(?:era)?\\b|\\bdashboard camera\\b" to "dashcam",
            "\\b(?:quick|control|shortcuts?) (?:settings|panel|controls?|cent(?:re|er))\\b" to "panel",
            "\\bre cent(?:re|er)\\b|\\brecenter\\b" to "recentre", "\\bcenter\\b" to "centre",
            "\\bpop ups?\\b" to "popup", "\\ball the way\\b" to "fully", "\\bfill ups?\\b|\\bfillup\\b" to "fillup",
            "\\bpen drive\\b" to "pendrive",
        ).map { (rx, to) -> Regex(rx) to to }
    }
}

/** The first rule that fits. Null when none does. */
internal fun <T> List<WordRule<T>>.first(said: List<String>): T? = firstOrNull { it.matches(said) }?.means
