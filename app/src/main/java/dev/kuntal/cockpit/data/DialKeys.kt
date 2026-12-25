package dev.kuntal.cockpit.data

/** The keypad on the Phone screen. */
object DialKeys {
    private const val MOST_DIGITS = 15          // the longest number there is, country code included

    /** [dialed] with [k] added (at most [MOST_DIGITS]), or for '<' without its last key. */
    fun key(dialed: String, k: Char): String = when {
        k == '<' -> dialed.dropLast(1).trimEnd()
        dialed.count { it.isDigit() || it == '+' } >= MOST_DIGITS -> dialed
        else -> dialed + k
    }
}
