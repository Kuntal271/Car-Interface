package dev.kuntal.cockpit.ui.screens

import dev.kuntal.cockpit.data.Destination
import dev.kuntal.cockpit.data.LatLon
import dev.kuntal.cockpit.data.NavState
import dev.kuntal.cockpit.data.Route
import dev.kuntal.cockpit.data.Step
import dev.kuntal.cockpit.data.Stop
import dev.kuntal.cockpit.data.Turn
import org.junit.Assert.assertEquals
import org.junit.Test

/** Drive findings 49, 50: with no signal, the note says when the line drawn is not yet the stops shown. */
class OfflineNoteTest {
    private val to = Destination("Toit", "", LatLon(0.0, 0.01))
    private val pump = Destination("HP Petrol", "", LatLon(0.0, 0.005))
    private val pts = List(11) { LatLon(0.0, it * 0.001) }
    private val steps = listOf(Step(0, Turn.Depart, "Head east"), Step(5, Turn.Arrive, "Arrive"), Step(10, Turn.Arrive, "Arrive"))
    private fun guiding(stops: List<Stop>) = NavState.Guiding(Route(pts, steps, 1100.0, 120.0, to, stops), null, offline = true)

    @Test fun theLineAndTheStopsAgreeOrNot() {
        val through = guiding(listOf(Stop(pump, 5)))
        val past = guiding(emptyList())
        assertEquals("No signal: following the last route", offlineNote(through, listOf(pump)))
        assertEquals("No signal: following the last route", offlineNote(past, emptyList()))
        assertEquals("No signal: following the last route", offlineNote(past, null))
        assertEquals("taken off, still drawn", "No signal: the route changes for your stops once there is", offlineNote(through, emptyList()))
        assertEquals("added, not yet drawn", "No signal: the route changes for your stops once there is", offlineNote(past, listOf(pump)))
    }
}
