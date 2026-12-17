package dev.kuntal.cockpit.daily

import android.app.Application
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.SettingsStore
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.monkey.MonkeyHarness
import dev.kuntal.cockpit.ui.shell.ScreenRunWindow
import dev.kuntal.cockpit.voice.android.Meg
import dev.kuntal.cockpit.voice.core.Box
import dev.kuntal.cockpit.voice.core.ScreenRun
import dev.kuntal.cockpit.voice.core.ScreenRuns
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowChoreographer
import org.robolectric.shadows.ShadowSettings
import org.robolectric.shadows.ShadowWindowManagerImpl
import java.time.Duration

/**
 * Everyday: the driver asks Meg to do something in another app (ADR-0016). Cockpit is running, then behind YouTube Music; Meg's
 * loop (faked here: it only sets ScreenRuns as the real one does) works the app. The driver sees her pill over the app, sees her ask,
 * taps Stop, and the overlay goes when the loop ends. Without "Display over other apps" nothing floats and nothing breaks.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class DailyScreenRunTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private val harnesses = mutableListOf<MonkeyHarness>()

    @Before fun setUp() {
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(MonkeyHarness.FRAME_MS))
        SettingsStore.get(app).update { Settings(spokenAlerts = false) }
        Meg.get(app).cancel()
        ScreenRuns.show(null); ScreenRuns.takeStop()
        ScreenRunWindow.resetForTest()
        ShadowSettings.setCanDrawOverlays(true)
    }

    @After fun tearDown() {
        ScreenRuns.show(null); ScreenRuns.takeStop()
        harnesses.forEach { runCatching { it.finish() } }
        ScreenRunWindow.resetForTest()
        ShadowSettings.setCanDrawOverlays(false)
        SettingsStore.get(app).update { Settings() }
    }

    private fun harness() = MonkeyHarness(0).also { harnesses += it }
    private fun windows(): List<View> = Shadow.extract<ShadowWindowManagerImpl>(app.getSystemService(WindowManager::class.java)).views
    private fun overlay() = windows().filter { (it.layoutParams as WindowManager.LayoutParams).title in setOf("Meg run", "Meg stop") }   // the run's own

    private fun texts(v: View): List<String> {
        val out = mutableListOf<String>()
        fun walk(n: SemanticsNode) { n.config.getOrNull(SemanticsProperties.Text)?.forEach { out += it.text }; n.children.forEach(::walk) }
        fun find(x: View) {
            if (x is androidx.compose.ui.node.RootForTest) walk(x.semanticsOwner.unmergedRootSemanticsNode)
            if (x is android.view.ViewGroup) for (i in 0 until x.childCount) find(x.getChildAt(i))
        }
        find(v)
        return out
    }

    private fun tapMiddle(m: MonkeyHarness, v: View) {
        val t = SystemClock.uptimeMillis()
        val x = v.width / 2f; val y = v.height / 2f
        MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0).also { v.dispatchTouchEvent(it); it.recycle() }
        m.idle(MonkeyHarness.FRAME_MS * 4)
        MotionEvent.obtain(t, t + 64, MotionEvent.ACTION_UP, x, y, 0).also { v.dispatchTouchEvent(it); it.recycle() }
        m.idle(DailyRig.SETTLE)
    }

    @Test fun behindYouTubeMusicTheDriverSeesHerStepsHerQuestionAndStopsHer() {
        val m = harness()
        m.start("Home")
        m.away(1_000)        // the driver was in YouTube Music; the windows are Cockpit's own and float whether it is in front or not
        ScreenRuns.show(ScreenRun("YouTube Music", 1, 25, "Opening your library", target = Box(400, 300, 600, 380))); m.idle(DailyRig.SETTLE)
        val ws = overlay()
        assertEquals("her pill and her stop button float over the app", 2, ws.size)
        val info = ws.first { (it.layoutParams as WindowManager.LayoutParams).width == WindowManager.LayoutParams.MATCH_PARENT }
        val stop = ws.first { it !== info }
        assertTrue(texts(info).toString(), texts(info).containsAll(listOf("YouTube Music", "Step 1 of 25", "Opening your library")))

        ScreenRuns.show(ScreenRun("YouTube Music", 4, 25, "Play Kesariya?", asking = true)); m.idle(DailyRig.SETTLE)
        assertTrue("asking: the question and how to answer", texts(info).containsAll(listOf("Step 4 of 25", "Play Kesariya?", "Say yes or no")))

        tapMiddle(m, stop)
        assertTrue("Stop reached the loop", ScreenRuns.takeStop())
        assertTrue("and the pill says so until the loop ends", "Stopping\u2026" in texts(info))

        ScreenRuns.show(null); m.idle(DailyRig.SETTLE)              // the loop ends and clears the run
        assertTrue("nothing floats over the app any more", overlay().isEmpty())
        assertFalse(ScreenRunWindow.showing.value)
    }

    @Test fun aDestroyedScreenLeavesNoRunWindowAndNoFollower() {
        val m = harness()
        m.start("Home")
        assertTrue(ScreenRunWindow.following)
        ScreenRuns.show(ScreenRun("YouTube Music", 1, 25, "Opening your library")); m.idle(DailyRig.SETTLE)
        assertEquals(2, overlay().size)
        m.finish()                                                   // destroyed mid-run (the loop has not cleared the run)
        assertTrue("no run window left", overlay().isEmpty())
        assertFalse("no follower left", ScreenRunWindow.following)
        assertFalse(ScreenRunWindow.showing.value)
    }

    @Test fun withoutDisplayOverOtherAppsNothingFloatsAndCockpitCarriesOn() {
        ShadowSettings.setCanDrawOverlays(false)
        val m = harness()
        m.start("Home")
        ScreenRuns.show(ScreenRun("Maps", 2, 25, "Searching for petrol")); m.idle(DailyRig.SETTLE)
        assertTrue(overlay().isEmpty())
        ScreenRuns.show(null); m.idle(DailyRig.SETTLE)
        m.probe("after a run without the overlay")
    }
}
