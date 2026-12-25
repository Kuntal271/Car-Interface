package dev.kuntal.cockpit.source

import android.content.Context
import android.content.SharedPreferences
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.kuntal.cockpit.data.Destination
import dev.kuntal.cockpit.data.GeoFix
import dev.kuntal.cockpit.data.LatLon
import dev.kuntal.cockpit.data.NavState
import dev.kuntal.cockpit.data.StopNote
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.util.Locale

/**
 * Item 14, stops on our own map, on recorded answers: a kind of place picks the one ahead that adds least, a name takes the place
 * named, the minutes added are told once the new route is there, a failed route keeps the old one, a stop reached drops off and the
 * drive goes on, and a reroute, a restart and a stop taken off all keep the stops left. The storm test loses the network at every step.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [30])
class TripStopsTest {
    private fun res(name: String) = requireNotNull(javaClass.classLoader!!.getResource("maps/$name")).readText()
    private val direct by lazy { res("osrm_mg_road_indiranagar.json") }
    private val via by lazy { res("blr/osrm_via_indiranagar_to_koramangala.json") }
    private val indiranagar by lazy { res("nominatim_indiranagar.json") }
    private val to = Destination("100 Feet Road", "Indiranagar", LatLon(12.9719, 77.6412))
    private val start = GeoFix(12.9756, 77.6066, bearing = 92f, speedMps = 10f)
    private lateinit var prefs: SharedPreferences
    private var now = 1_000_000L
    private var wall = 1_700_000_000_000L
    private val asked = mutableListOf<String>()
    private var places = "[]"
    private var online = true
    private val fixes = MutableStateFlow<GeoFix?>(null)

    /** OSRM answers the direct route for two points and the recorded via route for more; Nominatim answers [places]. */
    private fun answer(url: String): String? = when {
        !online -> null
        url.contains("nominatim") -> places
        url.substringAfter("/driving/").substringBefore('?').count { it == ';' } > 1 -> via
        else -> direct
    }

    @Before fun setUp() {
        prefs = ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("opennav-stops", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
    }

    private fun TestScope.nav(): OpenNav {
        val d = UnconfinedTestDispatcher(testScheduler)
        return OpenNav(OpenRoute(pause = {}) { url -> asked += url; answer(url) }, prefs, fixes,
            kotlinx.coroutines.CoroutineScope(backgroundScope.coroutineContext + d), d, { now }, { wall })
    }

    private fun guiding(n: OpenNav) = n.state.value as NavState.Guiding

    private fun place(name: String, at: LatLon) =
        """{"lat":"${at.lat}","lon":"${at.lon}","category":"amenity","type":"fuel","name":"$name","display_name":"$name, Bengaluru"}"""

    private fun coord(at: LatLon) = String.format(Locale.US, "%.6f,%.6f", at.lon, at.lat)

    /** Guiding to [to], the car a third of the way along. */
    private fun TestScope.underWay(): OpenNav {
        val n = nav()
        fixes.value = start
        n.go(to)
        val pts = guiding(n).route.points
        fixes.value = GeoFix(pts[pts.size / 3].lat, pts[pts.size / 3].lon, speedMps = 10f)
        return n
    }

    @Test fun aKindOfPlaceIsTheOneAheadThatTakesTheCarLeastOffTheRoute() = runTest {
        val n = underWay()
        val pts = guiding(n).route.points
        val behind = pts[pts.size / 6]                                             // right on the route, but already driven past
        val ahead = pts[pts.size * 2 / 3].let { LatLon(it.lat + 0.0003, it.lon) }   // ~30 m off the road ahead
        val far = pts[pts.size * 2 / 3].let { LatLon(it.lat + 0.008, it.lon) }      // ~900 m off it
        places = "[${place("Behind Fuels", behind)},${place("Far Fuels", far)},${place("Ahead Fuels", ahead)}]"
        val leftBefore = guiding(n).progress!!.leftS
        var told: StopNote? = null
        n.stops.add("petrol pump") { told = it }
        val added = told as StopNote.Added
        assertEquals("Ahead Fuels", added.place.name)
        val routeAsk = asked.last()
        assertTrue("one request through the stop: $routeAsk", routeAsk.contains(";${coord(ahead)};"))
        assertEquals(Math.round((1024.4 - leftBefore) / 60).toInt().coerceAtLeast(0), added.addedMin)
        assertEquals(listOf(added.place), n.stops.list.value)
        assertEquals(listOf(added.place), guiding(n).route.stops.map { it.place })
        assertEquals(added, n.stops.note.value)
    }

    @Test fun aNamedStopIsThePlaceNamed() = runTest {
        val n = underWay()
        places = indiranagar
        var told: StopNote? = null
        n.stops.add("Indiranagar") { told = it }
        assertEquals("Indiranagar", (told as StopNote.Added).place.name)
    }

    @Test fun noTripNoStopAndAFourthIsTooMany() = runTest {
        val n = nav()
        var told: StopNote? = null
        n.stops.add("petrol pump") { told = it }
        assertEquals(StopNote.NoTrip, told)
        val m = underWay()
        places = indiranagar
        repeat(3) { m.stops.add("Indiranagar") }
        assertEquals(3, m.stops.list.value.size)
        val before = asked.size
        m.stops.add("Indiranagar") { told = it }
        assertEquals(StopNote.TooMany, told)
        assertEquals("no search, no route asked", before, asked.size)
    }

    /** A place a friend sent while on the way: a stop, with no search; the drive keeps its destination. */
    @Test fun aSentPlaceIsAddedAsItIsAndAFourthIsRefused() = runTest {
        val pin = Destination("Asha's place", "", LatLon(12.9780, 77.6400))
        var told: StopNote? = null
        nav().stops.add(pin) { told = it }
        assertEquals("no drive to add it to", StopNote.NoTrip, told)
        val n = underWay()
        val before = asked.size
        n.stops.add(pin) { told = it }
        assertEquals(pin, (told as StopNote.Added).place)
        assertTrue("no search: ${asked.drop(before)}", asked.drop(before).none { "nominatim" in it } && asked.last().contains(";${coord(pin.at)};"))
        assertEquals(to, guiding(n).route.to)
        repeat(2) { i -> n.stops.add(pin.copy(name = "Stop $i")) {} }
        val three = n.stops.list.value
        n.stops.add(pin.copy(name = "One more")) { told = it }
        assertEquals(StopNote.TooMany, told)
        assertEquals(3, three.size)
        assertEquals(three, n.stops.list.value)
    }

    @Test fun nothingFoundIsSaidAndTheRouteStaysAsItWas() = runTest {
        val n = underWay()
        val route = guiding(n).route
        places = "[]"
        var told: StopNote? = null
        n.stops.add("petrol pump") { told = it }
        assertEquals(StopNote.NotFound("petrol pump"), told)
        assertSame(route, guiding(n).route)
        assertTrue(n.stops.list.value.isEmpty())
    }

    @Test fun aRouteThatDoesNotComeKeepsTheOldOneAndTheStopComesOff() = runTest {
        val n = underWay()
        val route = guiding(n).route
        places = indiranagar
        var answered = 0
        val failing = OpenRoute(pause = {}) { url -> answered++; if (url.contains("nominatim")) places else null }
        n.routes = failing
        var told: StopNote? = null
        n.stops.add("Indiranagar") { told = it }
        assertTrue(told is StopNote.NoRoute)
        assertSame("the old route goes on", route, guiding(n).route)
        assertTrue(n.stops.list.value.isEmpty())
        assertEquals(1, answered)
    }

    @Test fun reachingAStopSaysSoAndGoesOnToTheDestination() = runTest {
        val n = underWay()
        places = indiranagar
        n.stops.add("Indiranagar")
        val r = guiding(n).route
        val at = r.points[r.stops.single().pointIndex]
        fixes.value = GeoFix(at.lat, at.lon, speedMps = 8f)
        assertEquals(StopNote.Reached(r.stops.single().place, to.name), n.stops.note.value)
        assertTrue(n.stops.list.value.isEmpty())
        assertTrue("guiding never stops at a stop", n.state.value is NavState.Guiding)
    }

    @Test fun aRerouteKeepsTheStopsLeft() = runTest {
        val n = underWay()
        places = indiranagar
        n.stops.add("Indiranagar")
        val stop = n.stops.list.value.single()
        now += 10_000
        for (i in 0..2) fixes.value = GeoFix(12.99 + i * 1e-4, 77.60, 0f, 10f)
        assertTrue("the new route still goes through the stop: ${asked.last()}", asked.last().contains(";${coord(stop.at)};"))
        assertEquals(listOf(stop), n.stops.list.value)
    }

    @Test fun aRestartKeepsTheStopsLeftAndRoutesThroughThem() = runTest {
        underWay().also { places = indiranagar; it.stops.add("Indiranagar") }
        val stop = prefs.getString("nav.stops", null)
        assertNotNull(stop)
        fixes.value = null
        val again = nav()
        assertEquals(1, again.stops.list.value.size)
        fixes.value = start
        assertTrue(asked.last().contains(";${coord(again.stops.list.value.single().at)};"))
        assertTrue(again.state.value is NavState.Guiding)
    }

    @Test fun aStopTakenOffRoutesWithoutItAndEndingTheDriveForgetsThem() = runTest {
        val n = underWay()
        places = indiranagar
        n.stops.add("Indiranagar")
        n.stops.remove(0)
        assertTrue(n.stops.list.value.isEmpty())
        assertEquals("straight to the destination again", 0, asked.last().substringAfter("/driving/").substringBefore('?').count { it == ';' } - 1)
        n.stops.add("Indiranagar")
        n.stop()
        assertTrue(n.stops.list.value.isEmpty())
        assertNull(prefs.getString("nav.stops", null))
    }

    /** A stop taken off with no signal: the chip goes, the line still goes through it, and a new line comes by itself with the signal. */
    @Test fun aStopTakenOffWithNoSignalLeavesTheLineUntilTheSignalIsBack() = runTest {
        val n = underWay()
        places = indiranagar
        n.stops.add("Indiranagar")
        val through = guiding(n).route
        assertEquals(1, through.stops.size)
        online = false
        n.stops.remove(0)
        assertTrue(n.stops.list.value.isEmpty())
        assertEquals("the old line goes on, through it", through, guiding(n).route)
        val on = through.points[through.points.size / 4]
        asked.clear()
        fixes.value = GeoFix(on.lat, on.lon, speedMps = 10f)
        online = true
        now += 25_000                                                        // the next try with no signal is due after 20 s
        fixes.value = GeoFix(on.lat + 1e-6, on.lon, speedMps = 10f)
        assertTrue("asked again without the stop: $asked", asked.any { it.contains("/driving/") && it.substringAfter("/driving/").substringBefore('?').count { c -> c == ';' } == 1 })
        assertTrue(guiding(n).route.stops.isEmpty())
    }

    /** The same after a restart on the kept route: the stop taken off is not driven to, once a route can come. */
    @Test fun aRestartOnAKeptLineThroughAStopTakenOffAsksAgain() = runTest {
        val file = java.io.File(ApplicationProvider.getApplicationContext<Context>().filesDir, "stops-kept.json").also { it.delete() }
        val d = UnconfinedTestDispatcher(testScheduler)
        fun make() = OpenNav(OpenRoute(pause = {}) { url -> asked += url; answer(url) }, prefs, fixes,
            kotlinx.coroutines.CoroutineScope(backgroundScope.coroutineContext + d), d, { now }, { wall }, routeFile = file)
        val n = make()
        fixes.value = start
        n.go(to)
        places = indiranagar
        n.stops.add("Indiranagar")
        online = false
        n.stops.remove(0)
        fixes.value = null
        val again = make()
        val kept = guiding(again).route
        assertEquals("the kept line still goes through it", 1, kept.stops.size)
        assertTrue(again.stops.list.value.isEmpty())
        online = true
        asked.clear()
        val on = kept.points[2]
        fixes.value = GeoFix(on.lat, on.lon, speedMps = 10f)
        assertTrue(guiding(again).route.stops.isEmpty())
        file.delete()
    }

    /** The network lost at each step of a trip with a stop in turn: never a crash, never a stop without a route, always a true word. */
    @Test fun theNetworkLostAtEveryStep() = runTest {
        places = indiranagar
        // 1. the search itself
        val n = underWay()
        val route = guiding(n).route
        var told: StopNote? = null
        online = false
        n.stops.add("Indiranagar") { told = it }
        assertEquals("no signal is not \"nothing found\"", StopNote.NotSearched("Indiranagar"), told)
        assertSame(route, guiding(n).route)
        assertTrue(n.stops.list.value.isEmpty())
        // 2. the route through the stop
        n.routes = OpenRoute(pause = {}) { null }
        online = true
        n.stops.add("Indiranagar") { told = it }
        assertTrue(told is StopNote.NoRoute)
        assertSame(route, guiding(n).route)
        assertTrue(n.stops.list.value.isEmpty())
        // 3. a reroute after the stop was added: the stop stays, the old route through it goes on
        n.routes = null
        n.stops.add("Indiranagar") { told = it }
        assertTrue(told is StopNote.Added)
        val through = guiding(n).route
        online = false
        now += 10_000
        for (i in 0..2) fixes.value = GeoFix(12.99 + i * 1e-4, 77.60, 0f, 10f)
        assertSame(through, guiding(n).route)
        assertTrue(guiding(n).offline)
        assertEquals(1, n.stops.list.value.size)
        // 4. a restart with no network: the stop is still there once the network is back
        fixes.value = null
        val again = nav()
        fixes.value = start
        assertEquals(1, again.stops.list.value.size)
        assertFalse(again.state.value is NavState.Guiding)
        online = true
        now += 30_000
        fixes.value = start.copy(lat = start.lat + 1e-5)
        assertTrue(again.state.value is NavState.Guiding)
        assertEquals(1, guiding(again).route.stops.size)
    }

    private fun drives() = asked.count { it.contains("/driving/") }

    /** Every stop reached used to bring a needless new route, "Finding a new route..." and a spoken "New route". */
    @Test fun reachingAStopAsksForNoNewRoute() = runTest {
        val n = underWay()
        places = indiranagar
        n.stops.add("Indiranagar")
        val r = guiding(n).route
        val at = r.points[r.stops.single().pointIndex]
        now += 25_000
        asked.clear()
        fixes.value = GeoFix(at.lat, at.lon, speedMps = 8f)
        assertTrue(n.stops.note.value is StopNote.Reached)
        assertEquals("$asked", 0, drives())
        assertSame(r, guiding(n).route)
        assertFalse(guiding(n).rerouting)
    }

    @Test fun twoStopsAtOnePlaceAreReachedTogether() = runTest {
        val n = underWay()
        val spot = guiding(n).route.let { it.points[it.points.size * 2 / 3] }
        val a = Destination("Pump", "", spot)
        val b = Destination("Cafe", "", spot)
        val old = guiding(n).route
        val route = dev.kuntal.cockpit.data.Route(old.points, old.steps, old.distanceM, old.durationS, to,
            listOf(dev.kuntal.cockpit.data.Stop(a, old.points.size * 2 / 3), dev.kuntal.cockpit.data.Stop(b, old.points.size * 2 / 3)))
        n.stops.restore(listOf(a, b))
        n.routes = dev.kuntal.cockpit.data.RouteSource { _, _, _, _ -> dev.kuntal.cockpit.data.Fetched.Ok(route) }
        n.retry()
        assertSame(route, guiding(n).route)
        now += 25_000
        fixes.value = GeoFix(spot.lat, spot.lon, speedMps = 8f)
        assertTrue(n.stops.list.value.isEmpty())
        assertEquals(StopNote.Reached(b, to.name), n.stops.note.value)
        assertSame("no new route", route, guiding(n).route)
    }

    /** Two stops asked for together, the first crossed off before its route came, and that request then fails: the second is answered. */
    @Test fun aWaitingStopIsAnsweredWhenTheOneAheadIsTakenOffAndTheRouteFails() = runTest {
        val d = UnconfinedTestDispatcher(testScheduler)
        val later = kotlinx.coroutines.test.StandardTestDispatcher(testScheduler)
        var net: String? = direct
        val io = object : kotlinx.coroutines.CoroutineDispatcher() {
            val held = ArrayDeque<Runnable>()
            var hold = false
            override fun dispatch(context: kotlin.coroutines.CoroutineContext, block: Runnable) { if (hold) held += block else later.dispatch(context, block) }
            fun next() = held.removeFirst().run()
        }
        val n = OpenNav(OpenRoute(pause = {}) { url -> if (url.contains("nominatim")) places else net }, prefs, fixes,
            kotlinx.coroutines.CoroutineScope(backgroundScope.coroutineContext + d), io, { now }, { wall })
        fixes.value = start
        n.go(to)
        testScheduler.runCurrent()
        places = indiranagar
        io.hold = true
        val told = mutableListOf<StopNote>()
        n.stops.add("Indiranagar") { told += it }
        io.next(); testScheduler.runCurrent()                                      // found: its route is on its way
        n.stops.add("Indiranagar") { told += it }
        io.held.removeLast().run(); testScheduler.runCurrent()                     // found too: it waits its turn
        assertEquals(1, n.stops.list.value.size)
        net = null                                                                 // the signal goes
        n.stops.remove(0)
        assertTrue(told.single() is StopNote.Removed)
        io.hold = false
        while (io.held.isNotEmpty()) { io.next(); testScheduler.runCurrent() }
        assertEquals(2, told.size)
        assertTrue("${told.last()}", told.last() is StopNote.NoRoute)
        net = via
        n.stops.add("Indiranagar") { told += it }
        testScheduler.runCurrent()
        assertTrue("${told.last()}", told.last() is StopNote.Added)
    }
}
