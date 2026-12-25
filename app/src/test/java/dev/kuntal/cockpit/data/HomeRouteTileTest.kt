package dev.kuntal.cockpit.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The Home Maps tile while a route runs (drive finding 7): the place and the minutes left, else Google Maps' turn, else nothing. */
class HomeRouteTileTest {
    private val toit = Destination("Toit Brewpub", "Indiranagar", LatLon(12.979, 77.640))

    @Test fun noRouteKeepsWhereTo() = assertNull(HomeContent.routeTile(NavState.Idle, null))

    @Test fun findingTheRouteNamesThePlace() {
        val t = HomeContent.routeTile(NavState.Planning(toit), null)!!
        assertEquals("Toit Brewpub", t.title); assertEquals("Finding the route", t.subtitle)
    }

    @Test fun googleMapsTurnWhenTheOpenMapIsIdle() {
        val t = HomeContent.routeTile(NavState.Idle, NavGuide("Turn left onto 100 Feet Road", "300 m", "ETA 6:40 pm"))!!
        assertEquals("300 m", t.value); assertEquals("Turn left onto 100 Feet Road", t.title); assertEquals("ETA 6:40 pm", t.subtitle)
    }

    @Test fun arrivedIsNoLongerARoute() = assertNull(HomeContent.routeTile(NavState.Arrived(toit), null))

    private val r = Route(listOf(LatLon(12.97, 77.60), LatLon(12.979, 77.64)), listOf(Step(1, Turn.Arrive, "Your destination is ahead")), 5_000.0, 1_200.0, toit)
    private val on = NavState.Guiding(r, RouteProgress(0, 0.0, 0.0, r.steps[0], 5_000.0, 5_000.0, 1_200.0))

    /** The map and Meg say the time learned from the driver's own drives; Home used to say the router's. */
    @Test fun theMinutesAreTheOnesTheMapAndMegSay() {
        val learned = ArrivalTime { s, _ -> s * 1.6 }
        val t = HomeContent.routeTile(on, null) { learned.shown(it, 0L) }!!
        assertEquals("32", t.value); assertEquals("min", t.unit)
        assertEquals("rounded as the map does", "20", HomeContent.routeTile(on.copy(progress = on.progress!!.copy(leftS = 1_215.0)), null)!!.value)
        assertEquals("1", HomeContent.routeTile(on.copy(progress = on.progress!!.copy(leftS = 5.0)), null)!!.value)
    }

    @Test fun withNoGpsTheTileSaysSo() {
        assertEquals("On the way", HomeContent.routeTile(on, null)!!.subtitle)
        assertEquals("GPS lost", HomeContent.routeTile(on, null, lost = true)!!.subtitle)
    }
}
