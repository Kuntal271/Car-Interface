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
import dev.kuntal.cockpit.CarHost
import dev.kuntal.cockpit.data.CockpitData
import dev.kuntal.cockpit.data.Link
import dev.kuntal.cockpit.data.MemoryFuelLog
import dev.kuntal.cockpit.data.MemoryTripStore
import dev.kuntal.cockpit.data.TripRecord
import dev.kuntal.cockpit.data.VehicleUiState
import dev.kuntal.cockpit.testing.ComposeMain
import dev.kuntal.cockpit.ui.screens.TripsScreen
import dev.kuntal.cockpit.ui.theme.DesignCanvas
import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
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

/**
 * What the driver sees after Meg or the trip recorder wrote something while the screen was open: Trips listed the fill-ups and
 * trips it read when it opened, so "Logged 30 litres" was said and the screen beside it still said "No fill-ups logged yet".
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = "w1280dp-h800dp-land-mdpi")
@LooperMode(LooperMode.Mode.PAUSED)
class CarDailyScreenTest {
    private val now = 1_765_800_000_000L
    private val zone = ZoneId.of("Asia/Kolkata")

    private fun texts(root: View): List<String> {
        fun find(v: View): ViewRootForTest? = (v as? ViewRootForTest)
            ?: (v as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { find(g.getChildAt(it)) } }
        val owner = find(root)?.semanticsOwner ?: return emptyList()
        return owner.getAllSemanticsNodes(mergingEnabled = false)
            .flatMap { n -> n.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } }
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))

    @Test fun `a fill-up Meg logs and a trip the recorder saves show on the open Trips screen`() {
        ComposeMain.unstick()
        ShadowChoreographer.setPaused(true); ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
        val trips = MemoryTripStore()
        val fuel = MemoryFuelLog()
        val data = CockpitData(demo = false, realTrips = trips, nowMs = now, zone = zone, realFuel = fuel)
        val live = mutableStateOf(VehicleUiState(link = Link.Off))
        val meg = CarHost(data, { live.value }, { null }, { now }, { zone })
        val c = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        c.get().setContent { DesignCanvas { TripsScreen(live, data, now, zone, { "" }, {}, { now }) } }
        idle()
        val root = c.get().window.decorView
        assertTrue(texts(root).toString(), "No fill-ups logged yet" in texts(root))
        assertTrue("No trips yet" in texts(root))

        assertEquals(dev.kuntal.cockpit.data.FuelLogged.Saved, meg.logFuel(30.0, 3_200, null))   // "filled 30 litres for 3200", Meg's host
        trips.add(TripRecord(1, now - 3_600_000, now - 1_800_000, 12.4, 25.0, 60.0, null, null, emptyList(), emptyList()))   // the recorder
        idle()
        val after = texts(root)
        assertFalse("the fill-up shows: $after", "No fill-ups logged yet" in after)
        assertFalse("the trip shows: $after", "No trips yet" in after)
        assertTrue(after.toString(), "12.4" in after)
        c.pause().stop().destroy()
    }

    @Test fun `the Cruise range says which mileage it is from`() {
        ComposeMain.unstick()
        ShadowChoreographer.setPaused(true); ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
        val live = mutableStateOf(VehicleUiState(sample = dev.kuntal.cockpit.vehicle.VehicleSample(1, fuelPct = 50.0), link = Link.Simulated))
        val x = dev.kuntal.cockpit.ui.screens.DriveExtras().apply { avg = 9.0 }
        val c = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        c.get().setContent { DesignCanvas { dev.kuntal.cockpit.ui.screens.DriveCruiseScreen(live, x) {} } }
        idle()
        val root = c.get().window.decorView
        assertTrue(texts(root).toString(), "km \u00B7 estimate" in texts(root))
        x.logKmPerL = 15.0
        idle()
        val after = texts(root)
        assertTrue(after.toString(), "km \u00B7 fuel log" in after)
        assertTrue("45 L x 50 % at 15 km/l: ${after}", "338" in after)
        c.pause().stop().destroy()
    }
}
