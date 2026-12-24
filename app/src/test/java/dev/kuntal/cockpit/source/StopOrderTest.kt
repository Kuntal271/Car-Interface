package dev.kuntal.cockpit.source

import dev.kuntal.cockpit.data.Destination
import dev.kuntal.cockpit.data.Fetched
import dev.kuntal.cockpit.data.LatLon
import dev.kuntal.cockpit.data.NavState
import dev.kuntal.cockpit.data.Route
import dev.kuntal.cockpit.data.RouteProgress
import dev.kuntal.cockpit.data.Step
import dev.kuntal.cockpit.data.Stop
import dev.kuntal.cockpit.data.StopNote
import dev.kuntal.cockpit.data.Turn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

/** Night review M7: a new stop goes where the road reaches it, not always last (a pump 2 km ahead before Nandini 15 km ahead). */
@OptIn(ExperimentalCoroutinesApi::class)
class StopOrderTest {
    private val pts = List(101) { LatLon(12.9, 77.6 + it * 0.001) }                    // a straight road east, ~110 m a point
    private val to = Destination("Toit", "", pts.last())
    private val far = Destination("Nandini", "", pts[80])
    private fun route(stops: List<Stop>) = Route(pts, listOf(Step(0, Turn.Depart, "Head east"), Step(100, Turn.Arrive, "Arrive")), 11_000.0, 900.0, to, stops)

    private fun book(found: Destination, scope: CoroutineScope, d: kotlinx.coroutines.CoroutineDispatcher): Pair<TripStops, () -> Unit> {
        val r = route(listOf(Stop(far, 80)))
        val state = NavState.Guiding(r, RouteProgress.of(r, pts[10]))
        var rerouted = 0
        val t = TripStops(scope, d, { state }, { rerouted++ }, { _, _ -> Fetched.Ok(listOf(found)) }, { pts[10] })
        t.restore(listOf(far))
        return t to { }
    }

    @Test fun aPumpBeforeTheFarStopGoesFirst() = runTest {
        val d = UnconfinedTestDispatcher(testScheduler)
        val pump = Destination("HP Petrol", "", pts[30])
        val (t, _) = book(pump, CoroutineScope(backgroundScope.coroutineContext + d), d)
        t.add("HP Petrol")
        assertEquals(listOf("HP Petrol", "Nandini"), t.list.value.map { it.name })
    }

    @Test fun oneBeyondTheFarStopStaysLastAndAFailedRouteGivesTheOldListBack() = runTest {
        val d = UnconfinedTestDispatcher(testScheduler)
        val cafe = Destination("Third Wave", "", pts[90])
        val (t, _) = book(cafe, CoroutineScope(backgroundScope.coroutineContext + d), d)
        t.add("Third Wave")
        assertEquals(listOf("Nandini", "Third Wave"), t.list.value.map { it.name })
        val notes = mutableListOf<StopNote>()
        val pump = Destination("HP Petrol", "", pts[30])
        val (u, _) = book(pump, CoroutineScope(backgroundScope.coroutineContext + d), d)
        u.add("HP Petrol") { notes += it }
        u.failed()
        assertEquals(listOf("Nandini"), u.list.value.map { it.name })
        assertEquals(StopNote.NoRoute(pump), notes.single())
    }
}
