package dev.kuntal.cockpit.source

import android.content.Context
import android.content.SharedPreferences
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.kuntal.cockpit.data.Destination
import dev.kuntal.cockpit.data.GeoFix
import dev.kuntal.cockpit.data.LatLon
import dev.kuntal.cockpit.data.NavState
import dev.kuntal.cockpit.data.NetFail
import dev.kuntal.cockpit.data.StopNote
import dev.kuntal.cockpit.data.Turn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File

/**
 * The navigation after a gap: an old position, a night asleep, a clock set late, a server that was down, a tunnel. What it does then
 * is the drive now, never the one before.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [30])
class NavRecoveryTest {
    private fun res(name: String) = requireNotNull(javaClass.classLoader!!.getResource("maps/$name")).readText()
    private val osrm by lazy { res("osrm_mg_road_indiranagar.json") }
    private val pump = """[{"lat":"12.99","lon":"77.70","type":"fuel","name":"Shell"}]"""
    private val to = Destination("100 Feet Road", "Indiranagar", LatLon(12.9719, 77.6412))
    private val start = GeoFix(12.9756, 77.6066, bearing = 92f, speedMps = 10f)
    private var now = 100 * 60 * 60_000L
    private var wall = 1_766_400_000_000L
    private val asked = mutableListOf<String>()
    private var answer: (String) -> String? = { url -> if (url.contains("nominatim")) pump else osrm }
    private val fixes = MutableStateFlow<GeoFix?>(null)
    private val back = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    private var known: LatLon? = null
    private var searchGps = false
    private lateinit var prefs: SharedPreferences
    private lateinit var file: File

    @Before fun setUp() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        prefs = ctx.getSharedPreferences("opennav-recovery", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        file = File(ctx.filesDir, "nav-recovery.json").also { it.delete() }
    }

    private fun TestScope.nav(): OpenNav {
        val d = UnconfinedTestDispatcher(testScheduler)
        return OpenNav(OpenRoute(pause = {}) { url -> asked += url; answer(url) }, prefs, fixes, CoroutineScope(backgroundScope.coroutineContext + Job(backgroundScope.coroutineContext[Job]) + d), d,
            { now }, { wall }, routeFile = file, networkBack = back, searchGps = { searchGps = it }, lastKnown = { known })
    }

    private fun drives() = asked.count { it.contains("/driving/") }

    // ---- an old position ----

    /** Meg's first search of a long drive: the feed hands over the fix from where the drive began, 40 minutes ago. */
    @Test fun aSearchWaitsForAFreshFixWhenTheLastOneIsOld() = runTest {
        fixes.value = start.copy(atMs = now - 40 * 60_000L)
        known = start.at
        val n = nav()
        n.find("nearest petrol pump")
        assertTrue("searched around the old place: $asked", asked.isEmpty())
        assertTrue("the GPS is woken for it", searchGps)
        assertTrue(n.search.value.busy)
        now += 2_000
        fixes.value = GeoFix(13.20, 77.70, 0f, 20f, atMs = now)
        assertTrue("around where the car is now: ${asked.first()}", asked.first().contains("&viewbox=77.67,13.2"))
        assertTrue("and rests again", !searchGps)
    }

    @Test fun aSpokenDestinationWaitsTooAndWithNoFixGoesByTheOldPlace() = runTest {
        fixes.value = start.copy(atMs = now - 40 * 60_000L)
        known = start.at
        val n = nav()
        val routed = mutableListOf<Boolean>()
        n.navigateTo("petrol pump", routed = { routed += it })
        assertTrue(asked.isEmpty() && searchGps)
        testScheduler.advanceTimeBy(FreshFix.WAIT_MS + 1)                          // a garage: none comes
        assertEquals(listOf(true), routed)
        assertTrue("Meg answers within 8 s, all of it", FreshFix.WAIT_MS <= 4_000)
        assertTrue(!searchGps)
    }

    @Test fun endWhileWaitingForTheFixStartsNoDrive() = runTest {
        fixes.value = start.copy(atMs = now - 40 * 60_000L)
        known = start.at
        val n = nav()
        n.navigateTo("petrol pump")
        n.stop()
        fixes.value = start.copy(atMs = now)
        testScheduler.advanceTimeBy(10_000)
        assertEquals(NavState.Idle, n.state.value)
        assertTrue("$asked", asked.isEmpty() && !searchGps)
    }

    /** "Take me home" 60 km into a drive: nothing is searched, so the route itself waits for where the car is now. */
    @Test fun aRouteToASavedPlaceWaitsForAFreshFixToo() = runTest {
        fixes.value = start.copy(atMs = now - 60 * 60_000L)
        known = start.at
        val n = nav()
        n.save(dev.kuntal.cockpit.data.SavedKind.Home, to)
        val routed = mutableListOf<Boolean>()
        n.navigateTo("home", routed = { routed += it })
        assertTrue("asked from where the drive began: $asked", asked.isEmpty())
        assertEquals(NavState.Planning(to, waitingForGps = true), n.state.value)
        fixes.value = start.copy(lat = 12.9757, atMs = now - 30 * 60_000L)          // the GPS starts with an older one it remembers
        assertTrue("that is no better: $asked", asked.isEmpty())
        now += 2_000
        fixes.value = GeoFix(13.20, 77.70, 0f, 20f, atMs = now)
        assertTrue("from where the car is now: $asked", asked.single().contains("/77.700000,13.200000;"))
        assertEquals(listOf(true), routed)
        testScheduler.advanceTimeBy(FreshFix.WAIT_MS * 2)
        assertEquals("asked once", 1, drives())
    }

    @Test fun withNoFreshFixTheRouteStartsFromTheOldPlaceAfterTheWait() = runTest {
        fixes.value = start.copy(atMs = now - 60 * 60_000L)
        known = start.at
        val n = nav()
        n.go(to)
        assertTrue(asked.isEmpty())
        testScheduler.advanceTimeBy(FreshFix.WAIT_MS + 1)
        assertTrue(n.state.value is NavState.Guiding)
    }

    @Test fun aNewerPlaceKnownToThePhoneIsRoutedFromAtOnce() = runTest {
        fixes.value = start.copy(atMs = now - 60 * 60_000L)
        known = LatLon(12.98, 77.61)
        val n = nav()
        n.go(to)
        assertTrue("$asked", asked.single().contains("/77.610000,12.980000;"))
    }

    @Test fun endWhileTheRouteWaitsForTheFixAsksNothing() = runTest {
        fixes.value = start.copy(atMs = now - 60 * 60_000L)
        known = start.at
        val n = nav()
        n.go(to)
        n.stop()
        testScheduler.advanceTimeBy(10_000)
        fixes.value = start.copy(atMs = now)
        assertEquals(NavState.Idle, n.state.value)
        assertTrue("$asked", asked.isEmpty())
    }

    @Test fun aNewerSearchKeepsTheGpsTheFirstOneWoke() = runTest {
        fixes.value = start.copy(atMs = now - 40 * 60_000L)
        known = start.at
        val n = nav()
        n.find("petrol pump")
        n.find("atm")
        assertTrue("let go by the search it replaced", searchGps)
    }

    // ---- a night asleep ----

    /** Parked a street short without End; the unit slept, so no timer ran, and wakes in the morning. */
    @Test fun lastNightsDriveIsOverWhenTheUnitWakes() = runTest {
        val n = nav()
        fixes.value = start
        n.go(to)
        now += 10 * 60 * 60_000L                                                    // the clock goes on, the timers do not
        asked.clear()
        fixes.value = start.copy(lat = 12.99)
        assertEquals(NavState.Idle, n.state.value)
        assertTrue("$asked", asked.isEmpty())
    }

    @Test fun theNetworkWakingFirstAsksForNothingEither() = runTest {
        answer = { null }
        val n = nav()
        fixes.value = start
        n.go(to)
        now += 10 * 60 * 60_000L
        asked.clear()
        back.tryEmit(Unit)
        assertEquals(NavState.Idle, n.state.value)
        assertTrue("$asked", asked.isEmpty())
    }

    @Test fun halfAnHourAsleepAtLunchStillGuides() = runTest {
        val n = nav()
        fixes.value = start
        n.go(to)
        now += 30 * 60_000L
        fixes.value = start.copy(lat = 12.97561)
        assertTrue(n.state.value is NavState.Guiding)
    }

    // ---- a clock set late ----

    @Test fun aDriveKeptBeforeTheClockWasSetGoesOnOnceItIs() = runTest {
        val set = wall
        nav().let { fixes.value = start; it.go(to); it.close() }
        fixes.value = null
        wall = 0L                                                                   // the unit wakes in 1970
        val n = nav()
        assertEquals(NavState.Idle, n.state.value)
        wall = set + 10 * 60_000L
        asked.clear()
        n.retry()
        assertEquals("on the kept route", to, (n.state.value as NavState.Guiding).route.to)
        assertTrue("with nothing asked: $asked", asked.isEmpty())
    }

    @Test fun aDriveUnderWayIsNotReplacedByTheKeptOne() = runTest {
        nav().let { fixes.value = start; it.go(to); it.close() }
        val n = nav()
        val other = Destination("Toit", "", LatLon(12.98, 77.64))
        n.go(other)
        n.retry()
        assertEquals(other, (n.state.value as NavState.Guiding).route.to)
    }

    // ---- a server that was down ----

    @Test fun aFirstRouteTheServerFailedIsAskedAgainAtGrowingGaps() = runTest {
        answer = { throw OpenRoute.ServerError(429) }
        val n = nav()
        fixes.value = start
        n.go(to)
        assertEquals(NavState.Failed(to, NetFail.Server), n.state.value)
        fun tick(ms: Long) { now += ms; fixes.value = start.copy(lat = start.lat + (now % 7) * 1e-6) }
        tick(10_000)
        assertEquals("not at once", 1, drives())
        tick(11_000)
        assertEquals(2, drives())
        tick(21_000)
        assertEquals("the gap grows", 2, drives())
        answer = { osrm }
        tick(20_000)
        assertTrue(n.state.value is NavState.Guiding)
    }

    @Test fun noRoadThereIsNotAskedAgain() = runTest {
        answer = { """{"code":"NoRoute"}""" }
        val n = nav()
        fixes.value = start
        n.go(to)
        repeat(20) { now += 60_000; fixes.value = start.copy(lat = start.lat + it * 1e-6) }
        assertEquals(1, drives())
        assertEquals(NavState.Failed(to, NetFail.NotFound), n.state.value)
    }

    // ---- the trip's start ----

    @Test fun theTripSaysWhenItBegan() = runTest {
        val n = nav()
        assertNull(n.startedMs)
        fixes.value = start
        n.go(to)
        val began = wall
        wall += 20 * 60_000L
        n.retry()
        assertEquals("a new route on the way is the same trip", began, n.startedMs)
        n.stop()
        assertNull(n.startedMs)
    }

    // ---- a tunnel ----

    /** Out of a tunnel just before a U-turn, the GPS a few metres off towards the other side: the stop past the U-turn is still to come. */
    @Test fun aStopPastAUTurnIsNotReachedFromTheOtherSideOfTheRoad() = runTest {
        val petrol = res("blr/osrm_petrol.json")
        answer = { url -> if (url.contains("nominatim")) pump else petrol }
        val stop = Destination("Shell", "", LatLon(12.99, 77.70))
        val r0 = OpenRoute.parseRoute(petrol, to)!!
        val u = r0.steps.first { it.turn == Turn.UTurn }.pointIndex
        val after = r0.along.indices.first { r0.along[it] > r0.along[u] + 20 }
        // the recorded line, with the stop pinned just after its U-turn
        val route = dev.kuntal.cockpit.data.Route(r0.points, r0.steps, r0.distanceM, r0.durationS, to, listOf(dev.kuntal.cockpit.data.Stop(stop, after)))
        val n = nav()
        n.routes = dev.kuntal.cockpit.data.RouteSource { _, _, _, _ -> dev.kuntal.cockpit.data.Fetched.Ok(route) }
        fixes.value = GeoFix(route.points[0].lat, route.points[0].lon)
        n.go(to)
        n.stops.restore(listOf(stop))
        val i = route.along.indices.last { route.along[it] < route.along[u] - 100 }
        val car = route.points[i]
        val h = dev.kuntal.cockpit.data.MapMath.bearingDeg(route.points[i], route.points[i + 1]).toFloat()
        // the point of the line past the U-turn nearest to the car: there the noise puts it
        val across = (after until route.points.size).minBy { dev.kuntal.cockpit.data.MapMath.distanceM(route.points[it], car) }.let { route.points[it] }
        fixes.value = GeoFix(car.lat + (across.lat - car.lat) * 0.8, car.lon + (across.lon - car.lon) * 0.8, h, 15f)
        assertEquals("still to come", listOf(stop), n.stops.list.value)
        assertTrue("${n.stops.note.value}", n.stops.note.value !is StopNote.Reached)
        assertTrue("short of the U-turn", (n.state.value as NavState.Guiding).progress!!.alongM < route.along[u])
    }
}
