package dev.kuntal.cockpit.data

import kotlinx.coroutines.flow.StateFlow

/** One entry of a music app's browse tree (a MediaBrowser.MediaItem, without the Android types). */
data class LibNode(val id: String, val title: String, val subtitle: String = "", val browsable: Boolean = false, val playable: Boolean = false)

/** A line of the Media screen's library panel: a section title (a shelf such as "Downloads"), or something to play. */
sealed interface LibRow {
    data class Header(val title: String) : LibRow
    data class Item(val id: String, val title: String, val subtitle: String, val playable: Boolean) : LibRow
}

/** What the library panel shows. Anything but [Ready] hides the panel. */
sealed interface LibraryState {
    /** The music app is not installed. */
    data object NotInstalled : LibraryState
    data object Connecting : LibraryState
    /** The app refused this caller, has no browse service, answered nothing, or went away. */
    data object Unavailable : LibraryState
    data class Ready(val rows: List<LibRow>) : LibraryState
}

/** A music app's library (YouTube Music through its MediaBrowserService); the Android side lives in source/MediaLibraryBrowser.kt. */
interface MusicLibrary {
    val state: StateFlow<LibraryState>
    fun play(mediaId: String)
    /**
     * Plays what [query] finds, through the same connection as [play]; only worth asking once the library is [LibraryState.Ready].
     * [onRefused] runs (on the main thread) when the app turned the search down or could not be reached, so the caller can try
     * another way instead of leaving the driver with nothing.
     */
    fun playSearch(query: String, onRefused: () -> Unit = {}) = onRefused()
}

/**
 * Turns the root's children and one level under them into the panel's rows. Pure and bounded: whatever the other app sends (huge
 * shelves, blank or repeated ids, control characters in titles) the panel gets at most [MAX_ROWS] clean rows.
 */
object LibraryMapper {
    const val MAX_ROWS = 60
    const val PER_SHELF = 12
    const val MAX_TITLE = 120
    /** How many shelves are opened one level down (each costs one request to the other app). */
    const val MAX_SHELVES = 8

    /** The shelves worth opening: browsable children of the root, in order, at most [MAX_SHELVES]. */
    fun shelves(top: List<LibNode>): List<LibNode> = top.filter { it.browsable && it.id.isNotBlank() }.distinctBy { it.id }.take(MAX_SHELVES)

    /**
     * Playable root children first (as the app lists them, e.g. "Your mix"), then each shelf as a header with its children under it.
     * A shelf with nothing in it (not loaded yet, failed, or empty) has no header. Children that can only be browsed are listed but not
     * playable (the panel shows them dimmed).
     */
    fun rows(top: List<LibNode>, children: Map<String, List<LibNode>>): List<LibRow> {
        val seen = HashSet<String>()
        val out = ArrayList<LibRow>()
        fun item(n: LibNode): LibRow.Item? =
            if (n.id.isBlank() || !seen.add(n.id)) null else LibRow.Item(n.id, clean(n.title).ifEmpty { UNTITLED }, clean(n.subtitle), n.playable)
        top.filter { it.playable }.forEach { n -> item(n)?.let { out += it } }
        for (shelf in shelves(top).filter { !it.playable }) {          // a playable shelf is already listed above as one item
            val items = children[shelf.id].orEmpty().take(PER_SHELF * 2).mapNotNull { item(it) }.take(PER_SHELF)
            if (items.isNotEmpty()) {
                out += LibRow.Header(clean(shelf.title).ifEmpty { UNTITLED })
                out += items
            }
        }
        return trimmed(out)
    }

    /** [Ready] with something playable in it, else [Unavailable]: a panel of dimmed rows only would be a panel of nothing. */
    fun state(rows: List<LibRow>): LibraryState =
        if (rows.any { it is LibRow.Item && it.playable }) LibraryState.Ready(rows) else LibraryState.Unavailable

    /**
     * Printable text only, on one line, at most [max] characters. Joiners stay (ZWJ / ZWNJ shape Devanagari half forms and join
     * emoji sequences), as do the plain direction marks; the direction overrides and isolates, which can turn the rest of a row
     * backwards, go. The cut never splits a surrogate pair (half an emoji draws as a box).
     */
    fun clean(raw: String, max: Int = MAX_TITLE): String {
        val sb = StringBuilder()
        for (c in raw) {
            val t = Character.getType(c)
            when {
                c == '\n' || c == '\r' || c == '\t' -> sb.append(' ')
                c in KEPT_FORMAT -> sb.append(c)
                t == Character.CONTROL.toInt() || t == Character.FORMAT.toInt() -> Unit
                t == Character.LINE_SEPARATOR.toInt() || t == Character.PARAGRAPH_SEPARATOR.toInt() -> sb.append(' ')
                else -> sb.append(c)
            }
        }
        val one = sb.toString().replace(SPACES, " ").trim()
        if (one.length <= max) return one
        val end = if (max > 0 && Character.isHighSurrogate(one[max - 1])) max - 1 else max
        return one.substring(0, end.coerceAtLeast(0)).trimEnd()
    }

    /** Cut at [MAX_ROWS] without leaving a header as the last row. */
    private fun trimmed(rows: List<LibRow>): List<LibRow> {
        val cut = rows.take(MAX_ROWS).toMutableList()
        while (cut.lastOrNull() is LibRow.Header) cut.removeAt(cut.lastIndex)
        return cut
    }

    private const val UNTITLED = "Untitled"
    private val SPACES = Regex("\\s+")
    /** Zero-width joiner and non-joiner, left-to-right and right-to-left marks. */
    private val KEPT_FORMAT = setOf('\u200C', '\u200D', '\u200E', '\u200F')
}
