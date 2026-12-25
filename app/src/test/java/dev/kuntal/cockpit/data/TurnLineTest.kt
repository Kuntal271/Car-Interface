package dev.kuntal.cockpit.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** S12 / S15: the status bar's next turn: Google's while it guides, else ours; nothing without a route. */
class TurnLineTest {
    @Test fun noRouteNoLine() = assertNull(TurnLine.of(NavState.Idle, null, false))

    @Test fun googlesTurnWins() {
        val g = NavGuide("Turn right onto Outer Ring Road", "300 m", "ETA 6:40 pm")
        assertEquals(TurnLine(Turn.Right, "300 m", "Turn right onto Outer Ring Road"), TurnLine.of(NavState.Idle, g, false))
    }
}
