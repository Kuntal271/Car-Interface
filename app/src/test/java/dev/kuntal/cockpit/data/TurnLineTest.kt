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

    /** In a tunnel the last distance is old: it is not shown as if it still counted down. */
    @Test fun withNoGpsTheDistanceGivesWay() {
        val to = Destination("Toit", "", LatLon(12.979, 77.64))
        val left = Step(1, Turn.Left, "Turn left onto MG Road")
        val r = Route(listOf(LatLon(12.97, 77.60), LatLon(12.979, 77.64)), listOf(left), 5_000.0, 600.0, to)
        val on = NavState.Guiding(r, RouteProgress(0, 0.0, 0.0, left, 300.0, 5_000.0, 600.0))
        assertEquals(TurnLine(Turn.Left, "300 m", "Turn left onto MG Road"), TurnLine.of(on, null, false))
        assertEquals(TurnLine(Turn.Left, "GPS lost", "Turn left onto MG Road"), TurnLine.of(on, null, false, lost = true))
        val g = NavGuide("Turn right", "300 m")
        assertEquals("Google's own word stands", "300 m", TurnLine.of(on, g, false, lost = true)!!.distance)
    }
}
