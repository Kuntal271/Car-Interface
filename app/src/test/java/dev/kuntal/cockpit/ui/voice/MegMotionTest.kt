package dev.kuntal.cockpit.ui.voice

import androidx.compose.runtime.CompositionLocalProvider
import dev.kuntal.cockpit.data.MotionMode
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.monkey.MonkeyHarness
import dev.kuntal.cockpit.perf.FrameStats
import dev.kuntal.cockpit.perf.Perf
import dev.kuntal.cockpit.perf.PerfMode
import dev.kuntal.cockpit.perf.ScreenMeter
import dev.kuntal.cockpit.ui.screens.Page
import dev.kuntal.cockpit.ui.theme.DesignCanvas
import dev.kuntal.cockpit.ui.theme.LocalSettings
import dev.kuntal.cockpit.ui.theme.Themes
import dev.kuntal.cockpit.voice.core.MegLook
import dev.kuntal.cockpit.voice.core.MegUi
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

/** What her mark costs while she is up: half the frames on a unit found too slow, and none at all under Reduced motion. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class MegMotionTest {
    private var page: Page? = null

    @After fun close() { page?.close(); mode(PerfMode.Full); ShadowChoreographer.setPaused(false) }

    private fun mode(m: PerfMode) = Perf.publish(FrameStats.Summary(0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0), m)

    /** The time the mark was drawn at, at each of [n] frames. */
    private fun times(m: PerfMode, n: Int): List<Float> {
        page?.close(); mode(m)
        lateinit var motion: MegMotion
        val p = Page { motion = rememberMegMotion(MegLook.Speaking, level = { 0f }) }.also { page = it }
        return List(n) { p.frames(1); motion.time.floatValue }
    }

    @Test fun lightModeMovesHerAtHalfTheFramesAndTheSameSpeed() {
        val full = times(PerfMode.Full, FRAMES); val light = times(PerfMode.Light, FRAMES)
        assertTrue("every frame: $full", full.zipWithNext().count { (a, b) -> a != b } >= FRAMES - 2)
        assertEquals("every second frame: $light", FRAMES / 2.0, light.zipWithNext().count { (a, b) -> a != b }.toDouble(), 1.0)
        assertEquals("as fast", full.last(), light.last(), .034f)
    }

    /** Frames drawn while she speaks, thinks or listens in [look], with nothing else on the page. */
    private fun frames(look: String, ui: MegUi, motion: MotionMode): Int {
        page?.close()
        val p = Page {
            CompositionLocalProvider(LocalSettings provides Settings(motion = motion)) {
                DesignCanvas(Themes.byId(look).palette) { MegPanelCard(ui, MegPanelLayout(1280, 800, 0)) }
            }
        }.also { page = it }
        p.real(300)                                      // her drawing is read off the main thread
        ScreenMeter.watch(p.root, 5) {}
        return ScreenMeter.watch(p.root, 20) {}.frames
    }

    @Test fun reducedMotionDrawsHerOnce() {
        for (look in listOf("Dial", "NightPost")) for (ui in listOf(MegUi.Speaking("", "It's ten past four."), MegUi.Working("call mum"), MegUi.Listening("call"))) {
            assertTrue("$look: she moves", frames(look, ui, MotionMode.Full) > 40)
            assertEquals("$look $ui: she stands still", 0, frames(look, ui, MotionMode.Reduced))
        }
    }

    private companion object { const val FRAMES = 60 }
}
