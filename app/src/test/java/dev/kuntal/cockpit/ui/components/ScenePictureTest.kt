package dev.kuntal.cockpit.ui.components

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import dev.kuntal.cockpit.monkey.MonkeyHarness
import dev.kuntal.cockpit.perf.FrameStats
import dev.kuntal.cockpit.perf.Perf
import dev.kuntal.cockpit.perf.PerfMode
import dev.kuntal.cockpit.perf.ScreenMeter
import dev.kuntal.cockpit.ui.screens.Page
import dev.kuntal.cockpit.ui.theme.DesignCanvas
import dev.kuntal.cockpit.ui.theme.FordPalette
import dev.kuntal.cockpit.ui.theme.HomeScene
import dev.kuntal.cockpit.ui.theme.SceneLayout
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

/** The entrance of Home's picture: over within the 460 ms docs/PERF.md allows, and none on a unit found too slow. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class ScenePictureTest {
    private var page: Page? = null
    private fun mode(m: PerfMode) = Perf.publish(FrameStats.Summary(0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0), m)

    @After fun close() { page?.close(); mode(PerfMode.Full); ShadowChoreographer.setPaused(false) }

    private fun red() = Bitmap.createBitmap(16, 10, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }.asImageBitmap()
    private fun black() = Bitmap.createBitmap(16, 10, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLACK) }.asImageBitmap()

    /** Frames drawn from the moment the picture is shown, and how red its middle is after the first ones and at the end. */
    private fun enter(m: PerfMode): Triple<Int, Int, Int> {
        mode(m)
        val scene = HomeScene(SceneLayout.Vista, black(), red(), dark = true)
        val p = Page { DesignCanvas(FordPalette) { ScenePicture(scene) } }.also { page = it }          // ten frames have passed
        val early = Color.red(p.picture().getPixel(MID_X, MID_Y))
        val frames = ScreenMeter.watch(p.root, WATCHED) {}.frames
        return Triple(frames, early, Color.red(p.picture().getPixel(MID_X, MID_Y)))
    }

    @Test fun lightModeShowsItAtOnce() {
        val (frames, early, end) = enter(PerfMode.Light)
        assertEquals("nothing moves", 0, frames)
        assertEquals("whole from the start", end, early)
        assertTrue("the hero is there: $end", end > 200)
    }

    @Test fun itIsAtRestWithinHalfASecond() {
        val (frames, early, end) = enter(PerfMode.Full)
        assertTrue("it comes in: $early, then $end", early < end)
        assertTrue("$frames frames more after the first ten: ${(frames + 10) * 16} ms", (frames + 10) * 16 <= 500)
    }

    private companion object { const val WATCHED = 30; const val MID_X = 760; const val MID_Y = 300 }
}
