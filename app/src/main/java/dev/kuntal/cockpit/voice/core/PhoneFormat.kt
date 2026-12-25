package dev.kuntal.cockpit.voice.core

/** Numbers as the Phone screen writes them ("+91 98765 43210"), so a spoken choice card matches what the driver sees elsewhere. */
object PhoneFormat {
    private const val NATIONAL_LEN = 10
    private val CITY2 = setOf("11", "20", "22", "33", "40", "44")   // two-digit STD codes that cannot be mistaken for a mobile (6-9)
    private const val MOBILE = "##### #####"
    private const val METRO = "## #### ####"
    private const val OTHER = "### ### ####"

    fun pretty(raw: String): String {
        val d = raw.filter { it.isDigit() }
        val national = when {
            raw.trim().startsWith("+91") && d.length == NATIONAL_LEN + 2 -> d.drop(2)
            d.length == NATIONAL_LEN + 1 && d.startsWith("0") -> d.drop(1)
            // "+65 9123 4567" has ten digits too, and is no Indian number
            d.length == NATIONAL_LEN && !raw.trim().startsWith("+") -> d
            else -> return raw.trim()
        }
        val pattern = when {
            national[0] in '6'..'9' -> MOBILE
            national.take(2) in CITY2 -> METRO
            else -> OTHER
        }
        return "+91 " + fill(pattern, national)
    }

    private fun fill(pattern: String, digits: String): String {
        val it = digits.iterator()
        return pattern.map { c -> if (c == '#') it.next() else c }.joinToString("")
    }
}
