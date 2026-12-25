package dev.kuntal.cockpit.source

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.kuntal.cockpit.data.Destination
import dev.kuntal.cockpit.data.GeoFix
import dev.kuntal.cockpit.data.LatLon
import dev.kuntal.cockpit.data.NavState
import dev.kuntal.cockpit.data.NetFail
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * The drive tester's finding: a route asked for with no network came 150 to 320 s after the network was back, at the next of the
 * growing retries. Now the network coming back asks at once, and with no network the router is asked no more often than before.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [30])
class NetworkBackTest {
    private val osrm by lazy { requireNotNull(javaClass.classLoader!!.getResource("maps/osrm_mg_road_indiranagar.json")).readText() }
    private val to = Destination("100 Feet Road", "Indiranagar", LatLon(12.9719, 77.6412))
    private val start = GeoFix(12.9756, 77.6066, bearing = 92f, speedMps = 10f)

    @Test fun theNetworkComingBackAsksAtOnceAndNotMoreOftenWithout() = runTest {
        val prefs = ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("netback", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        var online = false
        var now = 1_000_000L
        val asked = mutableListOf<String>()
        val fixes = MutableStateFlow<GeoFix?>(null)
        val back = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
        val d = UnconfinedTestDispatcher(testScheduler)
        val n = OpenNav(OpenRoute(pause = {}) { url -> asked += url; if (online) osrm else null }, prefs, fixes,
            kotlinx.coroutines.CoroutineScope(backgroundScope.coroutineContext + kotlinx.coroutines.Job() + d), d, { now }, { 0L },
            networkBack = back)
        fixes.value = start
        n.go(to)
        assertEquals(NavState.Failed(to, NetFail.Offline), n.state.value)
        // ten minutes of fixes with no network: the router is asked at the growing gaps only (20, 40, 80, 160, 320 s)
        repeat(600) { now += 1_000; fixes.value = start.copy(lat = start.lat + (it % 2) * 1e-6) }
        val tries = asked.size
        assertTrue("asked $tries times in ten minutes", tries <= 6)
        back.tryEmit(Unit)                                                        // the network is lost again: nothing more
        assertEquals("no network, no extra request", tries + 1, asked.size)
        online = true
        back.tryEmit(Unit)
        assertTrue("guided the moment the network is back: ${n.state.value}", n.state.value is NavState.Guiding)
        n.close()
    }
}
