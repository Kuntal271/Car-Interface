package dev.kuntal.cockpit.settings

import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.ui.shell.Dest
import dev.kuntal.cockpit.SettingsStore
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.monkey.MonkeyHarness
import dev.kuntal.cockpit.perf.FramePipeline
import dev.kuntal.cockpit.perf.Smoothness
import dev.kuntal.cockpit.testing.ComposeMain
import dev.kuntal.cockpit.testing.FreshViewModels
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowChoreographer
import java.io.File
import java.time.Duration

/**
 * Settings > About at 1280 x 800 and in the S24's shape: no two texts overlap, with the smoothness block at its longest (the full
 * detail, effects reduced, the longest screen name, a 60 Hz screen's limit), and "Save a copy"'s help stays on one line in its own
 * row, above the hairline under it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class AboutLayoutTest {
    private val app get() = ApplicationProvider.getApplicationContext<android.app.Application>()
    private var m: MonkeyHarness? = null

    @Before fun fresh() {
        Smoothness.clearForTest()
        SettingsStore::class.java.getDeclaredField("instance").apply { isAccessible = true }.set(null, null)
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(MonkeyHarness.FRAME_MS))
    }

    @After fun end() { m?.finish(); Smoothness.clearForTest() }

    /** The longest the smoothness lines can be: every part of the detail and the limit of a 60 Hz screen. */
    private fun longestSmoothness() {
        Smoothness.timings = true; Smoothness.refreshHz = 60f
        val longest = Dest.entries.maxBy { it.name.length }.name
        repeat(12) {
            val p = FramePipeline()
            repeat(95) { p.record(5.0) }; repeat(5) { p.record(49.0) }
            p.report()
            Smoothness.add(p.lastWindow, longest, reduced = true)
        }
    }

    @Test fun noTwoTextsOverlapAndSaveACopyStaysInItsRowInBothWindows() {
        longestSmoothness()
        for (window in listOf(MonkeyHarness.HEAD_UNIT, S24)) {
            SettingsStore.get(app).update { Settings(spokenAlerts = false, bootSplash = false, screenSeeded = true) }
            ComposeMain.unstick(); FreshViewModels.reset()
            val h = MonkeyHarness(0).also { m = it }
            h.start("Settings", mapOf("page" to "About", "noboot" to true)); h.configChange(window); h.idle(MonkeyHarness.SETTLE_MS)
            h.shot(File("build/setup-shots/about-$window.png"))
            val nodes = textNodes(h.activity.window.decorView)
            val title = nodes.first { it.first == "About" }.second.boundsInRoot
            // the About card only: from its title's left edge rightwards (the page list is a card of its own)
            val page = nodes.filter { it.second.boundsInRoot.left >= title.left - 1 }.distinctBy { it.first }
            assertTrue("the detail is at its longest: ${page.map { it.first }}", page.any { "reduced to keep up" in it.first && "slowest on" in it.first })
            val clashes = page.flatMapIndexed { i, a -> page.drop(i + 1).filter { b -> a.second.boundsInRoot.overlaps(b.second.boundsInRoot) }.map { a.first to it.first } }
            assertEquals("$window: texts that overlap", emptyList<Pair<String, String>>(), clashes)
            // "Save a copy": its help ends above the hairline at the row's 71st design pixel (rows are 72 apart)
            val save = page.first { it.first == "Save a copy" }.second.boundsInRoot
            val bring = page.first { it.first == "Bring a copy in" }.second.boundsInRoot
            val unit = (bring.top - save.top) / ROW
            val help = page.first { it.first.startsWith("Anyone can read it") }.second.boundsInRoot
            assertTrue("$window: help bottom ${help.bottom} under the hairline at ${save.top + HAIRLINE * unit}", help.bottom <= save.top + HAIRLINE * unit)
            h.finish(); m = null
        }
    }

    private companion object {
        const val S24 = "w780dp-h360dp-land-xxhdpi"
        const val ROW = 72f
        const val HAIRLINE = 71f - 12f        // the hairline at the row's y + 71; the title is drawn at y + 12
    }
}
