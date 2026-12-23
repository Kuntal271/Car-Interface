package dev.kuntal.cockpit.settings

import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.SettingsStore
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.monkey.MonkeyHarness
import dev.kuntal.cockpit.perf.FramePipeline
import dev.kuntal.cockpit.perf.Smoothness
import dev.kuntal.cockpit.testing.ComposeMain
import dev.kuntal.cockpit.testing.FreshViewModels
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
 * Backlog 19, smoothness you can read on the phone: the words for each case (enough frames, too few, no timings), the minute of use,
 * the screen's limit, About reading the minute before it opened, and the cost while About is closed, measured.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class SmoothnessTest {
    private val app get() = ApplicationProvider.getApplicationContext<android.app.Application>()
    private var m: MonkeyHarness? = null

    @Before fun fresh() {
        Smoothness.clearForTest()
        SettingsStore::class.java.getDeclaredField("instance").apply { isAccessible = true }.set(null, null)
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(MonkeyHarness.FRAME_MS))
    }

    @After fun end() { m?.finish(); Smoothness.clearForTest() }

    /** One 5 s report's frames: [fast] at [fastMs], [slow] at [slowMs], through the meter's own pipeline. */
    private fun window(fast: Int, fastMs: Double, slow: Int = 0, slowMs: Double = 20.0): IntArray {
        val p = FramePipeline()
        repeat(fast) { p.record(fastMs) }
        repeat(slow) { p.record(slowMs) }
        p.report()
        return p.lastWindow
    }

    @Test fun enoughFramesGiveTheFigureTheMedianTheTailAndTheSlowestScreen() {
        Smoothness.timings = true
        repeat(9) { Smoothness.add(window(100, 5.0), "Home", reduced = false) }
        Smoothness.add(window(90, 5.0, slow = 10, slowMs = 14.0), "Drive", reduced = true)
        val r = Smoothness.read()
        assertEquals(1000, r.frames)
        assertEquals("Smooth: 99 of 100 frames under 8 ms", r.headline())
        val d = r.detail()!!
        assertTrue(d, "median 5.1 ms" in d || "median 5.0 ms" in d)
        assertTrue(d, "99th percentile" in d && "slowest on Drive" in d && "reduced to keep up" in d)
        // a worse minute: "Uneven", and the figure is never rounded up
        Smoothness.clearForTest(); Smoothness.timings = true
        repeat(10) { Smoothness.add(window(95, 5.0, slow = 5, slowMs = 9.0), "Maps", reduced = false) }
        assertEquals("Uneven: 95 of 100 frames under 8 ms", Smoothness.read().headline())
        assertTrue(Smoothness.read().detail()!!, "Effects stayed full" in Smoothness.read().detail()!!)
    }

    @Test fun tooFewFramesOrNoTimingsAreSaidInWordsWithNoFigure() {
        assertEquals("This device gives no frame timings, so there is nothing to show", Smoothness.read().headline())
        Smoothness.timings = true
        assertTrue(Smoothness.read().headline(), Smoothness.read().headline().startsWith("No frames measured yet"))
        Smoothness.add(window(120, 5.0), "Home", reduced = false)
        val r = Smoothness.read()
        assertEquals("Too few frames to say (120 measured, 300 needed): use the app a little longer", r.headline())
        assertNull("no made-up figure", r.detail())
        assertTrue(r.headline(), "of 100" !in r.headline())
    }

    @Test fun theMinuteIsAMinuteOfUseAndIdleWindowsDoNotPushItOut() {
        Smoothness.timings = true
        Smoothness.add(window(100, 30.0), "Drive", reduced = false)          // the oldest: falls out after twelve more
        repeat(12) { Smoothness.add(window(100, 5.0), "Home", reduced = false) }
        repeat(50) { Smoothness.add(IntArray(Smoothness.BINS), "Standby", reduced = false) }   // parked, nothing drawn
        val r = Smoothness.read()
        assertEquals(1200, r.frames)
        assertEquals("Smooth: 100 of 100 frames under 8 ms", r.headline())
    }

    @Test fun theLimitOfAScreenThatIsNot120HzIsSaidPlainly() {
        Smoothness.timings = true
        repeat(10) { Smoothness.add(window(100, 5.0), "Home", reduced = false) }
        Smoothness.refreshHz = 60f
        assertEquals("This screen shows 60 frames a second: it can't show one faster than 16.7 ms. 8 ms is what 120\u00a0Hz needs; here it is headroom",
            Smoothness.read().limit())
        Smoothness.refreshHz = 120f
        assertNull(Smoothness.read().limit())
    }

    // ---- qa-monkey round 5, break 29 (their HostileFilesTest, as written) ---------------------------------------------------------

    private fun report(vararg ms: Pair<Double, Int>): Smoothness.Report {
        val s = dev.kuntal.cockpit.perf.FrameStats(6_000)
        ms.forEach { (v, n) -> repeat(n) { s.record(v) } }
        return Smoothness.Report.of(listOf(Smoothness.Window(s.histogram(Smoothness.BIN_MS, Smoothness.BINS), "Home", false)), true, 60f)
    }

    @Test fun frozenFramesAreNotReportedAsFiftyMilliseconds() {
        val d = report(400.0 to 600).detail().orEmpty()
        org.junit.Assert.assertFalse("every frame took 400 ms, About says: $d", Regex("median 50\\.0 ms, 99th percentile 50\\.0 ms").containsMatchIn(d) && "over" !in d && "more" !in d)
        assertTrue(d, "median over 50 ms, 99th percentile over 50 ms" in d)
    }

    /** A timing that is no timing (negative, not a number) is not a fast frame. */
    @Test fun impossibleTimingsAreNotCountedAsSmooth() {
        for (bad in listOf(-1.0, Double.NaN, -1e12)) org.junit.Assert.assertFalse("600 frames of $bad ms: ${report(bad to 600).headline()}", report(bad to 600).headline().startsWith("Smooth"))
        assertEquals("broken timings are not counted at all", 300, report(-1.0 to 300, 5.0 to 300).frames)
    }

    /** About shows the minute before it opened: frames drawn while it is open (its own) do not change what it says. */
    @Test fun aboutReadsTheMinuteBeforeItOpened() {
        Smoothness.timings = true; Smoothness.refreshHz = 60f
        repeat(10) { Smoothness.add(window(100, 5.0), "Home", reduced = false) }
        SettingsStore.get(app).update { Settings(spokenAlerts = false, bootSplash = false, screenSeeded = true) }
        ComposeMain.unstick(); FreshViewModels.reset()
        m = MonkeyHarness(0).also { it.start("Settings", mapOf("page" to "About", "noboot" to true)); it.idle(MonkeyHarness.SETTLE_MS) }
        val text = { screenText(m!!.activity.window.decorView).joinToString(" | ") }
        assertTrue(text(), "Smooth: 100 of 100 frames under 8 ms" in text())
        assertTrue(text(), "it can't show one faster than 16.7 ms" in text())
        m!!.shot(File("build/setup-shots/about-smoothness.png"))
        repeat(12) { Smoothness.add(window(100, 30.0), "Settings", reduced = true) }      // About's own frames, slow ones
        m!!.idle(MonkeyHarness.SETTLE_MS)
        assertTrue("still the minute before: ${text()}", "Smooth: 100 of 100 frames under 8 ms" in text())
    }

    /**
     * While About is closed nothing runs but the meter, and the meter's per-frame work is what it was: [FramePipeline.record] allocates
     * nothing. The only addition is one histogram per 5 s report, measured here: well under a millisecond for a full window.
     */
    @Test fun theCostWhileClosedIsMeasured() {
        // the JVM's own allocation counter (java.lang.management is not on the Android classpath, so by reflection)
        val mx = Class.forName("java.lang.management.ManagementFactory").getMethod("getThreadMXBean").invoke(null)
        val allocated = Class.forName("com.sun.management.ThreadMXBean").getMethod("getThreadAllocatedBytes", Long::class.javaPrimitiveType)
        fun bytes() = allocated.invoke(mx, Thread.currentThread().id) as Long
        val p = FramePipeline()
        repeat(2_000) { p.record(5.0) }                                     // warm up
        val before = bytes()
        repeat(100_000) { p.record(4.0 + (it % 7)) }
        val perFrame = bytes() - before
        // the reading itself costs a little (boxing the counter): one object per frame would be at least 1.6 MB here
        assertTrue("bytes allocated by 100 000 frames: $perFrame", perFrame < 1_000)
        repeat(50) { repeat(600) { p.record(5.0) }; p.report() }            // warm up
        val times = LongArray(200) { repeat(600) { p.record(5.0 + it % 3) }; val t = System.nanoTime(); p.report(); System.nanoTime() - t }
        times.sort()
        val medianMs = times[times.size / 2] / 1e6
        println("Smoothness cost: report() with 600 frames, median %.3f ms, every 5 s".format(medianMs))
        assertTrue("report() median $medianMs ms", medianMs < 1.0)
    }
}
