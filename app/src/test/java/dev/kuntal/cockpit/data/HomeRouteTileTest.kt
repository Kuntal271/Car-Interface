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
}
