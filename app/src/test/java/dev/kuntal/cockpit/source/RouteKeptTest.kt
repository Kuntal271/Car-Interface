package dev.kuntal.cockpit.source

import android.content.Context
import android.content.SharedPreferences
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.kuntal.cockpit.data.Destination
import dev.kuntal.cockpit.data.GeoFix
import dev.kuntal.cockpit.data.LatLon
import dev.kuntal.cockpit.data.NavPrompts
import dev.kuntal.cockpit.data.NavState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File

/**
 * Item 17, the route half: the route being guided is kept whole in a file written atomically, so a restart within two hours with no
 * network guides on; a damaged, foreign or old file is no route; off the route with no network she says a new one needs a signal.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [30])
class RouteKeptTest {
    private fun res(name: String) = requireNotNull(javaClass.classLoader!!.getResource("maps/$name")).readText()
    private val osrm by lazy { res("osrm_mg_road_indiranagar.json") }
    private val to = Destination("100 Feet Road", "Indiranagar", LatLon(12.9719, 77.6412))
    private val start = GeoFix(12.9756, 77.6066, bearing = 92f, speedMps = 10f)
    private lateinit var prefs: SharedPreferences
    private lateinit var file: File
    private var now = 1_000_000L
    private var wall = 1_700_000_000_000L
    private val asked = mutableListOf<String>()
    private var online = true
    private val fixes = MutableStateFlow<GeoFix?>(null)

    @Before fun setUp() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        prefs = ctx.getSharedPreferences("opennav-kept", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        file = File(ctx.filesDir, "nav-route-test.json").also { it.delete() }
    }

    private fun TestScope.nav(): OpenNav {
        val d = UnconfinedTestDispatcher(testScheduler)
        return OpenNav(OpenRoute(pause = {}) { url -> asked += url; if (online) osrm else null }, prefs, fixes,
            kotlinx.coroutines.CoroutineScope(backgroundScope.coroutineContext + d), d, { now }, { wall }, routeFile = file)
    }

    private fun TestScope.guidedThenCut(): NavState.Guiding {
        val n = nav()
        fixes.value = start
        n.go(to)
        fixes.value = null                                                       // the power goes
        return n.state.value as NavState.Guiding
    }

    @Test fun aRestartWithNoNetworkGuidesOnAlongTheKeptRoute() = runTest {
        val before = guidedThenCut()
        assertTrue(file.exists())
        online = false
        wall += 90 * 60_000L                                                     // an hour and a half later
        asked.clear()
        val again = nav()
        val g = again.state.value as NavState.Guiding
        assertEquals(before.route.points, g.route.points)
        assertEquals(before.route.steps, g.route.steps)
        assertEquals(before.route.durationS, g.route.durationS, 0.0)
        val pts = g.route.points
        fixes.value = GeoFix(pts[pts.size / 2].lat, pts[pts.size / 2].lon, speedMps = 10f)
        val on = again.state.value as NavState.Guiding
        assertNotNull("the car is followed along it", on.progress)
        assertFalse(on.offline)
        assertTrue("on the route nothing is asked: ${asked}", asked.isEmpty())
    }

    @Test fun offTheKeptRouteWithNoNetworkSheSaysANewOneNeedsASignalOnce() = runTest {
        guidedThenCut()
        online = false
        val again = nav()
        val prompts = NavPrompts()
        prompts.on(again.state.value, 10.0)                                      // "Starting route to …"
        now += 10_000
        val said = mutableListOf<String?>()
        for (i in 0..5) { fixes.value = GeoFix(12.99 + i * 1e-4, 77.60, 0f, 10f); said += prompts.on(again.state.value, 10.0) }
        val g = again.state.value as NavState.Guiding
        assertTrue("the router was asked and could not answer", g.offline)
        assertEquals(1, said.count { it == NavPrompts.NEEDS_SIGNAL })
        assertTrue("the last route is still the one shown", g.route.points.isNotEmpty())
    }

    @Test fun aRouteOlderThanTwoHoursIsNotGuidedOn() = runTest {
        guidedThenCut()
        // the destination was kept fresh by the drive (every five minutes), but the route itself is old
        wall += RouteFile.MAX_AGE_MS + 60_000
        prefs.edit().putLong("nav.to.at", wall).commit()
        online = false
        val again = nav()
        assertEquals(NavState.Planning(to, waitingForGps = true), again.state.value)
    }

    @Test fun aDamagedOrHalfWrittenFileIsNoRoute() = runTest {
        guidedThenCut()
        val good = file.readText()
        for (bad in listOf("", "{", good.substring(0, good.length / 2), good.replace("\"Depart\"", "\"Backflip\""), "[1,2,3]",
            good.replace("\"v\":1", "\"v\":9"))) {
            file.writeText(bad)
            assertEquals(bad.take(40), NavState.Planning(to, waitingForGps = true), nav().state.value)
        }
    }

    @Test fun aKeptRouteToAnotherPlaceIsNoRoute() = runTest {
        guidedThenCut()
        val other = Destination("Toit", "Indiranagar", LatLon(12.9790, 77.6400))
        val kept = RouteFile(file) { wall }
        assertNotNull(kept.load(to))
        assertNull(kept.load(other))
    }

    @Test fun endingOrArrivingForgetsTheRoute() = runTest {
        val n = nav()
        fixes.value = start
        n.go(to)
        assertTrue(file.exists())
        n.stop()
        assertFalse(file.exists())
        n.go(to)
        assertTrue(file.exists())
        fixes.value = GeoFix(12.97192, 77.64118)
        assertEquals(NavState.Arrived(to), n.state.value)
        assertFalse(file.exists())
    }

    /** End tapped while the route is still on its way: the route that comes back after it is not kept (guard, by reading). */
    @Test fun aRouteThatComesBackAfterEndIsNotKept() = runTest {
        var meanwhile: () -> Unit = {}
        val d = UnconfinedTestDispatcher(testScheduler)
        val io = kotlinx.coroutines.test.StandardTestDispatcher(testScheduler)      // the request really leaves the main thread
        val n = OpenNav(OpenRoute(pause = {}) { meanwhile().also { meanwhile = {} }; osrm }, prefs, fixes,
            kotlinx.coroutines.CoroutineScope(backgroundScope.coroutineContext + d), io, { now }, { wall }, routeFile = file)
        fixes.value = start
        meanwhile = { n.stop() }
        n.go(to)
        testScheduler.runCurrent()
        assertEquals(NavState.Idle, n.state.value)
        assertFalse("the line to the destination outlived the drive", file.exists())
        meanwhile = { n.go(to.copy(name = "Elsewhere", at = LatLon(12.98, 77.62))) }
        n.go(to)
        testScheduler.runCurrent()
        assertNull("a newer destination's request won: the old one is not kept", RouteFile(file) { wall }.load(to))
    }

    @Test fun aNewRouteReplacesTheKeptOneWhole() = runTest {
        val n = nav()
        fixes.value = start
        n.go(to)
        val first = file.readText()
        wall += 60_000
        n.retry()
        assertTrue(file.readText() != first)
        assertNotNull(RouteFile.decode(file.readText(), wall))
        assertFalse("nothing left over from the write", File(file.path + ".new").exists() || File(file.path + ".bak").exists())
    }

    /** The file's own thread, run by hand. */
    private class Later : java.util.concurrent.Executor {
        val waiting = ArrayDeque<Runnable>()
        override fun execute(r: Runnable) { waiting += r }
        fun run() { while (waiting.isNotEmpty()) waiting.removeFirst().run() }
    }

    private fun TestScope.nav(io: java.util.concurrent.Executor): OpenNav {
        val d = UnconfinedTestDispatcher(testScheduler)
        return OpenNav(OpenRoute(pause = {}) { osrm }, prefs, fixes,
            kotlinx.coroutines.CoroutineScope(backgroundScope.coroutineContext + d), d, { now }, { wall }, routeFile = file, fileIo = io)
    }

    @Test fun theNewRouteShowsBeforeItIsWrittenAndNotByTheScreensThread() = runTest {
        val io = Later()
        val n = nav(io)
        fixes.value = start
        n.go(to)
        assertTrue("guided at once", n.state.value is NavState.Guiding)
        assertFalse("written by the caller", file.exists())
        io.run()
        assertNotNull(RouteFile(file) { wall }.load(to))
    }

    @Test fun endBeforeTheWriteStillLeavesNoFile() = runTest {
        val io = Later()
        val n = nav(io)
        fixes.value = start
        n.go(to)
        n.stop()
        io.run()
        assertFalse(file.exists())
    }

    @Test fun theKeptRouteIsReadOffTheScreensThreadAndNothingIsAskedMeanwhile() = runTest {
        guidedThenCut()
        val io = Later()
        val n = nav(io)
        assertEquals("a drive is on from the start", NavState.Planning(to), n.state.value)
        fixes.value = start
        assertEquals("the first fix waits for the file", NavState.Planning(to), n.state.value)
        io.run()
        assertTrue(n.state.value is NavState.Guiding)
    }

    @Test fun aNewDestinationWhileTheKeptRouteIsReadWins() = runTest {
        guidedThenCut()
        val io = Later()
        val n = nav(io)
        val other = Destination("Toit", "", LatLon(12.98, 77.64))
        n.go(other)                                                               // no fix yet: it waits for the GPS
        io.run()
        assertEquals(NavState.Planning(other, waitingForGps = true), n.state.value)
    }
}
