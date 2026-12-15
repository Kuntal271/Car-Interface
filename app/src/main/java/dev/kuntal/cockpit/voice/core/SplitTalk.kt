package dev.kuntal.cockpit.voice.core

/**
 * How opening two apps side by side went. [Windows]: two freeform windows over the content area. [Adjacent]: no freeform windows
 * here, so Android was asked for its own split screen (phones and tablets; the system may still show the second app full screen).
 * [Unknown]: a spoken name matched no installed app ([SplitResult.unknown] says which).
 */
enum class SplitOutcome { Windows, Adjacent, SameApp, NoApp, Refused, Unknown }

/** One side-by-side attempt: what happened, and the app labels as Meg says them. */
data class SplitResult(val outcome: SplitOutcome, val left: String = "", val right: String = "", val unknown: String = "")

/** "split screen", "Maps and Spotify side by side", "split YouTube Music aur Maps": [MegCommand.Split]. */
object SplitPhrases {
    private val BARE = setOf(
        "split screen", "split view", "split the screen", "side by side", "open split screen", "start split screen", "split screen on",
        "split screen karo", "screen split karo", "split screen kholo", "apps side by side", "two apps", "do apps saath mein",
    )
    private const val APP = "(?:the )?(.+?)(?: app)?"
    private const val AND = "(?:and|aur|with|plus)"
    private const val OPEN = "(?:open |show |put |launch |kholo )?"
    private const val TAIL = "(?:side by side|in split screen|in split view|on split screen|split screen|split view|saath mein|ek saath)"
    private val NAMED = listOf(
        // "open Maps and open Spotify side by side": the verb may come again before the second app, and is not part of its name
        Regex("^$OPEN$APP $AND $OPEN$APP $TAIL(?: kholo| karo)?$"),
        Regex("^(?:split|split screen|split view|side by side)(?: with)? $APP $AND $APP$"),
    )

    /**
     * Whether a split asked for is the cockpit's own Maps and music screen: a bare "split screen", or one side a map and the other
     * YouTube Music (or just "music"). Any other pair opens the two apps in windows.
     */
    fun native(left: String?, right: String?): Boolean {
        if (left == null && right == null) return true
        val a = left?.trim()?.lowercase() ?: return false
        val b = right?.trim()?.lowercase() ?: return false
        return (a in MAPS && b in MUSIC) || (a in MUSIC && b in MAPS)
    }

    private val MAPS = setOf("maps", "map", "google maps", "navigation", "the map")
    private val MUSIC = setOf("youtube music", "yt music", "music", "youtube", "songs", "gaane")

    fun parse(s: String): MegCommand? {
        if (s in BARE) return MegCommand.Split()
        val m = NAMED.firstNotNullOfOrNull { it.matchEntire(s) } ?: return null
        val (a, b) = m.destructured
        return if (a.isBlank() || b.isBlank()) null else MegCommand.Split(a.trim(), b.trim())
    }
}

class SplitReplies(private val lang: Lang) {
    private fun t(en: String, hi: String) = if (lang == Lang.En) en else hi

    /** The cockpit's own Maps and music screen opened. */
    fun native() = t("Maps and music, side by side.", "Maps aur music, saath mein.")

    /** What she says once the launcher has tried. */
    fun said(r: SplitResult): String = when (r.outcome) {
        SplitOutcome.Windows -> t("${r.left} on the left, ${r.right} on the right.", "Left mein ${r.left}, right mein ${r.right}.")
        SplitOutcome.Adjacent -> t(
            "I've asked Android to put ${r.left} and ${r.right} side by side.",
            "${r.left} aur ${r.right} ko side by side lagane ko bola hai.",
        )
        SplitOutcome.SameApp -> t("Pick two different apps to open side by side.", "Side by side ke liye do alag apps chuniye.")
        SplitOutcome.Unknown -> t("I couldn't find an app called ${r.unknown}.", "${r.unknown} naam ka koi app nahi mila.")
        SplitOutcome.NoApp -> t("One of those apps isn't installed.", "In mein se ek app installed nahi hai.")
        SplitOutcome.Refused -> t(
            "The system wouldn't open them side by side. The install guide shows how to switch on windows.",
            "System ne side by side nahi khola. Windows on karne ka tareeka install guide mein hai.",
        )
    }
}
