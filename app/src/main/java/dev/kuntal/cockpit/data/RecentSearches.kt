package dev.kuntal.cockpit.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Where the last music searches are kept between runs (the app's private preferences); null keeps them in memory only. */
interface RecentStore {
    fun read(): String?
    fun write(value: String)
}

/**
 * The last music searches, newest first, at most [MAX]. They were saved screen state only, which an ignition cycle does not keep
 * (on the unit every drive starts a new process): now they are written to [store] on every change and read back, cleaned, on the
 * next start. Anything damaged in the store (blank lines, control characters, repeats, too many) is cleaned on reading.
 */
class RecentSearches(private val store: RecentStore? = null) {
    private val s = MutableStateFlow(parse(runCatching { store?.read() }.getOrNull()))
    val items: StateFlow<List<String>> = s.asStateFlow()

    /** [query] goes to the top (moved there if it was already in the list). */
    fun add(query: String) = set(listOf(MediaSearch.clean(query)) + s.value)

    /** The driver took [query] off the list (its cross). */
    fun remove(query: String) = set(s.value.filter { it != query })

    private fun set(list: List<String>) {
        val next = tidy(list)
        if (next == s.value) return
        s.value = next
        runCatching { store?.write(encode(next)) }
    }

    companion object {
        const val MAX = 5

        /** Searches to begin with while there are none of the driver's own; the first one played takes their place. */
        val STARTERS = listOf("Road trip songs", "Kishore Kumar hits", "Bollywood 90s", "Rainy day songs")

        /** One search per line, cleaned: blank, repeated and extra lines go. */
        fun parse(raw: String?): List<String> = tidy(raw.orEmpty().split('\n'))

        fun encode(list: List<String>): String = list.joinToString("\n")

        private fun tidy(list: List<String>) = list.map(MediaSearch::clean).filter { it.isNotEmpty() }.distinct().take(MAX)
    }
}
