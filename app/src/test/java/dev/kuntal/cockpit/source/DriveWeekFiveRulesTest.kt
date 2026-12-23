package dev.kuntal.cockpit.source

import android.content.Context
import android.content.SharedPreferences
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.kuntal.cockpit.daily.FakeRoads
import dev.kuntal.cockpit.data.Destination
import dev.kuntal.cockpit.data.GeoFix
import dev.kuntal.cockpit.data.LatLon
import dev.kuntal.cockpit.data.NavPrompts
import dev.kuntal.cockpit.data.NavState
import dev.kuntal.cockpit.data.StopNote
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File

/**
 * The owner's week, round five, the rules (docs/teams/findings/drive.md): stops where there is no signal, over a restart on the kept
 * route, and what is said on the way to one. The screens and Meg are in daily/DriveWeekFiveTest.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [30])
class DriveWeekFiveRulesTest {
    private val toit = Destination("Toit Brewpub", "Indiranagar", LatLon(12.9756, 77.6406))
    private val airport = Destination("Airport", "Devanahalli", LatLon(12.9900, 77.6066))
    private val pump = Destination("HP Petrol", "MG Road, Bengaluru", LatLon(12.9756, 77.6186))
    private val roads = FakeRoads(listOf(pump))
    private val fixes = MutableStateFlow<GeoFix?>(null)
    private lateinit var prefs: SharedPreferences
    private lateinit var file: File
    private var now = 1_000_000L
    private var wall = 1_766_400_000_000L
    private var lon = 77.6066

    @Before fun setUp() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        prefs = ctx.getSharedPreferences("opennav-week5", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        file = File(ctx.filesDir, "nav-route-week5.json").also { it.delete() }
    }

    private fun TestScope.nav(): OpenNav {
        val d = UnconfinedTestDispatcher(testScheduler)
        return OpenNav(OpenRoute(pause = {}, get = roads::get), prefs, fixes,
            CoroutineScope(backgroundScope.coroutineContext + Job(backgroundScope.coroutineContext[Job]) + d), d, { now }, { wall }, routeFile = file)
    }

    /** One second on, [metres] further east along MG Road. */
    private fun TestScope.on(metres: Double, seconds: Int = 1) = repeat(seconds) {
        now += 1_000; wall += 1_000; lon += metres / 108_500.0
        fixes.value = GeoFix(12.9756, lon, bearing = 90f, speedMps = metres.toFloat())
        runCurrent()
    }

    private fun TestScope.guiding(): OpenNav = nav().also { n ->
        on(1.0); n.go(toit); runCurrent()
        assertTrue("${n.state.value}", n.state.value is NavState.Guiding)
    }
    private fun TestScope.withPump(): OpenNav = guiding().also { n ->
        n.stops.add("petrol pump") { }; runCurrent()
        assertEquals(listOf(pump.name), route(n).stops.map { it.place.name })
    }
    private fun route(n: OpenNav) = (n.state.value as NavState.Guiding).route

    /** The cross is tapped in a dead zone; two minutes later there is signal, and the pump is still ahead. */
    @Test fun aStopTakenOffWithNoSignalIsOffTheRouteOnceThereIsOne() = runTest {
        val n = withPump()
        roads.online = false
        n.stops.remove(0); runCurrent()
        on(1.0, 20)
        roads.online = true
        on(2.0, 120)
        assertEquals("the chip is gone", emptyList<Destination>(), n.stops.list.value)
        assertEquals("still guided through the stop taken off", emptyList<String>(), route(n).stops.map { it.place.name })
    }

    /** The same, with the engine off and on in between: the kept route is the one through the pump. */
    @Test fun aStopTakenOffWithNoSignalStaysOffAfterARestartWithSignal() = runTest {
        val n = withPump()
        roads.online = false
        n.stops.remove(0); runCurrent()
        n.close(); fixes.value = null
        roads.online = true
        val again = nav()
        on(2.0, 60)
        assertEquals("still guided through the stop taken off", emptyList<String>(), route(again).stops.map { it.place.name })
    }

    /** The power goes while the route through the pump is on its way. The chip is there again; the route must go there too. */
    @Test fun aStopStillPendingAtTheEngineOffIsOnTheRouteAfterwards() = runTest {
        val n = guiding()
        var cut: Pair<String?, ByteArray>? = null
        roads.meanwhile = { cut = prefs.getString("nav.stops", null) to file.readBytes() }
        n.stops.add("petrol pump") { }; runCurrent()
        n.close(); fixes.value = null
        val (stops, kept) = requireNotNull(cut)                                                   // the disk as it was at that moment
        prefs.edit().putString("nav.stops", stops).commit(); file.writeBytes(kept)
        val again = nav()
        on(2.0, 60)
        assertEquals("the chip", listOf(pump.name), again.stops.list.value.map { it.name })
        assertEquals("the route", listOf(pump.name), route(again).stops.map { it.place.name })
    }

    /** What the driver hears from MG Road until the pump is reached. */
    @Test fun onTheWayToAStopNothingSaysTheDestinationIsAhead() = runTest {
        val n = withPump()
        val prompts = NavPrompts()
        val said = mutableListOf<String>()
        var tries = 0
        while (n.stops.list.value.isNotEmpty() && tries++ < 120) { on(15.0); prompts.on(n.state.value, 15.0)?.let { said += it } }
        assertTrue("the pump was reached: ${n.stops.note.value}", n.stops.note.value is StopNote.Reached)
        val left = (n.state.value as NavState.Guiding).progress!!.leftM
        assertTrue("Toit is still far: $left m", left > 1_000)
        assertEquals("said at the pump, with Toit $left m away", emptyList<String>(), said.filter { "destination" in it })
    }

    @Test fun aStopAskedForWithNoSignalLeavesTheRouteAndSaysSo() = runTest {
        val n = guiding()
        roads.online = false
        val notes = mutableListOf<StopNote>()
        n.stops.add("petrol pump") { notes += it }; runCurrent()
        assertTrue("$notes", notes.single() is StopNote.NotSearched)
        on(5.0, 5)
        assertEquals(emptyList<Destination>(), n.stops.list.value)
        assertEquals(toit, route(n).to)
    }

    @Test fun endWhileAStopIsPendingEndsTheDriveForGood() = runTest {
        val n = guiding()
        roads.meanwhile = { n.stop() }
        n.stops.add("petrol pump") { }; runCurrent()
        on(5.0, 5)
        assertEquals(NavState.Idle, n.state.value)
        assertEquals(emptyList<Destination>(), n.stops.list.value)
        n.close()
        assertEquals("after a restart too", NavState.Idle, nav().state.value)
    }

    @Test fun aNewDestinationForgetsTheStopsAlsoOverARestart() = runTest {
        val n = withPump()
        n.go(airport); runCurrent()
        assertEquals(emptyList<Destination>(), n.stops.list.value)
        assertEquals(emptyList<String>(), route(n).stops.map { it.place.name })
        n.close(); fixes.value = null
        val again = nav()
        assertEquals(airport, route(again).to)
        assertFalse("HP" in again.stops.list.value.joinToString { it.name })
    }
}
