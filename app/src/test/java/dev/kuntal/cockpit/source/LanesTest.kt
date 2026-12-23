package dev.kuntal.cockpit.source

import dev.kuntal.cockpit.data.Destination
import dev.kuntal.cockpit.data.LaneSpot
import dev.kuntal.cockpit.data.LatLon
import dev.kuntal.cockpit.data.RoadLane
import dev.kuntal.cockpit.data.Route
import dev.kuntal.cockpit.data.RouteProgress
import dev.kuntal.cockpit.data.lanesAhead
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Item 18, which lane to be in, on the recorded Bengaluru routes that have lanes (to Phoenix Marketcity and to the petrol pump):
 * the router's lanes are kept, shown only for the next junction that has them, within 1 km, up to six; nothing where there are none.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class LanesTest {
    private fun route(name: String): Route {
        val body = requireNotNull(javaClass.classLoader!!.getResource("maps/blr/$name")).readText()
        return OpenRoute.parseRoute(body, Destination("To", "", LatLon(12.99, 77.69)))!!
    }

    /** Where the car is when it is [metres] before [spot] along the line, on it. */
    private fun before(r: Route, spot: LaneSpot, metres: Double): RouteProgress {
        val target = r.along[spot.pointIndex] - metres
        val i = r.along.indices.last { r.along[it] <= target }
        return RouteProgress.of(r, r.points[i])!!
    }

    @Test fun theLanesTheRouterSendsAreKeptOnBothRecordedRoutes() {
        for (name in listOf("osrm_phoenix.json", "osrm_petrol.json")) {
            val r = route(name)
            assertEquals(name, 2, r.lanes.size)
            val spot = r.lanes.first()
            assertEquals(listOf(listOf("straight"), listOf("straight"), listOf("straight", "right")), spot.lanes.map { it.arrows })
            assertTrue(spot.lanes.all { it.take })
            assertTrue("pinned in order on the line", r.lanes.map { it.pointIndex }.zipWithNext().all { (a, b) -> a <= b })
        }
    }

    @Test fun shownWithin1KmOfTheNextJunctionOnly() {
        val r = route("osrm_phoenix.json")
        val spot = r.lanes.first()
        assertEquals(spot, r.lanesAhead(before(r, spot, 600.0)))
        assertEquals(spot, r.lanesAhead(before(r, spot, 60.0)))
        assertNull("too far yet", r.lanesAhead(before(r, spot, 1_600.0)))
    }

    @Test fun offTheRouteNothing() {
        val r = route("osrm_phoenix.json")
        val p = before(r, r.lanes.first(), 300.0)
        assertNull(r.lanesAhead(p.copy(offM = 120.0)))
    }

    @Test fun aRouteWithNoLanesShowsNoneAnywhere() {
        val r = route("osrm_koramangala.json")
        assertTrue(r.lanes.isEmpty())
        assertTrue(r.points.indices.step(10).all { i -> RouteProgress.of(r, r.points[i])?.let(r::lanesAhead) == null })
    }

    @Test fun moreThanSixLanesOrLanesPastTheNextTurnShowNone() {
        val r = route("osrm_phoenix.json")
        val spot = r.lanes.first()
        val wide = Route(r.points, r.steps, r.distanceM, r.durationS, r.to, r.stops, listOf(spot.copy(lanes = List(7) { RoadLane(listOf("straight"), true) })))
        assertNull(wide.lanesAhead(before(wide, spot, 300.0)))
        val p = before(r, spot, 300.0)
        val turnFirst = dev.kuntal.cockpit.data.Step(spot.pointIndex - 1, dev.kuntal.cockpit.data.Turn.Left, "Turn left")
        assertNull("the next turn comes first: its own lanes are not known", r.lanesAhead(p.copy(next = turnFirst)))
    }
}
