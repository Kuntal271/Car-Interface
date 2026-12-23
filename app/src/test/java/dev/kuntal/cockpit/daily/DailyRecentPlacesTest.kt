package dev.kuntal.cockpit.daily

import android.content.Context
import androidx.compose.ui.semantics.getOrNull
import dev.kuntal.cockpit.data.Destination
import dev.kuntal.cockpit.data.LatLon
import dev.kuntal.cockpit.data.NavStart
import dev.kuntal.cockpit.data.SavedKind
import dev.kuntal.cockpit.monkey.MonkeyHarness
import dev.kuntal.cockpit.source.OpenMaps
import dev.kuntal.cockpit.voice.android.Meg
import dev.kuntal.cockpit.voice.android.RecentPlaces
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode

/**
 * Guard's review: the places driven to (Meg's navigations, with their times, and the map's recent list) can be erased in the app.
 * Settings > Maps, "Recent places", Forget with two taps: both are empty at once (no usual trip offered from them, no recent place on
 * the map), and Home and Work, saved by the driver, stay. The "save a copy" row says what the copy leaves out.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class DailyRecentPlacesTest : DriveWeekRig() {
    private val toit = Destination("Toit Brewpub", "Indiranagar", LatLon(12.9796, 77.6409))
    private val flat = Destination("Home", "HSR Layout", LatLon(12.9116, 77.6389))

    @Test fun forgetRecentPlacesEmptiesBothAtOnceAndKeepsHomeAndWork() {
        val nav = OpenMaps.of(app).nav
        nav.save(SavedKind.Home, flat)
        nav.go(toit); nav.stop()                                           // a place driven to: on the map's recent list
        val meg = Meg.get(app)
        repeat(3) { meg.navLog.add(NavStart(System.currentTimeMillis() - it * 86_400_000L, "office", "Office")) }
        assertTrue("there is something to forget: ${nav.recents.value}", nav.recents.value.isNotEmpty())
        val d = drive("Settings").also { it.m.start("Settings", mapOf("page" to "Maps")); it.settle(1_000) }
        assertTrue("${d.texts()}", d.has("Recent places") && d.texts().any { "places driven to" in it })
        val forget = d.where("Forget recent places")
        assertTrue("its own Forget: ${d.texts()}", forget)
        assertTrue("one tap only arms it", meg.navLog.all().isNotEmpty())
        d.where("Forget recent places")
        d.settle()
        assertEquals("Meg's navigations, empty at once", 0, meg.navLog.all().size)
        assertEquals("the map's recent list, empty at once", emptyList<Destination>(), nav.recents.value)
        assertEquals("Home stays", flat, nav.saved.value[SavedKind.Home])
        assertEquals(0, RecentPlaces.count(app))
        assertTrue("${d.texts()}", d.waitFor { d.has("0 places driven to, kept on this unit") })
    }

    @Test fun theMapsOwnPreferencesAreTheOnesCleared() {
        // RecentPlaces names the map's preferences itself (voice cannot see source): the same names as the map's store
        val prefs = app.getSharedPreferences(RecentPlacesNames.PREFS, Context.MODE_PRIVATE)
        OpenMaps.of(app).nav.go(toit)
        assertTrue("the map keeps its recent list there", prefs.getString(RecentPlacesNames.KEY, null).orEmpty().contains("Toit"))
    }

    @Test fun theCopyRowSaysWhatIsNotInIt() {
        val d = drive("Settings").also { it.m.start("Settings", mapOf("page" to "About")); it.settle(1_000) }
        assertTrue("${d.texts()}", d.has("Anyone can read it. Not in it: reminders, learned drive times"))
    }

    /** Taps the node described [label] (a button with no text of its own); false when there is none. */
    private fun HomeDriver.where(label: String): Boolean {
        val root = generateSequence(listOf<android.view.View>(m.activity.window.decorView)) { vs ->
            vs.flatMap { v -> (v as? android.view.ViewGroup)?.let { g -> (0 until g.childCount).map(g::getChildAt) }.orEmpty() }.ifEmpty { null }
        }.flatten().firstOrNull { it is androidx.compose.ui.node.RootForTest } as? androidx.compose.ui.node.RootForTest ?: return false
        fun find(n: androidx.compose.ui.semantics.SemanticsNode): androidx.compose.ui.semantics.SemanticsNode? =
            n.takeIf { it.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.ContentDescription)?.contains(label) == true }
                ?: n.children.firstNotNullOfOrNull(::find)
        val b = (find(root.semanticsOwner.unmergedRootSemanticsNode) ?: return false).boundsInWindow
        m.tapPx((b.left + b.right) / 2, (b.top + b.bottom) / 2); settle()
        return true
    }
}

/** The names RecentPlaces uses, read from it (internal to the app module, visible here). */
private object RecentPlacesNames {
    val PREFS = RecentPlaces.PREFS
    val KEY = RecentPlaces.KEY
}
