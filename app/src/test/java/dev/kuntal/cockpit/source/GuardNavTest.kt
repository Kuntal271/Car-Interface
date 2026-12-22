package dev.kuntal.cockpit.source

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.kuntal.cockpit.data.Destination
import dev.kuntal.cockpit.data.GeoFix
import dev.kuntal.cockpit.data.LatLon
import dev.kuntal.cockpit.data.NavState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The guard's finding G-13 (docs/teams/findings/guard.md): a drive nobody ends holds the GPS for as long as the process lives. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [30])
class GuardNavTest {
    private val osrm by lazy { requireNotNull(javaClass.classLoader!!.getResource("maps/osrm_mg_road_indiranagar.json")).readText() }
    private val to = Destination("100 Feet Road", "Indiranagar", LatLon(12.9719, 77.6412))
    private val start = GeoFix(12.9756, 77.6066, bearing = 92f, speedMps = 0f)
    private val fixes = MutableStateFlow<GeoFix?>(null)
    private var now = 1_000_000L
    private var gps = false
    private var asked = 0
    private var answer: String? = null

    private fun TestScope.nav(): OpenNav {
        val d = UnconfinedTestDispatcher(testScheduler)
        val p = ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("guard-nav", Context.MODE_PRIVATE)
        p.edit().clear().commit()
        return OpenNav(
            OpenRoute(pause = { }) { asked++; answer }, p, fixes, CoroutineScope(backgroundScope.coroutineContext + d), d, { now }, { 1_700_000_000_000L },
            gps = { gps = it },
        )
    }

    /** A fix a second, as LocationFeed gives them, the car parked. */
    private fun parked(hours: Int) = repeat(hours * 3600) { i -> now += 1_000; fixes.value = start.copy(lat = start.lat + (i % 2) * 1e-7) }

    @Test fun `a car parked for six hours short of its destination lets the GPS rest`() = runTest {
        answer = osrm
        val n = nav()
        fixes.value = start
        n.go(to)
        parked(6)
        println("guard: after 6 h parked on the route: gps=$gps state=${n.state.value::class.simpleName} requests=$asked")
        assertFalse(gps)
    }

    @Test fun `a route that failed for want of internet lets the GPS rest`() = runTest {
        val n = nav()
        fixes.value = start
        n.go(to)
        parked(6)
        println("guard: after 6 h with no internet: gps=$gps state=${(n.state.value as? NavState.Failed)?.why} requests=$asked")
        assertFalse(gps)
    }

    @Test fun `a place with no road to it lets the GPS rest`() = runTest {
        answer = """{"code":"NoRoute"}"""
        val n = nav()
        fixes.value = start
        n.go(to)
        parked(6)
        println("guard: after 6 h with no route: gps=$gps state=${(n.state.value as? NavState.Failed)?.why} requests=$asked")
        assertFalse(gps)
    }
}
