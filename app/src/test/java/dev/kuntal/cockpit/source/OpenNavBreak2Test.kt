package dev.kuntal.cockpit.source

import android.content.Context
import android.content.SharedPreferences
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.kuntal.cockpit.data.Destination
import dev.kuntal.cockpit.data.GeoFix
import dev.kuntal.cockpit.data.LatLon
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

/** Round 2 QA breaks for the navigator: a spoken destination racing Stop, and the GPS hold that follows the drive. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [30])
class OpenNavBreak2Test {
    private fun res(name: String) = requireNotNull(javaClass.classLoader!!.getResource("maps/$name")).readText()
    private val osrm by lazy { res("osrm_mg_road_indiranagar.json") }
    private val places by lazy { res("nominatim_indiranagar.json") }
    private val to = Destination("100 Feet Road", "Indiranagar", LatLon(12.9719, 77.6412))
    private val start = GeoFix(12.9756, 77.6066, bearing = 92f, speedMps = 10f)
    private lateinit var prefs: SharedPreferences
    private var now = 1_000_000L
    private val wall = 1_700_000_000_000L
    private val gps = mutableListOf<Boolean>()
    private val fixes = MutableStateFlow<GeoFix?>(null)

    @Before fun setUp() {
        prefs = ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("opennav-break2", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
    }

    private fun TestScope.nav(slowIo: Boolean = false): OpenNav {
        val main = UnconfinedTestDispatcher(testScheduler)
        val io = if (slowIo) StandardTestDispatcher(testScheduler) else main
        val client = OpenRoute { url -> if (url.contains("nominatim")) places else osrm }
        return OpenNav(client, prefs, fixes, CoroutineScope(backgroundScope.coroutineContext + main), io, { now }, { wall }, gps = { gps += it })
    }

    /** "Navigate to Indiranagar", then Stop (or Cancel) while the place is still being looked up: the answer must not start a drive. */
    @Test fun navigateToThenStopBeforeTheAnswerStaysStopped() = runTest {
        val n = nav(slowIo = true)
        fixes.value = start
        n.navigateTo("Indiranagar")
        n.stop()
        repeat(3) { testScheduler.runCurrent() }
        assertEquals(NavState.Idle, n.state.value)
        assertFalse(prefs.contains("nav.to"))
    }

    /** The same name said twice while a route is on its way: the newest clear answer wins and drives there. */
    @Test fun navigateToDuringAPendingRouteDrivesToTheNewPlace() = runTest {
        val n = nav(slowIo = true)
        fixes.value = start
        n.go(to)
        n.navigateTo("Indiranagar")
        repeat(3) { testScheduler.runCurrent() }
        val g = n.state.value as? NavState.Guiding
        assertEquals("state ${n.state.value} search ${n.search.value}", "Indiranagar", g?.route?.to?.name)
    }

    /**
     * A spoken name with several matches drives to the best one: a destination said while driving must not wait for a tap (it used
     * to only list them, and with the map off screen nothing at all seemed to happen after Meg said she was starting navigation).
     */
    @Test fun navigateToWithSeveralMatchesDrivesToTheBestOne() = runTest {
        val n = nav()
        fixes.value = start
        n.navigateTo("indira")
        assertEquals("Indiranagar", (n.state.value as? NavState.Guiding)?.route?.to?.name)
    }

    /** The GPS is held from the start of a drive to its end, and let go once an arrival has been shown. */
    @Test fun theGpsIsHeldExactlyWhileADriveIsOn() = runTest {
        val n = nav()
        assertEquals(listOf(false), gps)
        fixes.value = start
        n.go(to)
        assertEquals(listOf(false, true), gps)
        n.stop()
        assertEquals(listOf(false, true, false), gps)
    }

    /** A navigator closed in the middle of a drive (replaced by a new one) must not leave the GPS held for ever. */
    @Test fun closingInTheMiddleOfADriveLetsTheGpsGo() = runTest {
        val n = nav()
        fixes.value = start
        n.go(to)
        assertEquals(true, gps.last())
        n.close()
        assertEquals(false, gps.last())
    }
}
