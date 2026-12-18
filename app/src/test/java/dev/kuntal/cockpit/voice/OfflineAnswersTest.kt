package dev.kuntal.cockpit.voice

import dev.kuntal.cockpit.voice.core.MegCommand
import dev.kuntal.cockpit.voice.core.OfflineAnswers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** QA A's open bug: fuel and range questions are the chat's, so offline they got "can't reach my chat" with the readings at hand. */
class OfflineAnswersTest {
    @Test fun carQuestionsAreAnsweredFromTheReadingsWhenTheChatIsOff() {
        // A fuel question gets the fuel reading alone, short (the lead's offline-fuel round); any other car word, the whole car.
        listOf("how much fuel is left", "kitna petrol hai", "how much fuel do I have left", "can I make it to Mysore without filling up").forEach {
            assertEquals(it, MegCommand.CarQuery(dev.kuntal.cockpit.voice.core.CarTopic.Fuel), OfflineAnswers.carQuestion(it))
        }
        assertEquals(MegCommand.CarQuery(dev.kuntal.cockpit.voice.core.CarTopic.Range), OfflineAnswers.carQuestion("what's my range"))
        assertEquals(MegCommand.CarHealth, OfflineAnswers.carQuestion("is the engine hot"))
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
        assertEquals("I found Airport, but I couldn't get a route there right now, so Google Maps is taking you.",
            m.says(r, dev.kuntal.cockpit.voice.core.MapMiss.NoRoute, "Airport", null))
        dev.kuntal.cockpit.voice.core.MapMiss.entries.forEach { why ->
            val failed = m.says(r, why, "Airport", "I couldn't open Maps on this unit.")
            org.junit.Assert.assertTrue("$why: $failed", "taking you" !in failed)
        }
    }
}

/** A usual trip as a notification (CarWatch with no screen): the same words, but how to start it instead of a question. */
class RoutineNoteTest {
    @Test fun theNoteSaysHowToStartItNeverAsksIntoTheVoid() {
        val r = dev.kuntal.cockpit.voice.core.Routine("office", "Office", 9 * 60 + 15, 5)
        val en = dev.kuntal.cockpit.voice.core.RoutineReplies(dev.kuntal.cockpit.voice.core.Lang.En)
        assertEquals("Heading to Office? You usually leave around 9:15. Open Cockpit to start it.", en.note(r))
        assertEquals(en.offer(r).substringBefore(" Shall"), en.note(r).substringBefore(" Open"))
        val hi = dev.kuntal.cockpit.voice.core.RoutineReplies(dev.kuntal.cockpit.voice.core.Lang.Hinglish).note(r)
        org.junit.Assert.assertFalse(hi, hi.endsWith("?"))
    }
}
