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

    companion object {
        const val MAPS = "com.google.android.apps.maps"

        /**
         * From the notification's text fields (title, text, sub text, big text, in that order of trust). Null when none of them says
         * anything (Maps' "searching for GPS" or a blank notification).
         */
        fun from(title: String?, text: String?, sub: String?, big: String? = null): NavGuide? {
            val lines = listOfNotNull(title, text, big, sub).map { it.replace(SPACE, " ").trim() }.filter { it.isNotEmpty() }.distinct()
            if (lines.isEmpty()) return null
            val eta = lines.firstOrNull { ETA.containsMatchIn(it) && !isOnlyDistance(it) }
            val distLine = lines.firstOrNull { DIST.containsMatchIn(it) && it != eta }
            val distance = distLine?.let { DIST.find(it)?.value?.trim() }
            val rest = lines.filter { it != eta }
                .map { if (it == distLine) it.replace(DIST, "").trim(' ', '-', '·', ',', '.') else it }
                .filter { it.isNotEmpty() }
            val instruction = rest.firstOrNull() ?: distance ?: return null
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

        private val SPACE = Regex("\\s+")
        private val DIST = Regex("""(?<![\w.])\d+(?:[.,]\d+)?\s?(?:km|m|mi|ft|yd)\b""", RegexOption.IGNORE_CASE)
        private val ETA = Regex("""\b(?:eta|arrival|arrive|min|mins|hr|hrs|h)\b|\d{1,2}:\d{2}""", RegexOption.IGNORE_CASE)
    }
}
