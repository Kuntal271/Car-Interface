package dev.kuntal.cockpit.source

import android.content.Context
import android.content.SharedPreferences
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.kuntal.cockpit.data.ArrivalTime
import dev.kuntal.cockpit.data.Destination
import dev.kuntal.cockpit.data.GeoFix
import dev.kuntal.cockpit.data.GuidedTrip
import dev.kuntal.cockpit.data.LatLon
import dev.kuntal.cockpit.data.NavPrompts
import dev.kuntal.cockpit.data.NavState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Team home's two seams: every arrival time shown or said goes through one [ArrivalTime], and each guided trip that arrives is told
 * once as a [GuidedTrip] (router seconds, real seconds, start, and the flags that spoil the comparison). Recorded OSRM answers.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [30])
class TripSeamsTest {
    private fun res(name: String) = requireNotNull(javaClass.classLoader!!.getResource("maps/$name")).readText()
    private val osrm by lazy { res("osrm_mg_road_indiranagar.json") }
    private val to = Destination("100 Feet Road", "Indiranagar", LatLon(12.9719, 77.6412))
    private val start = GeoFix(12.9756, 77.6066, bearing = 92f, speedMps = 10f)
    private val there = GeoFix(12.97192, 77.64118)
    private lateinit var prefs: SharedPreferences
    private var now = 1_000_000L
    private var wall = 1_700_000_000_000L
    private val asked = mutableListOf<String>()
    private val fixes = MutableStateFlow<GeoFix?>(null)

    @Before fun setUp() {
        prefs = ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("opennav-seams", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
    }

    private fun TestScope.nav(): OpenNav {
        val d = UnconfinedTestDispatcher(testScheduler)
        return OpenNav(OpenRoute(pause = {}) { url -> asked += url; osrm }, prefs, fixes,
            kotlinx.coroutines.CoroutineScope(backgroundScope.coroutineContext + d), d, { now }, { wall })
    }

    private fun TestScope.trips(n: OpenNav): List<GuidedTrip> = mutableListOf<GuidedTrip>().also { got ->
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { n.finished.toList(got) }
    }

    @Test fun anArrivedTripIsToldOnceWithTheRoutersSecondsAndTheRealOnes() = runTest {
        val n = nav()
        val got = trips(n)
        fixes.value = start
        val startWall = wall
        n.go(to)
        val routerS = (n.state.value as NavState.Guiding).route.durationS
        now += 900_000
        wall += 900_000
        fixes.value = there
        assertEquals(NavState.Arrived(to), n.state.value)
        assertEquals(listOf(GuidedTrip(routerS, 900.0, startWall, rerouted = false, stoppedLong = false, simulated = false)), got)
        fixes.value = there.copy(lat = there.lat + 1e-6)
        assertEquals("told once", 1, got.size)
    }

    @Test fun aNewRouteOnTheWayMarksTheTripRerouted() = runTest {
        val n = nav()
        val got = trips(n)
        fixes.value = start
        n.go(to)
        now += 10_000
        n.retry()                                                   // a reroute while guiding (as a stop added or taken off does)
        assertEquals(2, asked.size)
        fixes.value = there
        assertTrue(got.single().rerouted)
    }

    @Test fun standingFiveMinutesAtOnceIsALongStopAndAMockFixASimulatedTrip() = runTest {
        val n = nav()
        val got = trips(n)
        fixes.value = start
        n.go(to)
        repeat(6) { now += 60_000; fixes.value = start.copy(speedMps = 0f, lat = start.lat + it * 1e-7) }
        fixes.value = start.copy(mock = true)
        fixes.value = there
        val t = got.single()
        assertTrue(t.stoppedLong)
        assertTrue(t.simulated)
        assertFalse(t.rerouted)
    }

    @Test fun aRedLightIsNoLongStop() = runTest {
        val n = nav()
        val got = trips(n)
        fixes.value = start
        n.go(to)
        repeat(4) { now += 60_000; fixes.value = start.copy(speedMps = 0f, lat = start.lat + it * 1e-7) }
        now += 1_000
        fixes.value = start.copy(lat = start.lat + 1e-5)              // moving again after four minutes
        repeat(4) { now += 60_000; fixes.value = start.copy(speedMps = 0f, lat = start.lat + it * 1e-7) }
        fixes.value = there
        assertFalse(got.single().stoppedLong)
    }

    @Test fun aDriveEndedWithoutArrivingTellsNothingAndTheNextTripStartsClean() = runTest {
        val n = nav()
        val got = trips(n)
        fixes.value = start
        n.go(to)
        n.retry()
        n.stop()
        assertTrue(got.isEmpty())
        n.go(to)
        fixes.value = there
        assertFalse("the ended drive's reroute is not this trip's", got.single().rerouted)
    }

    @Test fun aTripResumedAfterARestartIsMarkedLikeAReroute() = runTest {
        nav().let { fixes.value = start; it.go(to) }
        fixes.value = null
        val n = nav()
        val got = trips(n)
        fixes.value = start
        assertTrue(n.state.value is NavState.Guiding)
        fixes.value = there
        assertTrue(got.single().rerouted)
    }

    @Test fun theTimeShownAndSaidGoThroughTheNavigatorsArrivalTime() = runTest {
        val n = nav()
        fixes.value = start
        n.go(to)
        val g = n.state.value as NavState.Guiding
        assertEquals(ArrivalTime.ROUTER, n.arrival)
        val plain = guideOf(g)!!.eta!!
        val later = ArrivalTime { s, nowMs -> assertEquals(wall, nowMs); s + 3_600 }
        val learned = guideOf(g, later, wall)!!.eta!!
        assertTrue("$plain -> $learned", learned.startsWith("1 h"))
        val p = NavPrompts().also { it.arrival = { s -> later.shown(s, wall) } }
        val said = p.on(g.copy(progress = null), 10.0, miles = false)!!
        assertTrue(said, said.contains("hour"))
        assertFalse(NavPrompts().on(g.copy(progress = null), 10.0, miles = false)!!.contains("hour"))
    }
}
