package dev.kuntal.cockpit.source

import dev.kuntal.cockpit.data.Destination
import dev.kuntal.cockpit.data.Fetched
import dev.kuntal.cockpit.data.LatLon
import dev.kuntal.cockpit.data.RouteSource
import dev.kuntal.cockpit.data.Turn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Item 14: one route request through the stops (OSRM's via points), and each stop pinned where the route reaches it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class RouteStopsTest {
    private fun res(name: String) = requireNotNull(javaClass.classLoader!!.getResource("maps/blr/$name")).readText()
    private val from = LatLon(12.9756, 77.6066)
    private val stop = Destination("100 Feet Road", "Indiranagar", LatLon(12.9719, 77.6412))
    private val to = Destination("Koramangala 5th Block", "Bengaluru", LatLon(12.9352, 77.6245))

    @Test fun oneRequestThroughTheStopsInOrderWithTheHeadingOnlyAtTheStart() {
        val asked = mutableListOf<String>()
        val source: RouteSource = OpenRoute(pause = {}) { url -> asked += url; res("osrm_via_indiranagar_to_koramangala.json") }
        val r = (source.route(from, listOf(stop), to, 92f) as Fetched.Ok).value
        val url = asked.single()
        assertTrue(url, url.contains("/driving/77.606600,12.975600;77.641200,12.971900;77.624500,12.935200?"))
        assertTrue("one bearing for the start, empty for the rest: $url", url.endsWith("&bearings=92,60;;"))
        assertEquals(listOf(stop), r.stops.map { it.place })
        val at = r.stops.single().pointIndex
        assertTrue("the stop lies inside the route: $at of ${r.points.size}", at in 1 until r.points.size - 1)
        assertEquals("the router's arrival at the stop is where it is pinned", Turn.Arrive, r.steps.first { it.pointIndex == at }.turn)
        assertEquals(to, r.to)
        assertTrue(r.distanceM > 9_000)
    }

    @Test fun aReplyWithoutOneLegPerStopPinsNone() {
        val one = res("osrm_via_indiranagar_to_koramangala.json")
        val r = OpenRoute.parseRoute(one, to, listOf(stop, stop))!!
        assertTrue(r.stops.isEmpty())
    }

    @Test fun aStopOffTheEarthIsNoRequest() {
        val asked = mutableListOf<String>()
        val bad = stop.copy(at = LatLon(Double.NaN, 0.0))
        assertTrue(OpenRoute(pause = {}) { asked += it; null }.route(from, listOf(bad), to, null) is Fetched.Failed)
        assertTrue(asked.isEmpty())
    }
}
