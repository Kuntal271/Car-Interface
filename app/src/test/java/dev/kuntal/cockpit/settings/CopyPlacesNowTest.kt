package dev.kuntal.cockpit.settings

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.CockpitCopyIo
import dev.kuntal.cockpit.SettingsStore
import dev.kuntal.cockpit.data.CopyFormat
import dev.kuntal.cockpit.data.Destination
import dev.kuntal.cockpit.data.GeoFix
import dev.kuntal.cockpit.data.LatLon
import dev.kuntal.cockpit.source.OpenNav
import dev.kuntal.cockpit.source.OpenRoute
import dev.kuntal.cockpit.voice.android.Meg
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import android.os.Looper

/**
 * Item 13 with maps' saved places: Home, Work and the recent places of a copy show on the map at once, with no restart, and a route
 * the map was already on (resumed after a restart) does not write the old recents back over them.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class CopyPlacesNowTest {
    private val app get() = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val prefs get() = app.getSharedPreferences("opennav", Context.MODE_PRIVATE)

    @Before fun fresh() {
        Meg::class.java.getDeclaredField("instance").apply { isAccessible = true }.let { f ->
            (f.get(Meg) as? dev.kuntal.cockpit.voice.android.MegController)?.shutdown(); f.set(Meg, null)
        }
        SettingsStore::class.java.getDeclaredField("instance").apply { isAccessible = true }.set(null, null)
        prefs.edit().clear().commit()
    }

    private fun line(d: Destination) = listOf(d.name, d.detail, d.at.lat.toString(), d.at.lon.toString()).joinToString("\t")

    @Test fun homeWorkAndRecentsFromACopyShowOnTheMapAtOnceAndTheNextRouteKeepsThem() {
        val mall = Destination("Phoenix Mall", "Whitefield", LatLon(12.99, 77.73))
        val gym = Destination("Gym", "Indiranagar", LatLon(12.97, 77.64))
        val home = Destination("Home", "HSR Layout", LatLon(12.91, 77.64))
        val work = Destination("Office", "Koramangala", LatLon(12.93, 77.62))
        // the map running on the unit, with one recent place of its own and a drive under way
        prefs.edit().putString("nav.recents", line(mall)).commit()
        val nav = OpenNav(OpenRoute { null }, prefs, MutableStateFlow<GeoFix?>(null), wall = { 1_700_000_000_000L })
        assertEquals(listOf(mall), nav.recents.value)
        assertEquals(null, nav.saved.value.home)

        val text = CopyFormat.write("phone", linkedMapOf("places" to listOf(line(gym)), "saved places" to listOf("home\t" + line(home), "work\t" + line(work))))
        CockpitCopyIo.bringIn(app, CopyFormat.read(text.length.toLong()) { text } as CopyFormat.Read.Ok)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("no restart needed", listOf(mall, gym), nav.recents.value)
        assertEquals(home, nav.saved.value.home)
        assertEquals(work, nav.saved.value.work)

        // the driver drives somewhere new: the recents brought in stay
        val airport = Destination("Airport", "Devanahalli", LatLon(13.2, 77.7))
        nav.go(airport)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(listOf(airport, mall, gym), nav.recents.value)
        assertEquals(listOf(airport, mall, gym).joinToString("\n") { line(it) }, prefs.getString("nav.recents", null))
    }
}
