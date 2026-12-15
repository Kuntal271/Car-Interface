package dev.kuntal.cockpit.voice

import dev.kuntal.cockpit.voice.core.MegCommand
import dev.kuntal.cockpit.voice.core.OfflineAnswers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** QA A's open bug: fuel and range questions are the chat's, so offline they got "can't reach my chat" with the readings at hand. */
class OfflineAnswersTest {
    @Test fun carQuestionsAreAnsweredFromTheReadingsWhenTheChatIsOff() {
        listOf("how much fuel is left", "kitna petrol hai", "what's my range", "is the engine hot", "how much fuel do I have left").forEach {
            assertEquals(it, MegCommand.CarHealth, OfflineAnswers.carQuestion(it))
        }
        listOf("tell me a joke", "I'm bored", "what's the weather like").forEach { assertNull(it, OfflineAnswers.carQuestion(it)) }
    }
}

/** Team maps' findings: "I couldn't find" only after a real search, "Google Maps is taking you" only when it opened. */
class MapMissTest {
    private val r = dev.kuntal.cockpit.voice.core.Replies(dev.kuntal.cockpit.voice.core.Lang.En)

    @Test fun eachMissSaysWhatReallyHappened() {
        val m = dev.kuntal.cockpit.voice.core.MapMiss
        assertEquals("I couldn't find Airport on our map, so Google Maps is taking you there.", m.says(r, dev.kuntal.cockpit.voice.core.MapMiss.NotFound, "Airport", null))
        val off = m.says(r, dev.kuntal.cockpit.voice.core.MapMiss.Offline, "Airport", null)
        org.junit.Assert.assertTrue(off, "internet" in off && "couldn't find" !in off)
        val noFix = m.says(r, dev.kuntal.cockpit.voice.core.MapMiss.NoPosition, "Airport", null)
        org.junit.Assert.assertTrue(noFix, "position" in noFix && "couldn't find" !in noFix)
        dev.kuntal.cockpit.voice.core.MapMiss.entries.forEach { why ->
            val failed = m.says(r, why, "Airport", "I couldn't open Maps on this unit.")
            org.junit.Assert.assertTrue("$why: $failed", "taking you" !in failed)
        }
    }
}
