package dev.kuntal.cockpit.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** qa-drive 52: a turn is only near while the car moves, and nothing waits more than 60 s for one. */
class TurnHoldTest {
    private val h = TurnHold()

    /** Seconds a line waits, asked once every [stepS] for at most [s] seconds: until the first time it is let through. */
    private fun held(s: Int, near: Boolean, kmh: Double?, stepS: Int = 1, from: Long = 0L) =
        (0 until s step stepS).takeWhile { h.holds(from + it * 1_000L, near, kmh) }.count() * stepS

    @Test fun movingIntoATurnHoldsStandingDoesNot() {
        assertTrue(h.holds(0, nearTurn = true, kmh = 30.0))
        assertFalse("at the pump, 0 km/h", TurnHold().holds(0, nearTurn = true, kmh = 0.0))
        assertFalse("in a jam, 3 km/h", TurnHold().holds(0, nearTurn = true, kmh = 3.0))
        assertFalse("far from any turn", TurnHold().holds(0, nearTurn = false, kmh = 60.0))
    }

    @Test fun noSpeedKnownHoldsAMinuteAtMost() {
        assertEquals(60, held(300, near = true, kmh = null))
    }

    @Test fun aLineBehindAQueueOfLightsWaitsAMinuteAtMost() {
        assertEquals("crawling through turn after turn", 60, held(600, near = true, kmh = 12.0))
    }

    @Test fun megsRemindersAskEveryFifteenSecondsAndStillGetTheirMinute() {
        assertEquals(60, held(300, near = true, kmh = 20.0, stepS = 15))
    }

    @Test fun aNewLineLaterHasItsOwnMinute() {
        held(120, near = true, kmh = 20.0)
        assertTrue("five minutes later, another line near another turn", h.holds(420_000L, nearTurn = true, kmh = 20.0))
    }
}
