package dev.kuntal.cockpit.source

import android.Manifest
import android.app.Application
import android.content.Context
import android.location.Location
import android.location.LocationManager
import android.os.Looper
import android.os.SystemClock
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.data.Destination
import dev.kuntal.cockpit.data.GeoFix
import dev.kuntal.cockpit.data.LatLon
import dev.kuntal.cockpit.data.NavState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/**
 * Night review M2 (and M32): a cell tower's guess does not take over from a GPS silent for a few seconds, and when one does come it
 * does not steer the drive: no reroute from the wrong place, and the note says the position is weak.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class RoughFixTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private val shadow get() = shadowOf(app.getSystemService(LocationManager::class.java))

    @Before fun setUp() {
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION)
        shadow.setProviderEnabled(LocationManager.GPS_PROVIDER, true)
        shadow.setProviderEnabled(LocationManager.NETWORK_PROVIDER, true)
    }

    private fun send(provider: String, lat: Double, accuracy: Float? = null) {
        shadow.simulateLocation(Location(provider).apply {
            latitude = lat; longitude = 77.6; time = System.currentTimeMillis()
            elapsedRealtimeNanos = SystemClock.elapsedRealtime() * 1_000_000L
            accuracy?.let { this.accuracy = it }
        })
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test fun aRoughNetworkFixWaitsTwoMinutesAfterTheGpsGoesQuiet() {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(1))
        val f = LocationFeed(app)
        f.hold("map")
        send(LocationManager.GPS_PROVIDER, 12.0, 5f)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(11))
        send(LocationManager.NETWORK_PROVIDER, 12.01, 800f)
        assertEquals("11 s of silence: still the GPS's", 12.0, f.fix.value!!.lat, 0.0)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))             // the feed asks for one fix a second
        send(LocationManager.NETWORK_PROVIDER, 12.02)
        assertEquals("a network fix that says nothing of its accuracy passes", 12.02, f.fix.value!!.lat, 0.0)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(2))
        send(LocationManager.NETWORK_PROVIDER, 12.03, 800f)
        assertEquals("two minutes on, the GPS is gone: the rough one is better than none", 12.03, f.fix.value!!.lat, 0.0)
        f.release("map")
    }

    @Test fun roughFixesOffTheLineDoNotRerouteAndTheNoteSaysWhy() = runTest {
        val prefs = app.getSharedPreferences("rough", Context.MODE_PRIVATE).also { it.edit().clear().commit() }
        val osrm = requireNotNull(javaClass.classLoader!!.getResource("maps/osrm_mg_road_indiranagar.json")).readText()
        val asked = mutableListOf<String>()
        val fixes = MutableStateFlow<GeoFix?>(null)
        var now = 1_000_000L
        val d = UnconfinedTestDispatcher(testScheduler)
        val n = OpenNav(OpenRoute(pause = {}) { asked += it; osrm }, prefs, fixes,
            kotlinx.coroutines.CoroutineScope(backgroundScope.coroutineContext + kotlinx.coroutines.Job() + d), d, { now }, { 0L })
        fixes.value = GeoFix(12.9756, 77.6066, bearing = 92f, speedMps = 10f)
        n.go(Destination("100 Feet Road", "Indiranagar", LatLon(12.9719, 77.6412)))
        val before = n.state.value as NavState.Guiding
        asked.clear()
        now += 20_000
        for (i in 0..2) fixes.value = GeoFix(12.9810 + i * 1e-4, 77.6066, speedMps = 10f, accuracyM = 800f)        // ~600 m off
        assertTrue("no new route from a cell tower's guess: $asked", asked.isEmpty())
        assertSame(before.route, (n.state.value as NavState.Guiding).route)
        assertEquals("Weak GPS: position is only within 800 m",
            dev.kuntal.cockpit.ui.screens.weakGpsNote(GeoFix(12.98, 77.6, accuracyM = 800f)))
        n.close()
    }
}
