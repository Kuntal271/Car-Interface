package dev.kuntal.cockpit.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.kuntal.cockpit.data.HomeContent
import dev.kuntal.cockpit.data.VehicleUiState
import dev.kuntal.cockpit.monkey.MonkeyHarness
import dev.kuntal.cockpit.perf.ScreenMeter
import dev.kuntal.cockpit.ui.theme.DesignCanvas
import dev.kuntal.cockpit.ui.theme.Themes
import dev.kuntal.cockpit.vehicle.VehicleSample
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowChoreographer

/**
 * What stands still is not drawn again with what moves. [ScreenWorkTest][dev.kuntal.cockpit.perf.ScreenWorkTest] cannot see it: drawing
 * a dial or a bar again makes little garbage and runs no composable, it only takes time. (A text has a layer of its own from Compose.)
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class LayersTest {
    /** The car's state, counting who looks: a drawing that is made again reads it again. */
    private class Watched(private val of: MutableState<VehicleUiState>) : State<VehicleUiState> {
        var reads = 0
        override val value: VehicleUiState get() = of.value.also { reads++ }
    }

    private val car = mutableStateOf(reading(0))
    private val watched = Watched(car)
    private val x = DriveExtras()
    private var beside = 0
    private var page: Page? = null

    @After fun close() { page?.close(); ShadowChoreographer.setPaused(false) }

    private fun reading(i: Int) = VehicleUiState(
        sample = VehicleSample(1_000L + i * 50, rpm = 2_000.0 + 60 * i, speedKmh = 40.0 + i, mapKpa = 110.0 + i, baroKpa = 100.0, fuelPct = 50.0,
            coolantC = 80.0 + i, intakeC = 30.0 + i, throttlePct = 20.0 + i, loadPct = 30.0 + i),
    )

    private fun page(content: @Composable () -> Unit) = Page(content).also { page = it; it.frames(60); ScreenMeter.watch(it.root, 5) {} }

    @Test fun aReadingOnTheBoostOrCruiseFaceDrawsNothingElseAgain() {
        for (cruise in listOf(false, true)) {
            page?.close()
            val p = page {
                DesignCanvas(Themes.byId("Ford").palette) {
                    if (cruise) DriveCruiseScreen(watched, x) {} else DriveBoostScreen(watched, x) {}
                    Box(Modifier.size(20.dp).drawBehind { beside++ })              // where the status bar and the dock are
                }
            }
            beside = 0
            val frames = ScreenMeter.watch(p.root, 5) { car.value = reading(it + 1) }.frames
            assertTrue("the readings moved: $frames", frames >= 5)
            assertEquals("cruise $cruise: what stands beside the face is drawn with it", 0, beside)
        }
    }

    @Test fun theChartDoesNotDrawTheArcAgain() {
        val p = page { DesignCanvas(Themes.byId("Ford").palette) { DriveBoostScreen(watched, x) {} } }
        watched.reads = 0
        val frames = ScreenMeter.watch(p.root, 5) { x.tick++ }.frames
        assertTrue("the chart moved: $frames", frames >= 5)
        assertEquals("the arc looked at the car again", 0, watched.reads)
    }

    /** Every size a drawing works out from design px asks this: what is drawn again asks again. */
    private class Asked : Density {
        var times = 0
        override val density: Float get() = 1f.also { times++ }
        override val fontScale = 1f
    }

    private val asked = Asked()

    private fun counted(look: String, content: @Composable () -> Unit) = page {
        DesignCanvas(Themes.byId(look).palette) { CompositionLocalProvider(LocalDensity provides asked) { content() } }
    }

    @Test fun theGlidingArcOfAHomeOnAPictureDrawsNoReadingAgain() {
        val p = counted("FourColour") { HomeScreen(car, HomeContent.EMPTY, onAction = {}) }
        car.value = reading(50)
        // The arc glides on for some looks after the new reading. The readings themselves are drawn once: in the first look, or in one of
        // the next when other tests in this JVM left the view a frame late. Drawn with the arc, every look works sizes out again.
        val looks = List(7) { asked.times = 0; ScreenMeter.watch(p.root, 1) {}.frames to asked.times }.filter { (frames, _) -> frames > 0 }
        assertTrue("it glides: $looks", looks.size >= 4)
        assertTrue("frames of the arc and sizes worked out: $looks", looks.count { (_, sizes) -> sizes > 0 } <= 2)
    }
}
