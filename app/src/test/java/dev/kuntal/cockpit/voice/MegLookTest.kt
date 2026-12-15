package dev.kuntal.cockpit.voice

import dev.kuntal.cockpit.voice.core.MegLevel
import dev.kuntal.cockpit.voice.core.MegLook
import dev.kuntal.cockpit.voice.core.MegUi
import dev.kuntal.cockpit.voice.core.Option
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MegLookTest {
    @After fun reset() = MegLevel.quiet()

    @Test fun everyStateHasItsLook() {
        assertEquals(MegLook.Idle, MegLook.of(MegUi.Idle))
        assertEquals(MegLook.Listening, MegLook.of(MegUi.Listening("navigate")))
        assertEquals(MegLook.YourTurn, MegLook.of(MegUi.Listening(answering = true, asked = "Which one?")))
        assertEquals(MegLook.Thinking, MegLook.of(MegUi.Working("call mum")))
        assertEquals(MegLook.Speaking, MegLook.of(MegUi.Speaking("hi", "Hello")))
        assertEquals(MegLook.Alert, MegLook.of(MegUi.Speaking("", "Battery is low", alert = "Low battery · 11.6 V")))
    }

    @Test fun askingIsSpeakingBecauseTheMicIsStillShut() {
        val asking = MegUi.Asking("call", "Which Rahul?", "Say first or second", listOf(Option("Rahul", "Work"), Option("Rahul", "Home")))
        assertEquals(MegLook.Speaking, MegLook.of(asking))
    }

    @Test fun onlyIdleIsStillAndOnlyListeningLooksHear() {
        assertEquals(listOf(MegLook.Idle), MegLook.entries.filter { !it.moves })
        assertEquals(listOf(MegLook.Listening, MegLook.YourTurn), MegLook.entries.filter { it.hears })
    }

    @Test fun levelRisesAtOnceAndFallsSlowly() {
        MegLevel.mic(10f)
        assertEquals(1f, MegLevel.value, 0f)
        MegLevel.mic(-2f)
        assertTrue(MegLevel.value > .5f && MegLevel.value < 1f)          // a gap between syllables does not drop it to nothing
        repeat(20) { MegLevel.mic(-2f) }
        assertTrue(MegLevel.value < .01f)
    }

    @Test fun absurdLevelsStayInRange() {
        for (db in listOf(Float.NaN, Float.NEGATIVE_INFINITY, Float.POSITIVE_INFINITY, -1e9f, 1e9f, 4f)) {
            MegLevel.quiet(); MegLevel.mic(db)
            assertFalse("$db", MegLevel.value.isNaN())
            assertTrue("$db", MegLevel.value in 0f..1f)
        }
        MegLevel.quiet()
        assertEquals(0f, MegLevel.value, 0f)
    }
}
