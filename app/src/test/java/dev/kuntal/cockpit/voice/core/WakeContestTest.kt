package dev.kuntal.cockpit.voice.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WakeContestTest {
    @Test fun thePhrasesCompeteWithCommonWords() {
        val g = WakeContest.grammar(listOf(WakePhrase.HEY_MEG))!!
        assertTrue("\"hey meg\"" in g && "\"mate\"" in g && "\"[unk]\"" in g)
        assertTrue("a list of quoted words", Regex("\\[\"[^\"]+\"(, \"[^\"]+\")*]").matches(g))
        assertTrue("none of the rivals is the name itself", Regex("\"(meg|mag|megan|meghan)\"") !in g)
    }

    /** A lone "Meg" or "girl" was not measured this way: only the free-form words can confirm those, as before. */
    @Test fun onlyForThePhraseMeasuredThatWay() {
        val others = WakePhrase.ALL.filter { it.id != "hey_meg" }
        assertNull(WakeContest.grammar(others))
        assertNull(WakeContest.wonBy("{\"text\" : \"hey girl\"}", WakePhrase.ALL))
    }

    @Test fun whoWon() {
        assertEquals("hey_meg", WakeContest.wonBy("{\"text\" : \"the hey meg next song\"}", listOf(WakePhrase.HEY_MEG))?.id)
        listOf("hey mate next song", "a make", "", "message mega").forEach { assertNull(it, WakeContest.wonBy("{\"text\" : \"$it\"}", listOf(WakePhrase.HEY_MEG))) }
    }
}
