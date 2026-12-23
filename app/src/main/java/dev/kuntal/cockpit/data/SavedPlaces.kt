package dev.kuntal.cockpit.data

/** A place the driver saved by name on the map: Home or Work ("take me home", "navigate to work"). */
enum class SavedKind(val label: String) { Home("Home"), Work("Work") }

/** The driver's saved Home and Work; null where none is saved yet. */
data class SavedPlaces(val home: Destination? = null, val work: Destination? = null) {
    operator fun get(kind: SavedKind): Destination? = if (kind == SavedKind.Home) home else work

    fun with(kind: SavedKind, place: Destination?): SavedPlaces = if (kind == SavedKind.Home) copy(home = place) else copy(work = place)
}

/**
 * What came of "set this as home" ([PlaceBook.saveHere]): saving where the car stands as Home or Work. Nothing is changed unless the
 * answer is [Saved].
 */
sealed interface SaveHere {
    /** Saved. [place] is named after a recent destination within 50 m, else plainly ("Saved here, 23 Dec"); nothing renames it. */
    data class Saved(val place: Destination) : SaveHere
    /** One is saved there already: ask the driver, then call again with replace = true. */
    data class Taken(val current: Destination) : SaveHere
    /** No position at all (location off, no fix since the start). */
    data object NoFix : SaveHere
    /** The last fix is too old. No longer answered: [PlaceBook.saveHere] waits for a fresh one. Kept so callers' whens still compile. */
    data object Stale : SaveHere
    /** The fix is too rough to save a place by: [accuracyM] metres either way. */
    data class Rough(val accuracyM: Float) : SaveHere
    /** This map keeps no saved places. */
    data object NotHere : SaveHere
    /** Only "approximate" location is allowed: no fix is ever close enough. Precise location for Cockpit, in Android's settings. */
    data object Imprecise : SaveHere
    /** The car is moving (over about 10 km/h): Home and Work are places to park. Nothing saved. */
    data object Moving : SaveHere
}

/**
 * A "set this as home" under way ([PlaceBook.saveHere]). [waiting]: the answer comes later (the GPS was woken for a fresh fix, up to
 * about 10 s): say "One moment, finding where we are". [cancel]: nothing is saved, no answer comes, and the GPS rests again.
 */
interface SaveWait {
    val waiting: Boolean
    fun cancel()

    companion object {
        /** Answered already, before saveHere returned. */
        val DONE: SaveWait = object : SaveWait {
            override val waiting = false
            override fun cancel() = Unit
        }
    }
}

/**
 * The saved place a destination's words mean, or null for any other place. Only the whole words: "home", "ghar", "work", "office"
 * (with "my" or "the" before them) are the saved place; "Home Centre" and "Work Cafe" are names to search for, as before.
 */
object SavedWords {
    fun of(query: String): SavedKind? {
        val w = query.trim().lowercase().replace(SPACES, " ").removePrefix("my ").removePrefix("the ").removePrefix("mera ").trim()
        return when (w) {
            in HOME -> SavedKind.Home
            in WORK -> SavedKind.Work
            else -> null
        }
    }

    private val SPACES = Regex("\\s+")
    private val HOME = setOf("home", "house", "ghar", "घर", "home address")
    private val WORK = setOf("work", "office", "workplace", "ofis", "daftar", "ऑफिस", "दफ्तर", "work address", "office address")
}
