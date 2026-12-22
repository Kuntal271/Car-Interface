package dev.kuntal.cockpit.data

import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.LocalGrammar
import dev.kuntal.cockpit.voice.core.MegCommand
import dev.kuntal.cockpit.voice.core.SavedPlaceTalk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Item 1: the words that mean the driver's saved Home or Work, and only those; a shop called "Home Centre" is still a name. */
class SavedWordsTest {
    @Test fun theSavedPlacesWordsAndOnlyThem() {
        listOf("home", "Home", "my home", "ghar", "घर", " home ").forEach { assertEquals(it, SavedKind.Home, SavedWords.of(it)) }
        listOf("work", "office", "my office", "the office", "Office").forEach { assertEquals(it, SavedKind.Work, SavedWords.of(it)) }
        listOf("home centre", "work cafe", "homestay", "office depot", "the home depot", "").forEach { assertNull(it, SavedWords.of(it)) }
    }

    /** What the driver says reaches the map as one of those words (the grammar already had these; pinned here for item 1). */
    @Test fun spokenHomeAndWorkBecomeTheWords() {
        val said = mapOf(
            "take me home" to SavedKind.Home, "ghar chalo" to SavedKind.Home, "hey meg umm take me home please" to SavedKind.Home,
            "navigate to work" to SavedKind.Work, "navigate to office" to SavedKind.Work, "office chalo" to SavedKind.Work,
            "take me to the office" to SavedKind.Work,
        )
        for ((text, kind) in said) {
            val c = LocalGrammar.parse(text)?.command
            assertTrue("$text -> $c", c is MegCommand.Navigate)
            assertEquals(text, kind, SavedWords.of((c as MegCommand.Navigate).query))
        }
        val shop = LocalGrammar.parse("navigate to Home Centre")?.command as MegCommand.Navigate
        assertNull("a shop's name is searched as a name", SavedWords.of(shop.query))
    }

    @Test fun herLineSaysItWentToGoogleMapsAndWhereToSaveIt() {
        assertEquals(
            "Home isn't saved on our map yet, so Google Maps is taking you there. To save it, open the map's search and tap Set home.",
            SavedPlaceTalk.notSaved(Lang.En, "Home", null),
        )
        assertEquals(
            "Office abhi humare map pe save nahi hai, isliye Google Maps le chalega. Save karne ke liye map ki search mein Set work dabaiye.",
            SavedPlaceTalk.notSaved(Lang.Hinglish, "Office", null),
        )
        assertTrue(SavedPlaceTalk.notSaved(Lang.En, "Work", "Google Maps isn't installed.").contains("and Google Maps didn't open"))
    }
}
