package dev.kuntal.cockpit.data

import org.junit.Assert.assertEquals
import org.junit.Test

/** The last music searches survive a new process (the store), and whatever is in the store is cleaned on reading. */
class RecentSearchesTest {
    private class Mem(var value: String? = null) : RecentStore {
        var writes = 0
        override fun read() = value
        override fun write(value: String) { this.value = value; writes++ }
    }

    @Test fun `five searches survive a new process, newest first`() {
        val store = Mem()
        val r = RecentSearches(store)
        listOf("kesariya", "arijit singh", "lofi", "AP Dhillon", "raabta", "tum hi ho").forEach(r::add)
        val again = RecentSearches(store)                    // the car was switched off and on
        assertEquals(listOf("tum hi ho", "raabta", "AP Dhillon", "lofi", "arijit singh"), again.items.value)
    }

    @Test fun `searching again moves it to the top instead of adding it twice`() {
        val r = RecentSearches(Mem())
        r.add("kesariya"); r.add("lofi"); r.add("kesariya")
        assertEquals(listOf("kesariya", "lofi"), r.items.value)
    }

    @Test fun `the cross removes one, and it stays removed after a restart`() {
        val store = Mem()
        val r = RecentSearches(store)
        r.add("kesariya"); r.add("lofi")
        r.remove("kesariya")
        assertEquals(listOf("lofi"), RecentSearches(store).items.value)
    }

    @Test fun `a damaged store is cleaned on reading, never shown as is`() {
        val raw = "  lofi  \n\n\u0007\nlofi\nRight-to-left \u202E override\n" + "x".repeat(500) + "\na\nb\nc\nd"
        val items = RecentSearches(Mem(raw)).items.value
        assertEquals(RecentSearches.MAX, items.size)
        assertEquals("lofi", items[0])
        assertEquals("Right-to-left override", items[1])
        assertEquals(MediaSearch.MAX, items[2].length)
    }

    @Test fun `a store that throws keeps the list in memory and never crashes`() {
        val broken = object : RecentStore {
            override fun read(): String = error("disk gone")
            override fun write(value: String) = error("disk gone")
        }
        val r = RecentSearches(broken)
        r.add("kesariya")
        assertEquals(listOf("kesariya"), r.items.value)
    }

    @Test fun `blank searches and no-op changes write nothing`() {
        val store = Mem()
        val r = RecentSearches(store)
        r.add("   "); r.remove("never there")
        assertEquals(0, store.writes)
    }
}
