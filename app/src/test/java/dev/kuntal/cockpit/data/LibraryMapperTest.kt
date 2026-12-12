package dev.kuntal.cockpit.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** YouTube Music's browse tree -> the Media screen's library rows. */
class LibraryMapperTest {
    private fun shelf(id: String, title: String) = LibNode(id, title, browsable = true)
    private fun song(id: String, title: String, sub: String = "") = LibNode(id, title, sub, playable = true)

    @Test fun shelvesBecomeHeadersWithTheirPlayableChildren() {
        val top = listOf(shelf("mixes", "Mixes"), shelf("dl", "Downloads"))
        val kids = mapOf(
            "mixes" to listOf(song("m1", "My Supermix"), song("m2", "Discover Mix", "Made for you")),
            "dl" to listOf(song("d1", "Kesariya", "Arijit Singh")),
        )
        assertEquals(
            listOf(
                LibRow.Header("Mixes"), LibRow.Item("m1", "My Supermix", "", true), LibRow.Item("m2", "Discover Mix", "Made for you", true),
                LibRow.Header("Downloads"), LibRow.Item("d1", "Kesariya", "Arijit Singh", true),
            ),
            LibraryMapper.rows(top, kids),
        )
    }

    @Test fun playableRootItemsComeFirstAndAreNotRepeatedAsShelves() {
        val top = listOf(shelf("lib", "Library"), LibNode("radio", "Your radio", browsable = true, playable = true))
        val rows = LibraryMapper.rows(top, mapOf("lib" to listOf(song("s1", "One")), "radio" to listOf(song("x", "X"))))
        assertEquals(listOf(LibRow.Item("radio", "Your radio", "", true), LibRow.Header("Library"), LibRow.Item("s1", "One", "", true)), rows)
    }

    @Test fun emptyFailedOrUnloadedShelvesHaveNoHeader() {
        val top = listOf(shelf("a", "Empty"), shelf("b", "Not loaded"), shelf("c", "Full"))
        val rows = LibraryMapper.rows(top, mapOf("a" to emptyList(), "c" to listOf(song("c1", "Song"))))
        assertEquals(listOf(LibRow.Header("Full"), LibRow.Item("c1", "Song", "", true)), rows)
    }

    @Test fun browseOnlyChildrenAreListedButNotPlayable() {
        val rows = LibraryMapper.rows(listOf(shelf("pl", "Playlists")), mapOf("pl" to listOf(shelf("p1", "Road trip"))))
        assertEquals(listOf(LibRow.Header("Playlists"), LibRow.Item("p1", "Road trip", "", false)), rows)
        assertEquals(LibraryState.Unavailable, LibraryMapper.state(rows))        // nothing to play: no panel
    }

    @Test fun blankAndRepeatedIdsAreDropped() {
        val rows = LibraryMapper.rows(
            listOf(shelf("s", "Shelf")),
            mapOf("s" to listOf(song("", "No id"), song("a", "First"), song("a", "Again"), song("b", "Second"))),
        )
        assertEquals(listOf("First", "Second"), rows.filterIsInstance<LibRow.Item>().map { it.title })
    }

    @Test fun titlesAreCleanedAndBounded() {
        assertEquals("Line one line two", LibraryMapper.clean("  Line\u0000 one\nline​ two  "))
        assertEquals(LibraryMapper.MAX_TITLE, LibraryMapper.clean("x".repeat(10_000)).length)
        val rows = LibraryMapper.rows(listOf(shelf("s", "\u0007")), mapOf("s" to listOf(song("a", "   "))))
        assertEquals(listOf(LibRow.Header("Untitled"), LibRow.Item("a", "Untitled", "", true)), rows)
    }

    @Test fun aHugeTreeIsCappedAndNeverEndsOnAHeader() {
        val top = (1..50).map { shelf("s$it", "Shelf $it") }
        val kids = top.associate { s -> s.id to (1..500).map { song("${s.id}/$it", "Song $it") } }
        val rows = LibraryMapper.rows(top, kids)
        assertTrue(rows.size <= LibraryMapper.MAX_ROWS)
        assertTrue(rows.last() is LibRow.Item)
        assertEquals(LibraryMapper.MAX_SHELVES, LibraryMapper.shelves(top).size)
        // each shelf shows at most PER_SHELF songs
        val firstShelf = rows.drop(1).takeWhile { it is LibRow.Item }
        assertEquals(LibraryMapper.PER_SHELF, firstShelf.size)
    }

    @Test fun anEmptyRootIsUnavailableAndAPlayableOneIsReady() {
        assertEquals(LibraryState.Unavailable, LibraryMapper.state(LibraryMapper.rows(emptyList(), emptyMap())))
        val rows = LibraryMapper.rows(listOf(song("a", "A")), emptyMap())
        assertEquals(LibraryState.Ready(rows), LibraryMapper.state(rows))
    }
}
