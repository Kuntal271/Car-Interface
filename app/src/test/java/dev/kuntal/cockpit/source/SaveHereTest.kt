package dev.kuntal.cockpit.source

import android.content.Context
import android.content.SharedPreferences
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.kuntal.cockpit.data.Destination
import dev.kuntal.cockpit.data.GeoFix
import dev.kuntal.cockpit.data.LatLon
import dev.kuntal.cockpit.data.NavState
import dev.kuntal.cockpit.data.SaveHere
import dev.kuntal.cockpit.data.SavedKind
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * "Set this as home": where the car stands is saved as Home or Work only from a fresh, close enough fix; otherwise the answer says
 * why and nothing changes. A saved one is not replaced unasked; the place is named by the network when it can be, "Saved here, 23 Dec"
 * when not; it survives a restart, and "take me home" goes there.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [30])
class SaveHereTest {
    private lateinit var prefs: SharedPreferences
    private var now = 1_000_000L
    private val wall = 1_766_480_000_000L                                    // 23 Dec 2025, in any zone from UTC-9 to UTC+14
    private val fixes = MutableStateFlow<GeoFix?>(null)
    private val asked = mutableListOf<String>()
    private var online = true
    /** Nominatim's reverse answer for the street, shaped as the server sends it (not a recording). */
    private val reverse = """{"place_id":1,"lat":"12.97190","lon":"77.64120","category":"highway","type":"primary","name":"100 Feet Road",""" +
        """"display_name":"100 Feet Road, Indiranagar, Bengaluru, Karnataka, India"}"""
    private val drive = requireNotNull(javaClass.classLoader!!.getResource("maps/osrm_mg_road_indiranagar.json")).readText()
    private val here = GeoFix(12.9719, 77.6412, speedMps = 0f, atMs = now - 2_000, accuracyM = 8f)

    @Before fun setUp() {
        prefs = ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("opennav-here", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
    }

    private fun TestScope.nav(): OpenNav {
        val d = UnconfinedTestDispatcher(testScheduler)
        val get = { url: String -> asked += url; if (!online) null else if (url.contains("/reverse")) reverse else drive }
        return OpenNav(OpenRoute(pause = {}, get = get), prefs, fixes, kotlinx.coroutines.CoroutineScope(backgroundScope.coroutineContext + d), d,
            { now }, { wall })
    }

    private val day = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH).withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(wall))

    @Test fun aFreshFixIsSavedNamedByTheNetworkKeptOverARestartAndDrivenTo() = runTest {
        val n = nav()
        fixes.value = here
        val r = n.saveHere(SavedKind.Home)
        assertEquals("Saved here, $day", (r as SaveHere.Saved).place.name)
        assertTrue("one reverse lookup: $asked", asked.single().contains("/reverse?") && asked.single().contains("lat=12.9719"))
        val home = n.saved.value.home!!
        assertEquals("the network's name replaces the plain one", "100 Feet Road", home.name)
        assertEquals(LatLon(12.9719, 77.6412), home.at)
        val again = nav()
        assertEquals(home, again.saved.value.home)
        fixes.value = here.copy(lat = 12.9756, lon = 77.6066, atMs = now)
        again.navigateTo("home")                                                  // "take me home", as Meg passes it
        assertEquals(home, (again.state.value as NavState.Guiding).route.to)
    }

    @Test fun withNoNetworkThePlainNameStays() = runTest {
        val n = nav()
        online = false
        fixes.value = here
        n.saveHere(SavedKind.Work)
        assertEquals("Saved here, $day", n.saved.value.work!!.name)
    }

    @Test fun noFixAnOldOneOrARoughOneSaysWhyAndChangesNothing() = runTest {
        val n = nav()
        assertEquals(SaveHere.NoFix, n.saveHere(SavedKind.Home))
        fixes.value = here.copy(atMs = now - 60_000)
        assertEquals(SaveHere.Stale, n.saveHere(SavedKind.Home))
        fixes.value = here.copy(accuracyM = 120f)
        assertEquals(SaveHere.Rough(120f), n.saveHere(SavedKind.Home))
        fixes.value = here.copy(lat = Double.NaN)
        assertEquals(SaveHere.NoFix, n.saveHere(SavedKind.Home))
        assertNull(n.saved.value.home)
        assertTrue("nothing asked of the network: $asked", asked.isEmpty())
    }

    @Test fun aSavedPlaceIsReplacedOnlyWhenAskedTo() = runTest {
        val n = nav()
        val old = Destination("Mum's", "Jayanagar", LatLon(12.93, 77.58))
        n.save(SavedKind.Home, old)
        fixes.value = here
        assertEquals(SaveHere.Taken(old), n.saveHere(SavedKind.Home))
        assertEquals(old, n.saved.value.home)
        assertTrue(n.saveHere(SavedKind.Home, replace = true) is SaveHere.Saved)
        assertEquals("100 Feet Road", n.saved.value.home!!.name)
    }

    @Test fun aNameThatComesAfterTheDriverChoseAnotherPlaceIsDropped() = runTest {
        val d = UnconfinedTestDispatcher(testScheduler)
        var n: OpenNav? = null
        val other = Destination("Toit", "Indiranagar", LatLon(12.979, 77.640))
        val get = { url: String -> if (url.contains("/reverse")) { n!!.save(SavedKind.Home, other); reverse } else drive }
        n = OpenNav(OpenRoute(pause = {}, get = get), prefs, fixes, kotlinx.coroutines.CoroutineScope(backgroundScope.coroutineContext + d), d,
            { now }, { wall })
        fixes.value = here
        n.saveHere(SavedKind.Home)
        assertEquals(other, n.saved.value.home)
    }

    @Test fun theBannerSaysWhyInWords() {
        assertEquals("No position yet: is location on?", dev.kuntal.cockpit.ui.screens.hereWhy(SaveHere.NoFix))
        assertEquals("Only within 120 m: wait a moment", dev.kuntal.cockpit.ui.screens.hereWhy(SaveHere.Rough(120f)))
    }
}
