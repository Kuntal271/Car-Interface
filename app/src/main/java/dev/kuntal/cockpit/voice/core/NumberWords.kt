package dev.kuntal.cockpit.voice.core

/**
 * Numbers spoken as words, turned into digits for the fill-up phrase: "forty" -> 40, "four thousand" -> 4000, "thirty two point five"
 * -> 32.5, "a thousand" -> 1000, "two thousand five hundred" -> 2500, "4 thousand" -> 4000. Every other word is kept as it was.
 * "Filled thirty two point five litres" was logged as 5 litres: only the "five" before "litres" was read as a number.
 */
object NumberWords {
    private val UNITS = listOf("zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven", "twelve",
        "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen")
    private val TENS = mapOf("twenty" to 20, "thirty" to 30, "forty" to 40, "fourty" to 40, "fifty" to 50, "sixty" to 60, "seventy" to 70,
        "eighty" to 80, "ninety" to 90)
    private val SCALES = mapOf("hundred" to 100L, "thousand" to 1_000L, "lakh" to 100_000L, "lac" to 100_000L)
    private const val DIGIT_MAX = 9L

    private fun small(w: String): Long? = UNITS.indexOf(w).takeIf { it >= 0 }?.toLong() ?: TENS[w]?.toLong()
    private fun digit(w: String?) = w?.let(::small)?.takeIf { it <= DIGIT_MAX }
    private fun numeral(w: String) = w.isNotEmpty() && w.length < MAX_DIGITS && w.all(Char::isDigit)
    private fun wordy(w: String?) = w != null && (small(w) != null || w in SCALES)

    fun collapse(words: List<String>): List<String> {
        val out = ArrayList<String>(words.size)
        var i = 0
        while (i < words.size) {
            val end = runEnd(words, i)
            if (end == i) out += words[i++] else { out += value(words.subList(i, end)); i = end }
        }
        return out
    }

    /** A run starts with a number word, or "a" / a numeral right before a scale ("a thousand", "4 thousand"). */
    private fun starts(w: List<String>, i: Int) =
        wordy(w[i]) && w[i] in SCALES == false || (w[i] == "a" || numeral(w[i])) && w.getOrNull(i + 1) in SCALES

    /** Where the run of number words from [from] ends; [from] itself when none starts there. */
    private fun runEnd(w: List<String>, from: Int): Int {
        if (!starts(w, from)) return from
        var i = from + 1
        while (i < w.size) {
            i = when {
                wordy(w[i]) -> i + 1
                w[i] == "and" && wordy(w.getOrNull(i + 1)) -> i + 1
                w[i] == "point" && digit(w.getOrNull(i + 1)) != null -> return decimals(w, i + 1)
                else -> return i
            }
        }
        return i
    }

    private fun decimals(w: List<String>, from: Int): Int { var i = from; while (digit(w.getOrNull(i)) != null) i++; return i }

    private fun value(w: List<String>): String {
        var total = 0L
        var cur = 0L
        for ((k, x) in w.withIndex()) {
            when {
                x == "point" -> return "${total + cur}." + w.drop(k + 1).joinToString("") { small(it).toString() }
                x == "a" || x == "and" -> Unit
                x == "hundred" -> cur = (if (cur == 0L) 1 else cur) * SCALES.getValue(x)
                x in SCALES -> { total += (if (cur == 0L) 1 else cur) * SCALES.getValue(x); cur = 0 }
                else -> cur += small(x) ?: x.toLong()
            }
        }
        return (total + cur).toString()
    }

    private const val MAX_DIGITS = 10
}
