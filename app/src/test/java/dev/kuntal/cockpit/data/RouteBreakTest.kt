package dev.kuntal.cockpit.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** QA breaks for following a route: routes that come back past themselves, where the nearest line is not the right one. */
class RouteBreakTest {
    private val dest = Destination("Home", "", LatLon(12.97, 77.60))

    /** East 1 km along 12.97 N, then back west 22 m further north, ending 11 m from where it started (a round trip home). */
    private fun roundTrip(): Route {
        val out = (0..10).map { LatLon(12.97, 77.60 + it * 0.001) }
        val back = (10 downTo 0).map { LatLon(12.9702, 77.60 + it * 0.001) }
        val pts = out + back
        val steps = listOf(Step(0, Turn.Depart, "Head east"), Step(10, Turn.UTurn, "Make a U-turn"), Step(pts.size - 1, Turn.Arrive, "You have arrived"))
        return Route(pts, steps, 2_000.0, 240.0, dest)
    }

    @Test fun aRoundTripIsNotArrivedAtTheStart() {
        val r = roundTrip()
        // At the start, the GPS a little to the north: nearer the return lane than the way out, but the drive has not begun.
        val p = RouteProgress.of(r, LatLon(12.97012, 77.6002), hint = 0)!!
        assertFalse("arrived ${p.leftM} m before the end", p.arrived)
        assertTrue(p.leftM > 1_500)
        assertEquals(0, p.segment)
    }

    @Test fun jitterOnTheWayOutDoesNotJumpToTheWayBack() {
        val r = roundTrip()
        var hint = 0
        // driving out east with the GPS wobbling north and south by 12 m: the car must stay on the way out
        for (i in 0..80) {
            val wobble = if (i % 2 == 0) 0.00011 else -0.00005
            val p = RouteProgress.of(r, LatLon(12.97 + wobble, 77.6001 + i * 0.0001), hint)!!
            assertTrue("fix $i jumped to segment ${p.segment}", p.segment < 10)
            assertFalse(p.arrived)
            hint = p.segment
        }
    }

    @Test fun aRoundTripIsArrivedAtTheEnd() {
        val r = roundTrip()
        var hint = 0
        var last: RouteProgress? = null
        for (i in 0..10) last = RouteProgress.of(r, LatLon(12.97, 77.60 + i * 0.001), hint)!!.also { hint = it.segment }
        for (i in 10 downTo 0) last = RouteProgress.of(r, LatLon(12.9702, 77.60 + i * 0.001), hint)!!.also { hint = it.segment }
        assertTrue(last!!.arrived)
    }

    @Test fun losingTheGpsInATunnelStillFindsTheCarFurtherOn() {
        val r = roundTrip()
        // the last fix was at the start; the next one is 758 m on (0.007 degrees east), along the road
        val p = RouteProgress.of(r, LatLon(12.97, 77.607), hint = 0)!!
        assertEquals(758.0, p.alongM, 15.0)
    }
}
