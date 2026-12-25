package dev.kuntal.cockpit.ui.screens

import androidx.compose.runtime.mutableStateOf
import dev.kuntal.cockpit.data.DriveVariant
import dev.kuntal.cockpit.data.VehicleUiState
import dev.kuntal.cockpit.monkey.MonkeyHarness
import dev.kuntal.cockpit.ui.theme.DesignCanvas
import dev.kuntal.cockpit.vehicle.VehicleSample
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowChoreographer

/** "Last 25 seconds" on the Boost face is the last 25 seconds: nothing from before a pause, and nothing made up while another app is in front. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@LooperMode(LooperMode.Mode.PAUSED)
class DriveSamplerTest {
    private var ts = 10_000L
    private val st = mutableStateOf(VehicleUiState())
    private val x = DriveExtras()
    private fun read() { st.value = VehicleUiState(sample = VehicleSample(ts, rpm = 2_000.0, speedKmh = 40.0, mapKpa = 120.0, baroKpa = 100.0)) }

    private val page = Page { DesignCanvas { DriveHost(st, DriveVariant.Boost, {}, x) } }

    @After fun close() { page.close(); ShadowChoreographer.setPaused(false) }

    private fun drive(readings: Int) = repeat(readings) { ts += TICK_MS; read(); page.real(TICK_MS) }

    @Test fun readingsFromBeforeAPauseAreGone() {
        drive(4)
        assertTrue("sampled: ${x.history.size}", x.history.size >= 3)
        ts += 600_000
        drive(1)
        assertTrue("ten minutes later the chart starts again: ${x.history.size}", x.history.size in 1..2)
    }

    @Test fun aLostAdapterLeavesItsGapInTheChart() {
        fun at(ms: Long) = VehicleSample(ms, rpm = 2_000.0, speedKmh = 40.0, mapKpa = 120.0, baroKpa = 100.0)
        val e = DriveExtras()
        for (i in 1..10L) e.take(at(i * 500), full = true)
        repeat(20) { e.take(null, full = true) }
        for (i in 31..32L) e.take(at(i * 500), full = true)
        assertEquals("ten readings, ten seconds of nothing, two more", 32, e.history.size)
        assertTrue(!e.history.boost(9).isNaN() && e.history.boost(10).isNaN() && e.history.boost(29).isNaN() && !e.history.boost(30).isNaN())
    }

    /** A dongle that stops answering is only given up after four seconds: the last reading stands still first, then there is none. */
    @Test fun aSilentAdapterLeavesItsGapInTheChart() {
        fun at(ms: Long) = VehicleSample(ms, rpm = 2_000.0, speedKmh = 40.0, mapKpa = 120.0, baroKpa = 100.0)
        val e = DriveExtras()
        for (i in 1..10L) e.take(at(i * 500), full = true)
        repeat(8) { e.take(at(5_000), full = true) }
        repeat(6) { e.take(null, full = true) }
        for (i in 25..26L) e.take(at(i * 500), full = true)
        assertEquals("what was read before it is still there", 26, e.history.size)
        assertTrue(!e.history.boost(17).isNaN() && e.history.boost(18).isNaN() && e.history.boost(23).isNaN() && !e.history.boost(24).isNaN())

        repeat(8) { e.take(at(13_000), full = true) }
        e.take(at(17_500), full = true)
        assertEquals("a stall that ends by itself clears nothing", 35, e.history.size)
    }

    @Test fun nothingIsAddedBehindAnotherApp() {
        drive(2)
        page.activity.pause().stop()
        page.real(TICK_MS)
        val was = x.tick
        page.real(3 * TICK_MS)
        assertEquals("hidden, the frozen reading is not added again and again", was, x.tick)
        page.activity.start().resume()
        drive(2)
        assertTrue("back in front it goes on", x.tick > was)
    }

    private companion object { const val TICK_MS = 520L }
}
