package dev.kuntal.cockpit.source

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.kuntal.cockpit.data.NavState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import android.location.Location
import android.location.LocationManager
import org.robolectric.annotation.Config

/** Meg's "navigate to …", "find …" and "stop navigation" reach the open map (the seam MegHost.navigator), and nothing starts early. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [30])
class OpenMapsNavigatorTest {
    private val ctx = ApplicationProvider.getApplicationContext<Context>()

    @Test fun megsRouteGoesToTheOpenMapAndShowsIt() {
        // the car's last known position, as a phone that has had a fix keeps it (the map's GPS rests while it is not on screen)
        shadowOf(ctx as android.app.Application).grantPermissions(android.Manifest.permission.ACCESS_FINE_LOCATION)
        val lm = ctx.getSystemService(LocationManager::class.java)
        shadowOf(lm).setLastKnownLocation(LocationManager.GPS_PROVIDER, Location(LocationManager.GPS_PROVIDER).apply {
            latitude = 12.9716; longitude = 77.5946; time = 1L
        })
        var built = 0
        var shown = 0
        val lost = mutableListOf<String>()
        val maps = lazy { built++; OpenMaps.of(ctx) }
        val n = OpenMapsNavigator(maps, lost = { lost += it }) { shown++ }
        // before Meg asks for anything, the map is not built and cannot tell whether a route runs
        assertNull(n.active)
        n.stop()
        assertEquals(0, built)

        assertTrue(n.navigate("Toit Indiranagar"))
        assertEquals(1, shown)
        assertEquals("Toit Indiranagar", maps.value.nav.search.value.query)     // looked up around the car, to drive to
        assertEquals(false, n.active)                                            // nothing found yet: no drive
        assertEquals(emptyList<String>(), lost)

        assertTrue(n.search("petrol pump"))
        assertEquals(2, shown)
        assertEquals("petrol pump", maps.value.nav.search.value.query)

        n.stop()
        assertEquals(NavState.Idle, maps.value.nav.state.value)
        maps.value.nav.close()
    }

    @Test fun withNoPositionAtAllASpokenTripGoesToGoogleMaps() {
        val lost = mutableListOf<String>()
        val maps = lazy { OpenMaps.of(ctx) }
        val n = OpenMapsNavigator(maps, lost = { lost += it }) { }
        assertTrue(n.navigate("airport"))
        assertEquals(listOf("airport"), lost)                                    // Meg says so and hands it to Google Maps
        assertEquals("", maps.value.nav.search.value.query)                      // nothing searched across the world
        maps.value.nav.close()
    }

    @Test fun aStopIsTakenOffOurRouteOnlyWhenThereIsOne() {
        val maps = lazy { OpenMaps.of(ctx) }
        val n = OpenMapsNavigator(maps) { }
        assertFalse("no stops on the trip", n.removeStop(next = false))
        maps.value.nav.stops.restore(listOf(dev.kuntal.cockpit.data.Destination("A", "", dev.kuntal.cockpit.data.LatLon(12.97, 77.6)),
            dev.kuntal.cockpit.data.Destination("B", "", dev.kuntal.cockpit.data.LatLon(12.96, 77.61))))
        assertTrue(n.removeStop(next = false))
        assertEquals(listOf("A"), maps.value.nav.stops.list.value.map { it.name })
        assertTrue(n.removeStop(next = true))
        assertTrue(maps.value.nav.stops.list.value.isEmpty())
        maps.value.nav.close()
    }

    @Test fun whatTheOpenMapCannotDoGoesBackToGoogleMaps() {
        val maps = lazy { OpenMaps.of(ctx) }
        val n = OpenMapsNavigator(maps) { }
        assertFalse(n.navigate("   "))
        assertFalse(n.search(""))
        assertFalse(maps.isInitialized())
    }
}
