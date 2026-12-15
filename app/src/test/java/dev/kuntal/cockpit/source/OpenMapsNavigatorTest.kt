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
import org.robolectric.annotation.Config

/** Meg's "navigate to …", "find …" and "stop navigation" reach the open map (the seam MegHost.navigator), and nothing starts early. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [30])
class OpenMapsNavigatorTest {
    private val ctx = ApplicationProvider.getApplicationContext<Context>()

    @Test fun megsRouteGoesToTheOpenMapAndShowsIt() {
        var built = 0
        var shown = 0
        val maps = lazy { built++; OpenMaps.of(ctx) }
        val n = OpenMapsNavigator(maps) { shown++ }
        // before Meg asks for anything, the map is not built and cannot tell whether a route runs
        assertNull(n.active)
        n.stop()
        assertEquals(0, built)

        assertTrue(n.navigate("Toit Indiranagar"))
        assertEquals(1, shown)
        assertEquals("Toit Indiranagar", maps.value.nav.search.value.query)     // looked up, to drive to a clear answer
        assertEquals(false, n.active)                                            // nothing found yet: no drive

        assertTrue(n.search("petrol pump"))
        assertEquals(2, shown)
        assertEquals("petrol pump", maps.value.nav.search.value.query)

        n.stop()
        assertEquals(NavState.Idle, maps.value.nav.state.value)
        maps.value.nav.close()
    }

    @Test fun whatTheOpenMapCannotDoGoesBackToGoogleMaps() {
        val maps = lazy { OpenMaps.of(ctx) }
        val n = OpenMapsNavigator(maps) { }
        assertFalse(n.navigate("Airport", stops = listOf("Petrol pump")))         // stops: not supported yet
        assertFalse(n.navigate("   "))
        assertFalse(n.search(""))
        assertFalse(maps.isInitialized())
    }
}
