package dev.kuntal.cockpit.data

/** A place the driver saved by name on the map: Home or Work ("take me home", "navigate to work"). */
enum class SavedKind(val label: String) { Home("Home"), Work("Work") }

/** The driver's saved Home and Work; null where none is saved yet. */
data class SavedPlaces(val home: Destination? = null, val work: Destination? = null) {
    operator fun get(kind: SavedKind): Destination? = if (kind == SavedKind.Home) home else work

    fun with(kind: SavedKind, place: Destination?): SavedPlaces = if (kind == SavedKind.Home) copy(home = place) else copy(work = place)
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
