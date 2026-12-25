package dev.kuntal.cockpit.ui.car

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import dev.kuntal.cockpit.testing.ComposeMain
import dev.kuntal.cockpit.data.CockpitData
import dev.kuntal.cockpit.data.Link
import dev.kuntal.cockpit.data.MemoryTripStore
import dev.kuntal.cockpit.data.TripPoint
import dev.kuntal.cockpit.data.TripRecord
import dev.kuntal.cockpit.data.VehicleUiState
import dev.kuntal.cockpit.ui.theme.DesignCanvas
import dev.kuntal.cockpit.ui.screens.TripsScreen
import org.junit.Assert.assertEquals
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

/** Night C35, C36: the Trips detail exports this trip, or every trip the list shows. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = "w1280dp-h800dp-land-mdpi")
@LooperMode(LooperMode.Mode.PAUSED)
class TripExportAllScreenTest {
    private val now = 1_765_800_000_000L
    private val zone = ZoneId.of("Asia/Kolkata")

    private fun nodes(root: View): List<SemanticsNode> {
        fun find(v: View): ViewRootForTest? = (v as? ViewRootForTest)
            ?: (v as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { find(g.getChildAt(it)) } }
        return find(root)?.semanticsOwner?.getAllSemanticsNodes(mergingEnabled = true).orEmpty()
    }
    private fun SemanticsNode.says(t: String) = config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == t }

    private fun trip(id: Long, startMs: Long) =
        TripRecord(id, startMs, startMs + 1_200_000, 10.0, 30.0, 45.0, null, null, List(240) { TripPoint(30.0, null) }, emptyList())

    @Test fun `the second key exports every listed trip, the first this one`() {
        ComposeMain.unstick()
        ShadowChoreographer.setPaused(true); ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
        val trips = MemoryTripStore()
        for (i in 1..3) trips.add(trip(i.toLong(), now - i * 3_600_000L))
        val data = CockpitData(demo = false, realTrips = trips, nowMs = now, zone = zone)
        val exported = mutableListOf<List<TripRecord>>()
        val c = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val live = mutableStateOf(VehicleUiState(link = Link.Off))
        c.get().setContent { DesignCanvas { TripsScreen(live, data, now, zone, { exported += it; "" }, {}, { now }) } }
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
        fun tap(label: String) {
            fun SemanticsNode.holds(): Boolean = says(label) || children.any { it.holds() }
            val n = nodes(c.get().window.decorView).first { n -> n.config.getOrNull(SemanticsActions.OnClick) != null && n.holds() }
            n.config[SemanticsActions.OnClick].action!!.invoke()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500))
        }
        tap("All 3")
        tap("Export CSV")
        assertEquals(listOf(3, 1), exported.map { it.size })
        c.pause().stop().destroy()
    }

    /** The recorder saves the drive just ended while an older one is being read: that one stays, and is the one exported. */
    @Test fun `a drive saved meanwhile does not take the place of the trip on screen`() {
        for (picked in listOf(false, true)) {
            ComposeMain.unstick()
            ShadowChoreographer.setPaused(true); ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
            val trips = MemoryTripStore()
            for (i in 1..3) trips.add(trip(i.toLong(), now - i * 3_600_000L).copy(distanceKm = 10.0 + i))
            val data = CockpitData(demo = false, realTrips = trips, nowMs = now, zone = zone)
            val exported = mutableListOf<Long>()
            val c = Robolectric.buildActivity(ComponentActivity::class.java).setup()
            val live = mutableStateOf(VehicleUiState(link = Link.Off))
            c.get().setContent { DesignCanvas { TripsScreen(live, data, now, zone, { l -> exported += l.map { it.id }; "" }, {}, { now }) } }
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
            fun tap(label: String) {
                fun SemanticsNode.holds(): Boolean = says(label) || children.any { it.holds() }
                val n = nodes(c.get().window.decorView).first { n -> n.config.getOrNull(SemanticsActions.OnClick) != null && n.holds() }
                n.config[SemanticsActions.OnClick].action!!.invoke()
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500))
            }
            if (picked) tap("12.0")                                  // yesterday's drive, second in the list
            trips.add(trip(9, now - 600_000L))
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
            tap("Export CSV")
            assertEquals("picked by hand: $picked", listOf(if (picked) 2L else 1L), exported)
            c.pause().stop().destroy()
        }
    }
}
