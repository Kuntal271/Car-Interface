package dev.kuntal.cockpit.source

import android.content.Context
import android.content.SharedPreferences
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.kuntal.cockpit.data.Destination
import dev.kuntal.cockpit.data.GeoFix
import dev.kuntal.cockpit.data.LatLon
import dev.kuntal.cockpit.data.MapMath
import dev.kuntal.cockpit.data.NavState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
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
import kotlin.random.Random

/** QA breaks for the navigator: late answers, storms of taps and fixes, corrupt saved state, and a car going the wrong way. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [30])
class OpenNavBreakTest {
    private fun res(name: String) = requireNotNull(javaClass.classLoader!!.getResource("maps/$name")).readText()
    private val osrm by lazy { res("osrm_mg_road_indiranagar.json") }
    private val places by lazy { res("nominatim_indiranagar.json") }
    private val to = Destination("100 Feet Road", "Indiranagar", LatLon(12.9719, 77.6412))
    private val other = Destination("Home", "HSR Layout", LatLon(12.91, 77.64))
    private val start = GeoFix(12.9756, 77.6066, bearing = 92f, speedMps = 10f)
    private lateinit var prefs: SharedPreferences
    private var now = 1_000_000L
    private val wall = 1_700_000_000_000L
    private val asked = mutableListOf<String>()
    private var answer: (String) -> String? = { url -> if (url.contains("nominatim")) places else osrm }
    private val fixes = MutableStateFlow<GeoFix?>(null)

    @Before fun setUp() {
        prefs = ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("opennav-break", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
    }

    /** [slowIo]: the router's answers wait until the test lets the scheduler run, so the driver can act while one is on its way. */
    private fun TestScope.nav(slowIo: Boolean = false): OpenNav {
        val main = UnconfinedTestDispatcher(testScheduler)
        val io = if (slowIo) StandardTestDispatcher(testScheduler) else main
        return OpenNav(OpenRoute { url -> asked += url; answer(url) }, prefs, fixes, CoroutineScope(backgroundScope.coroutineContext + main), io, { now }, { wall })
    }

    @Test fun stopWhileARouteIsOnItsWayStaysStopped() = runTest {
        val n = nav(slowIo = true)
        fixes.value = start
        n.go(to)
        assertEquals(NavState.Planning(to), n.state.value)
        n.stop()
        testScheduler.runCurrent()
        assertEquals(NavState.Idle, n.state.value)
        assertFalse(prefs.contains("nav.to"))
    }

    @Test fun aLateAnswerForTheOldPlaceDoesNotReplaceTheNewOne() = runTest {
        val n = nav(slowIo = true)
        fixes.value = start
        n.go(to)
        n.go(other)
        testScheduler.runCurrent()
        val g = n.state.value as NavState.Guiding
        assertEquals(other, g.route.to)
    }

    @Test fun stopDuringAReroutePendingStaysStopped() = runTest {
        val n = nav(slowIo = true)
        fixes.value = start
        n.go(to)
        testScheduler.runCurrent()
        now += 10_000
        for (i in 0..2) fixes.value = GeoFix(12.99 + i * 1e-4, 77.60, 0f, 10f)
        assertTrue((n.state.value as NavState.Guiding).rerouting)
        n.stop()
        testScheduler.runCurrent()
        assertEquals(NavState.Idle, n.state.value)
    }

    @Test fun savedValuesOfTheWrongTypeDoNotCrashTheStart() = runTest {
        // An older build (or a bad restore) left the same keys holding other types: the navigator must still start, empty.
        prefs.edit().putInt("nav.recents", 3).putString("nav.to.at", "yesterday").putString("nav.to", "Home\t\t12.9\t77.6").commit()
        val n = nav()
        assertEquals(emptyList<Destination>(), n.recents.value)
        assertEquals(NavState.Idle, n.state.value)
        prefs.edit().clear().putLong("nav.to", 5L).commit()
        assertEquals(NavState.Idle, nav().state.value)
        n.go(to)                                                                  // and the store is usable again
        assertEquals(listOf(to), nav().recents.value)
    }

    @Test fun drivingTheRouteBackwardsAsksForANewRoute() = runTest {
        val n = nav()
        fixes.value = start
        n.go(to)
        val pts = (n.state.value as NavState.Guiding).route.points
        assertEquals(1, asked.size)
        now += 10_000
        // From 2 km along, the car drives back towards the start, on the line, facing the wrong way.
        val from = pts.indices.first { MapMath.distanceM(pts[0], pts[it]) > 2_000 }
        for (k in from downTo from - 6) {
            val heading = MapMath.bearingDeg(pts[k], pts[k - 1]).toFloat()
            fixes.value = GeoFix(pts[k].lat, pts[k].lon, heading, 10f)
        }
        assertEquals("a car driving against the route gets a route the right way", 2, asked.size)
    }

    @Test fun stoppedInTrafficFacingAnyWayIsNotAWrongWay() = runTest {
        val n = nav()
        fixes.value = start
        n.go(to)
        now += 10_000
        val p = (n.state.value as NavState.Guiding).route.points[3]
        for (i in 0..10) fixes.value = GeoFix(p.lat, p.lon + i * 1e-7, bearing = (i * 97 % 360).toFloat(), speedMps = 0.5f)
        assertEquals(1, asked.size)
    }

    @Test fun aStormOfTapsAndFixesKeepsTheStateConsistent() = runTest {
        val n = nav(slowIo = true)
        val rnd = Random(7)
        val pts = listOf(start, GeoFix(12.99, 77.60, 0f, 10f), GeoFix(12.97192, 77.64118), GeoFix(Double.NaN, 1.0), GeoFix(91.0, 0.0))
        repeat(3_000) { i ->
            when (rnd.nextInt(9)) {
                0 -> n.go(if (rnd.nextBoolean()) to else other)
                1 -> { n.stop(); assertEquals(NavState.Idle, n.state.value); assertFalse(prefs.contains("nav.to")) }
                2 -> n.retry()
                3 -> n.find(listOf("Indiranagar", "", "इंदिरानगर", "🍺".repeat(300)).random(rnd))
                4 -> n.clearSearch()
                5 -> fixes.value = pts.random(rnd).let { it.copy(lat = it.lat + rnd.nextDouble(-1e-4, 1e-4)) }
                6 -> fixes.value = null
                7 -> testScheduler.runCurrent()
                else -> { now += rnd.nextLong(0, 30_000); answer = listOf<(String) -> String?>({ osrm }, { null }, { "[[[" }, { u -> if (u.contains("nominatim")) places else osrm }).random(rnd) }
            }
            val s = n.state.value
            if (s is NavState.Guiding) assertTrue("step $i: guiding with a broken route", s.route.points.size >= 2)
            // a drive that is going on is saved for a restart; one that ended is not
            val saved = prefs.contains("nav.to")
            if (s == NavState.Idle || s is NavState.Arrived) assertFalse("step $i: $s still saved", saved)
        }
        testScheduler.runCurrent()
    }
}
