package dev.kuntal.cockpit.data

/**
 * The next turn as the split screen shows it, read from the notification Google Maps keeps up while it navigates (the arrow image
 * itself travels separately, as a bitmap). Google's wording changes between versions and languages, so nothing here depends on one
 * layout: [distance] is whichever line holds a distance ("250 m", "1.2 km", "0.3 mi"), [instruction] the line that says what to do,
 * [eta] the line with the arrival time or minutes left. Pure: the parsing is a JVM test.
 */
data class NavGuide(
    val instruction: String,
    val distance: String? = null,
    val eta: String? = null,
) {
    /**
     * The arrow the instruction's words describe, for when Maps' notification carries no arrow image of its own; null when the words
     * name no direction (then no arrow at all is better than a wrong one).
     */
    val turn: Turn? get() = TURNS.firstOrNull { (words, _) -> words.containsMatchIn(instruction) }?.second

    /** "12 min" out of "12 min · 4.5 km · 21:41 ETA", for the trip bar's big number; the rest is [etaRest]. */
    val etaLead: String? get() = eta?.split(" · ")?.firstOrNull()?.takeIf { it.isNotBlank() }
    val etaRest: String? get() = eta?.split(" · ")?.drop(1)?.joinToString(" · ")?.takeIf { it.isNotBlank() }

    /** The time still to drive as Maps wrote it ("12 min", "1 hr 5 min", "12 मिनट"); null when the notification does not say. */
    val timeLeft: String? get() = etaParts().firstNotNullOfOrNull { part ->
        val found = (HOURS.findAll(part) + MINUTES.findAll(part)).toList()
        if (found.isEmpty() || CLOCK.containsMatchIn(part)) null
        else part.substring(found.minOf { it.range.first }, found.maxOf { it.range.last } + 1).trim()
    }

    /** [timeLeft] in whole minutes, for working out the arrival when Maps gives no clock time. */
    val minutesLeft: Int? get() = timeLeft?.let { t ->
        val h = HOURS.find(t)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        val m = MINUTES.find(t)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        (h * MINUTES_PER_HOUR + m).takeIf { it > 0 }
    }

    /** The distance still to drive ("4.5 km"): the ETA line's distance, never the distance to the next turn. */
    val distanceLeft: String? get() = etaParts().firstNotNullOfOrNull { part -> DIST.find(part)?.value?.trim() }

    /** The arrival time as Maps wrote it ("9:41 PM", "21:41"), with am/pm in capitals. */
    val arrival: String? get() = etaParts().firstNotNullOfOrNull { CLOCK.find(it)?.value }
        ?.replace(Regex("""\s?([ap])\.?\s?m\.?$""", RegexOption.IGNORE_CASE)) { " " + it.groupValues[1].uppercase() + "M" }

    private fun etaParts(): List<String> = eta?.split(" · ").orEmpty()

    /** Maps is working out a new route ("Rerouting..."): there is no next turn yet. */
    val rerouting: Boolean get() = instruction.startsWith("Rerouting", ignoreCase = true)

    /** Maps' first post of a route ("Starting navigation…"), before it has a turn. */
    val starting: Boolean get() = instruction.startsWith("Starting navigation", ignoreCase = true)

    companion object {
        const val MAPS = "com.google.android.apps.maps"

        /**
         * From the notification's text fields (title, text, sub text, big text, in that order of trust). Null when none of them says
         * anything (Maps' "searching for GPS" or a blank notification).
         */
        fun from(title: String?, text: String?, sub: String?, big: String? = null): NavGuide? {
            val lines = listOfNotNull(title, text, big, sub).map { it.replace(SPACE, " ").trim() }.filter { it.isNotEmpty() }.distinct()
            if (lines.isEmpty()) return null
            // The ETA line is the sub text or one of the last lines: the turn ("Arrive at …", "H Block") comes first, never as the ETA.
            val eta = lines.asReversed().firstOrNull { ETA.containsMatchIn(it) && !isOnlyDistance(it) }
            val distLine = lines.firstOrNull { DIST.containsMatchIn(it) && it != eta }
            val distance = distLine?.let { DIST.find(it)?.value?.trim() }
            val rest = lines.filter { it != eta }
                .map { if (it == distLine) it.replaceFirst(DIST, "").trim(' ', '-', '·', ',', '.') else it }
                .filter { it.isNotEmpty() }
            // What to do is a line of words: in any script, one that does not start with a number (a distance or a time).
            val instruction = rest.firstOrNull { !LEADING_NUMBER.containsMatchIn(it) } ?: rest.firstOrNull() ?: distance ?: return null
            return NavGuide(instruction, distance, eta?.let { tidyEta(it) })
        }

        private fun isOnlyDistance(s: String) = DIST.matchEntire(s.trim()) != null

        /** "12 min · 4.5 km · 9:41 PM ETA" stays as it is, just with even separators. */
        private fun tidyEta(s: String) = s.replace(Regex("\\s*[·•|]\\s*"), " · ")

        private fun words(w: String) = Regex(w, RegexOption.IGNORE_CASE)

        /** Most specific first: "slight left" must not be read as "left". */
        private val TURNS = listOf(
            words("""\bu-?turn\b""") to Turn.UTurn,
            words("""roundabout|rotary""") to Turn.Roundabout,
            words("""\b(arrive|destination)\b""") to Turn.Arrive,
            words("""\bsharp left""") to Turn.SharpLeft,
            words("""\bsharp right""") to Turn.SharpRight,
            words("""\b(slight|keep|bear) left""") to Turn.SlightLeft,
            words("""\b(slight|keep|bear) right""") to Turn.SlightRight,
            words("""\bleft\b""") to Turn.Left,
            words("""\bright\b""") to Turn.Right,
            words("""\b(continue|straight|head)\b""") to Turn.Straight,
        )

        /** Maps writes "260\u00a0m" and "5:41\u202fpm": no-break and narrow spaces, which a plain \s does not match. */
        private val SPACE = Regex("[\\s\u00a0\u2007\u2009\u202f]+")
        /**
         * A distance: a number and a unit, Latin or Devanagari (Maps in Hindi writes मी / मीटर / किमी), not followed by more letters.
         * Feet before a road's word are its name, not a distance: "80 Ft Rd", "80 Ft Peripheral Road" (roads named by their width).
         */
        private val DIST = Regex(
            """(?<![\w.])\d+(?:[.,]\d+)?\s?(?:km|m|mi|ft(?!\s+(?:\p{L}+\s+)?(?:rd|road|ring|main|cross)\b)""" +
                """|yd|किमी|कि\.मी\.|मीटर|मी)(?![\p{L}\p{M}])""", RegexOption.IGNORE_CASE,
        )

        /** An ETA: a clock time, a number of minutes or hours, or the word ETA / arrival. A lone "H" (H Block) or "Arrive" is not one. */
        private val ETA = Regex("""\b(?:eta|arrival)\b|\d+\s?(?:min|mins|h|hr|hrs)\b|\d+\s?(?:मिनट|घंटे|घंटा)|\d{1,2}:\d{2}""", RegexOption.IGNORE_CASE)
        private val HOURS = Regex("""(\d+)\s?(?:hours?|hrs?|h|घंटे|घंटा)(?![\p{L}\p{M}])""", RegexOption.IGNORE_CASE)
        private val MINUTES = Regex("""(\d+)\s?(?:minutes?|mins?|मिनट)(?![\p{L}\p{M}])""", RegexOption.IGNORE_CASE)
        private val CLOCK = Regex("""\d{1,2}:\d{2}(?:\s?[ap]\.?\s?m\.?(?![\p{L}]))?""", RegexOption.IGNORE_CASE)
        private const val MINUTES_PER_HOUR = 60
        private val LEADING_NUMBER = Regex("""^\s*\d""")
    }
}
