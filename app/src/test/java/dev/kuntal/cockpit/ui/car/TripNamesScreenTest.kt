package dev.kuntal.cockpit.ui.car

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import dev.kuntal.cockpit.data.CockpitData
import dev.kuntal.cockpit.data.Link
import dev.kuntal.cockpit.data.MemoryTripStore
import dev.kuntal.cockpit.data.SavedKind
import dev.kuntal.cockpit.data.TripEnds
import dev.kuntal.cockpit.data.TripPoint
import dev.kuntal.cockpit.data.TripRecord
import dev.kuntal.cockpit.data.VehicleUiState
import dev.kuntal.cockpit.testing.ComposeMain
import dev.kuntal.cockpit.ui.screens.TripsScreen
import dev.kuntal.cockpit.ui.theme.DesignCanvas
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowChoreographer
import java.time.Duration
import java.time.ZoneId

/** The Trips list says "Home to Work" for a trip whose ends were seen at saved places, and the date as before for any other. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = "w1280dp-h800dp-land-mdpi")
@LooperMode(LooperMode.Mode.PAUSED)
class TripNamesScreenTest {
    private val now = 1_765_800_000_000L
    private val zone = ZoneId.of("Asia/Kolkata")

    private fun texts(root: View): List<String> {
        fun find(v: View): ViewRootForTest? = (v as? ViewRootForTest)
            ?: (v as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { find(g.getChildAt(it)) } }
        val owner = find(root)?.semanticsOwner ?: return emptyList()
        return owner.getAllSemanticsNodes(mergingEnabled = false).flatMap { n -> n.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } }
    }

    private fun trip(id: Long, startMs: Long, ends: TripEnds?) =
        TripRecord(id, startMs, startMs + 1_200_000, 10.0, 30.0, 45.0, null, null, List(240) { TripPoint(30.0, null) }, emptyList(), ends = ends)

    @Test fun `the list names a trip from Home to Work and leaves another as it was`() {
        ComposeMain.unstick()
        ShadowChoreographer.setPaused(true); ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
        val trips = MemoryTripStore()
        trips.add(trip(1, now - 7_200_000, TripEnds(SavedKind.Home, SavedKind.Work)))
        trips.add(trip(2, now - 3_600_000, null))
        val data = CockpitData(demo = false, realTrips = trips, nowMs = now, zone = zone)
        val c = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val live = mutableStateOf(VehicleUiState(link = Link.Off))
        c.get().setContent { DesignCanvas { TripsScreen(live, data, now, zone, { "" }, {}, { now }) } }
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
        val t = texts(c.get().window.decorView)
        assertTrue(t.toString(), "Home to Work" in t)
        assertTrue("the named one still shows its day and time: $t", t.any { it.startsWith("Today \u00B7") && it.endsWith("20 min") })
        assertTrue("the other keeps its date title: $t", t.count { it.startsWith("Today \u00B7") } >= 2)
        c.pause().stop().destroy()
    }
}
