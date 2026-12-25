package dev.kuntal.cockpit.ui.voice

import dev.kuntal.cockpit.voice.core.MegLook
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Night review L9: the companion rocks while she thinks and swells while it is the driver's turn; Reduced motion keeps her still. */
class CompanionMoveTest {
    private fun moves(look: MegLook, still: Boolean = false) = (0..48).map { companionMove(look, it * .1f, still) }

    @Test fun thinkingRocks() {
        val rocks = moves(MegLook.Thinking).map { it.first }
        assertTrue("rocks both ways: $rocks", rocks.max() > 2f && rocks.min() < -2f)
        assertTrue(moves(MegLook.Thinking).all { it.second == 0f })
    }

    @Test fun yourTurnSwells() {
        val swell = moves(MegLook.YourTurn).map { it.second }
        assertTrue("swells: $swell", swell.max() > .03f && swell.min() >= 0f)
        assertTrue(moves(MegLook.YourTurn).all { it.first == 0f })
    }

    @Test fun reducedMotionAndOtherLooksStandStill() {
        for (look in MegLook.entries) assertTrue(moves(look, still = true).all { it == (0f to 0f) })
        assertTrue(moves(MegLook.Idle).all { it == (0f to 0f) })
        assertEquals(0f to 0f, companionMove(MegLook.Thinking, Float.NaN, false))
    }
}
