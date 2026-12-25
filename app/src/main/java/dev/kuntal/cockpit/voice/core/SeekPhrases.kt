package dev.kuntal.cockpit.voice.core

/** How far to seek: "forward 30 seconds", "das second peeche", "rewind", and "skip 30" with no word for the unit. */
internal object SeekPhrases {
    /** Seconds to seek: "forward 30 seconds", "go back 10 seconds", "30 second aage", "rewind"; null when it is not a seek. */
    fun seconds(s: String): Int? {
        val fwd = RX_SEEK_FWD.matchEntire(s) ?: RX_SEEK_FWD_AFTER.matchEntire(s) ?: RX_SEEK_SKIP.matchEntire(s)
        val back = RX_SEEK_BACK.matchEntire(s) ?: RX_SEEK_BACK_AFTER.matchEntire(s)
        val m = fwd ?: back
        val n = m?.let { LocalGrammar.number(it.groupValues[1]) ?: TENS[it.groupValues[1]] }
        // At most an hour, and not zero: "forward 40000000 minutes" overflowed Int into a seek backwards.
        val sec = n?.takeIf { it in 1..MAX_SEEK_SEC }?.let { if (m.groupValues[2].startsWith("min")) it * SECONDS_PER_MINUTE else it }
            ?.takeIf { it <= MAX_SEEK_SEC }
        return when {
            s in SEEK_BACK -> -SEEK_DEFAULT_BACK
            s in SEEK_AHEAD -> SEEK_DEFAULT_AHEAD
            sec == null -> bare(s)
            fwd != null -> sec
            else -> -sec
        }
    }

    /** "Skip 30", "back 15". */
    private fun bare(s: String): Int? {
        val m = RX_SEEK_BARE.matchEntire(s) ?: return null
        val sec = (LocalGrammar.number(m.groupValues[2]) ?: TENS[m.groupValues[2]])?.takeIf { it in BARE_SECONDS } ?: return null
        return if (m.groupValues[1] == "back") -sec else sec
    }

    private val SEEK_BACK = setOf("rewind", "rewind a bit", "go back a bit", "thoda peeche", "thoda peeche karo")
    private val SEEK_AHEAD = setOf("fast forward", "skip ahead", "forward a bit", "thoda aage", "thoda aage karo")
    private const val SEEK_DEFAULT_BACK = 10
    private const val SEEK_DEFAULT_AHEAD = 30
    private const val SECONDS_PER_MINUTE = 60
    private const val MAX_SEEK_SEC = 3_600
    /** "Skip 30", with no word for the unit: seconds, and only as many as people skip by. */
    private val BARE_SECONDS = 5..300
    private val TENS = mapOf("thirty" to 30, "forty" to 40, "fifty" to 50, "sixty" to 60)
    private const val SEEK_AMOUNT = "(\\w+|twenty \\w+|thirty|forty|fifty|sixty) (seconds|second|secs|sec|minutes|minute|mins|min)"
    private val RX_SEEK_FWD = Regex("^(?:skip |go |jump |fast )?(?:forward|ahead|aage)(?: by)? $SEEK_AMOUNT$")
    private val RX_SEEK_FWD_AFTER = Regex("^$SEEK_AMOUNT (?:forward|ahead|aage)(?: karo| kar do| jao)?$")
    // "skip 30 seconds", the everyday way to say it: it went to the chat model, which could answer without seeking
    private val RX_SEEK_SKIP = Regex("^skip(?: by)? $SEEK_AMOUNT$")
    private val RX_SEEK_BACK = Regex("^(?:go |jump |skip )?(?:back|backward|backwards|rewind|peeche|piche)(?: by)? $SEEK_AMOUNT$")
    private val RX_SEEK_BARE = Regex("^(?:go )?(skip|forward|back)(?: by)? (\\w+)$")
    private val RX_SEEK_BACK_AFTER = Regex("^$SEEK_AMOUNT (?:back|backward|backwards|peeche|piche)(?: karo| kar do| jao)?$")
}
