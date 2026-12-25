package dev.kuntal.cockpit

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import dev.kuntal.cockpit.data.CockpitData
import dev.kuntal.cockpit.data.FuelFill
import dev.kuntal.cockpit.data.Link
import dev.kuntal.cockpit.data.MemoryFuelLog
import dev.kuntal.cockpit.data.MemoryTripStore
import dev.kuntal.cockpit.data.Run
import dev.kuntal.cockpit.data.VehicleUiState
import dev.kuntal.cockpit.testing.ComposeMain
import dev.kuntal.cockpit.ui.screens.DriveExtras
import dev.kuntal.cockpit.ui.screens.DriveHost
import dev.kuntal.cockpit.data.DriveVariant
import dev.kuntal.cockpit.vehicle.VehicleSample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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

/** The simulator's driving never goes into the real car's average and range: another source starts the Drive figures afresh. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = "w1280dp-h800dp-land-mdpi")
@LooperMode(LooperMode.Mode.PAUSED)
class DriveExtrasKeptTest {
    private fun idle(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    @Test fun `another source starts afresh, with the fuel log's mileage still known`() {
        ComposeMain.unstick()
        ShadowChoreographer.setPaused(true); ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
        val day = 86_400_000L
        val now = System.currentTimeMillis()
        val fills = MemoryFuelLog(listOf(FuelFill(1, now - 9 * day, 30.0, 3_000, 50_000), FuelFill(2, now - day, 30.0, 3_000, 50_450)))
        val data = CockpitData(false, MemoryTripStore(), realFuel = fills)
        var source by mutableStateOf("sim")
        val live = mutableStateOf(VehicleUiState(link = Link.Simulated))
        lateinit var extras: DriveExtras
        val c = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        c.get().setContent {
            extras = rememberDriveExtras(source, data)
            DriveHost(live, DriveVariant.Cluster, {}, extras)
        }
        fun logKnown() {
            val until = System.nanoTime() + 5_000_000_000L
            while (extras.logKmPerL == null && System.nanoTime() < until) { Thread.sleep(10); idle(20) }
            assertEquals(15.0, extras.logKmPerL!!, 1e-6)
        }
        idle(100); logKnown()
        val until = System.nanoTime() + 20_000_000_000L
        var ts = 0L
        while (extras.avg == null && System.nanoTime() < until) {    // the sampler looks twice a second by the real clock
            ts += 1_000
            live.value = VehicleUiState(VehicleSample(tsMs = ts, speedKmh = 150.0, rpm = 2_500.0, mapKpa = 80.0, intakeC = 30.0), Link.Simulated)
            Thread.sleep(50); idle(50)
        }
        extras.runs.add(Run(9.1, 1, java.time.LocalDate.now()))
        assertNotNull("control: the simulator's average", extras.avg)

        live.value = VehicleUiState(link = Link.Connecting)
        source = "bt:00:11"
        Snapshot.sendApplyNotifications(); idle(1_000)
        assertNull("the real car's average starts from nothing", extras.avg)
        assertTrue(extras.runs.isEmpty())
        logKnown()
        c.pause().stop().destroy()
    }
}
