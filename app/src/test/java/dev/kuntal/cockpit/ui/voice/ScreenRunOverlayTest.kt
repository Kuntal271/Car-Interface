package dev.kuntal.cockpit.ui.voice

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box as UiBox
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.SettingsStore
import dev.kuntal.cockpit.data.MotionMode
import dev.kuntal.cockpit.data.NightLook
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.testing.ComposeMain
import dev.kuntal.cockpit.ui.screens.ThemeChoices
import dev.kuntal.cockpit.ui.shell.ScreenRunWindow
import dev.kuntal.cockpit.ui.theme.LocalPalette
import dev.kuntal.cockpit.ui.theme.LocalSettings
import dev.kuntal.cockpit.ui.theme.Palette
import dev.kuntal.cockpit.ui.theme.night
import dev.kuntal.cockpit.voice.core.Box
import dev.kuntal.cockpit.voice.core.ScreenRun
import dev.kuntal.cockpit.voice.core.ScreenRuns
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowChoreographer
import org.robolectric.shadows.ShadowSettings
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/**
 * Meg's run overlay (ADR-0016), drawn as the driver sees it: idle, running, asking, stopping; the stop button reaches ScreenRuns;
 * the highlight lands on the item she is about to act on, on the head unit and on the S24; the window that holds the words takes no
 * touch and the stop button's window is exactly the button.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = "w1280dp-h800dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@org.robolectric.annotation.LooperMode(org.robolectric.annotation.LooperMode.Mode.PAUSED)
class ScreenRunOverlayTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private var ctl: ActivityController<ComponentActivity>? = null
    private val run = mutableStateOf<ScreenRun?>(null)
    private val stopping = mutableStateOf(false)

    @Before fun setUp() {
        // frames at a real 60 Hz pace: Meg's mark animates for as long as the pill shows, so an unpaced runtime never goes idle
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(16))
        ScreenRuns.show(null); ScreenRuns.takeStop()
        ScreenRunWindow.resetForTest()
        ShadowSettings.setCanDrawOverlays(false)
    }

    @After fun tearDown() {
        ctl?.pause()?.stop()?.destroy(); idle(16)
        ScreenRuns.show(null); ScreenRuns.takeStop(); ScreenRuns.hide(false)
        ScreenRunWindow.resetForTest()
        SettingsStore.get(app).update { Settings() }
    }

    private fun idle(ms: Long = 200) = shadowOf(Looper.getMainLooper()).idleFor(ms, TimeUnit.MILLISECONDS)

    /** The overlay's two parts in one activity, at the screen's own pixels (as the windows draw them), in [palette]. */
    private fun host(palette: Palette = ThemeChoices.all.first().palette, motion: MotionMode = MotionMode.Reduced) {
        ComposeMain.unstick()
        val c = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        ctl = c
        c.get().setContent {
            CompositionLocalProvider(LocalPalette provides palette, LocalSettings provides Settings(motion = motion)) {
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    val layout = ScreenRunLayout(constraints.maxWidth, constraints.maxHeight)
                    run.value?.let { r ->
                        ScreenRunInfo(r, layout, motion, stopping = stopping.value)
                        UiBox(
                            Modifier.offsetPx(layout.stop.left, layout.stop.top)
                                .sizePx(layout.stop.right - layout.stop.left, layout.stop.bottom - layout.stop.top),
                        ) { ScreenRunStop(layout, onStop = { stopping.value = true; ScreenRuns.stop() }, stopping = stopping.value) }
                    }
                }
            }
        }
        idle()
    }

    private fun root(): android.view.View = ctl!!.get().findViewById(android.R.id.content)     // the composition's own pixels
    private fun layout() = ScreenRunLayout(root().width, root().height)

    private fun nodes(): List<SemanticsNode> {
        val out = mutableListOf<SemanticsNode>()
        fun walk(n: SemanticsNode) { out += n; n.children.forEach(::walk) }
        fun find(v: android.view.View) {
            if (v is androidx.compose.ui.node.RootForTest) walk(v.semanticsOwner.unmergedRootSemanticsNode)
            if (v is android.view.ViewGroup) for (i in 0 until v.childCount) find(v.getChildAt(i))
        }
        find(root())
        return out
    }
    private fun texts() = nodes().flatMap { n -> n.config.getOrNull(SemanticsProperties.Text)?.map { it.text }.orEmpty() }

    private fun bitmap(): Bitmap = Bitmap.createBitmap(root().width, root().height, Bitmap.Config.ARGB_8888).also { root().draw(Canvas(it)) }

    private fun near(a: Int, b: Int) = listOf(16, 8, 0).all { s -> abs(((a shr s) and 0xFF) - ((b shr s) and 0xFF)) <= 24 }

    private fun tap(x: Int, y: Int) {
        val t = SystemClock.uptimeMillis()
        MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x.toFloat(), y.toFloat(), 0).also { root().dispatchTouchEvent(it); it.recycle() }
        idle(60)
        MotionEvent.obtain(t, t + 60, MotionEvent.ACTION_UP, x.toFloat(), y.toFloat(), 0).also { root().dispatchTouchEvent(it); it.recycle() }
        idle()
    }

    private val sample = ScreenRun("YouTube Music", 3, 25, "Opening your library", target = Box(400, 300, 600, 380))

    @Test fun idleDrawsNothing() {
        host()
        assertTrue("no run: no words", texts().none { it.startsWith("Step") || it == ScreenRunWords.STOP })
    }

    @Test fun runningShowsTheAppTheStepAndWhatSheIsDoing() {
        run.value = sample; host()
        val t = texts()
        assertTrue(t.toString(), "YouTube Music" in t && "Step 3 of 25" in t && "Opening your library" in t && "Stop" in t)
        assertFalse("not asking", ScreenRunWords.ASK_HINT in t)
    }

    @Test fun askingSaysHowToAnswer() {
        run.value = sample.copy(doing = "Send the message to Mom?", asking = true); host()
        val t = texts()
        assertTrue(t.toString(), "Send the message to Mom?" in t && ScreenRunWords.ASK_HINT in t)
    }

    @Test fun theStopButtonReachesTheLoopAndTheOverlaySaysStopping() {
        run.value = sample; host()
        val s = layout().stop
        tap(s.centerX, s.centerY)
        assertTrue("the loop sees the stop", ScreenRuns.takeStop())
        assertTrue("Stopping\u2026" in texts())
        tap(s.centerX, s.centerY)
        assertFalse("a second tap while stopping asks nothing more", ScreenRuns.takeStop())
    }

    @Test fun stoppedTheOverlayGoesAway() {
        run.value = sample; host()
        run.value = null; idle()
        assertTrue(texts().none { it.startsWith("Step") })
    }

    @Test fun theHighlightLandsOnTheTargetOnTheHeadUnit() = highlightLands(Box(400, 300, 600, 380))

    @Test @Config(qualifiers = "w780dp-h360dp-land-xxhdpi") fun theHighlightLandsOnTheTargetOnTheS24() = highlightLands(Box(1200, 600, 1500, 760))

    private fun highlightLands(target: Box) {
        val palette = ThemeChoices.all.first().palette
        run.value = sample.copy(target = target); host(palette)
        val b = bitmap()
        val ring = palette.cyan.toArgb()
        val stroke = (4 * layout().scale).toInt()
        assertTrue("the ring is drawn just outside the target's left edge", near(b.getPixel(target.left - stroke / 2 - 1, target.centerY), ring))
        assertTrue("and its right edge", near(b.getPixel(target.right + stroke / 2, target.centerY), ring))
        assertFalse("not far from it", near(b.getPixel(target.left - 60, target.bottom + 80), ring))
    }

    @Test fun everyThemeDayAndNightGivesReadableWords() {
        for (choice in ThemeChoices.all) for (pal in listOf(choice.palette, choice.palette.night())) {
            assertNotEquals("${choice.name}: the words differ from the pill", pal.text.toArgb(), pal.s2.toArgb())
            assertNotEquals("${choice.name}: Stop differs from its button", pal.onWarn.toArgb(), pal.warn.toArgb())
        }
        run.value = sample; host(ThemeChoices.all.last().palette.night())
        assertTrue("Step 3 of 25" in texts())
    }

    @Test fun theOverlayFollowsTheDriversThemeAndNightLook() {
        val midnight = ThemeChoices.all.first { it.name == "Midnight" }
        val s = Settings(theme = midnight.id, nightLook = NightLook.Always)
        assertEquals(midnight.palette.night().s2, ScreenRunWindow.paletteOf(s).s2)
        assertEquals(midnight.palette.s2, ScreenRunWindow.paletteOf(s.copy(nightLook = NightLook.Never)).s2)
    }

    // ------------------------------------------------------------------ the windows over other apps

    // only the run overlay's own windows: Robolectric's window list is shared by every test in the JVM (Meg's panel, others)
    private fun windows(): List<android.view.View> =
        org.robolectric.shadow.api.Shadow.extract<org.robolectric.shadows.ShadowWindowManagerImpl>(app.getSystemService(WindowManager::class.java)).views
            .filter { (it.layoutParams as WindowManager.LayoutParams).title in RUN_TITLES }

    @Test fun overAnotherAppTheWordsTakeNoTouchAndOnlyTheStopButtonDoes() {
        ShadowSettings.setCanDrawOverlays(true)
        ScreenRunWindow.start(app)
        ScreenRuns.show(sample); idle()
        val ws = windows().map { it.layoutParams as WindowManager.LayoutParams }
        assertEquals("two windows: the words and the stop button", 2, ws.size)
        val info = ws.first { it.width == WindowManager.LayoutParams.MATCH_PARENT }
        val stop = ws.first { it.width != WindowManager.LayoutParams.MATCH_PARENT }
        assertEquals(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, info.type)
        assertTrue("the words' window takes no touch", info.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE != 0)
        assertTrue("and never the keyboard", info.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE != 0)
        assertEquals("the stop window takes touches", 0, stop.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)
        assertTrue("but never the keyboard", stop.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE != 0)
        val l = ScreenRunLayout(app.resources.displayMetrics.widthPixels, app.resources.displayMetrics.heightPixels)
        assertEquals("exactly the stop button", listOf(l.stop.left, l.stop.top, l.stop.right - l.stop.left, l.stop.bottom - l.stop.top),
            listOf(stop.x, stop.y, stop.width, stop.height))
        assertTrue(ScreenRunWindow.showing.value)
        ScreenRuns.show(null); idle()
        assertEquals("the run ended: both windows gone", 0, windows().size)
        assertFalse(ScreenRunWindow.showing.value)
    }

    @Test fun whileMegTakesAScreenshotBothWindowsDrawNothingThenComeBack() {
        ShadowSettings.setCanDrawOverlays(true)
        ScreenRunWindow.start(app)
        ScreenRuns.show(sample); idle()
        assertEquals(2, windows().size)
        assertTrue("both drawn before", windows().all { it.visibility == android.view.View.VISIBLE })
        ScreenRuns.hide(true); idle(16)
        assertEquals("still attached", 2, windows().size)
        assertTrue("neither draws anything while hidden", windows().all { it.visibility == android.view.View.INVISIBLE && !it.isShown })
        ScreenRuns.show(sample.copy(step = 4)); idle(16)
        assertTrue("a new step while hidden stays hidden", windows().all { it.visibility == android.view.View.INVISIBLE })
        ScreenRuns.hide(false); idle(16)
        assertTrue("both back after the shot", windows().all { it.visibility == android.view.View.VISIBLE })
        ScreenRuns.show(null); idle()
    }

    @Test fun aRunThatStartsDuringAShotStartsHidden() {
        ShadowSettings.setCanDrawOverlays(true)
        ScreenRunWindow.start(app)
        ScreenRuns.hide(true)
        ScreenRuns.show(sample); idle()
        assertTrue(windows().size == 2 && windows().all { it.visibility == android.view.View.INVISIBLE })
        ScreenRuns.hide(false); idle(16)
        assertTrue(windows().all { it.visibility == android.view.View.VISIBLE })
        ScreenRuns.show(null); idle()
    }

    @Test fun withoutDisplayOverOtherAppsNothingFloats() {
        ScreenRunWindow.start(app)
        ScreenRuns.show(sample); idle()
        assertEquals(0, windows().size)
        assertFalse(ScreenRunWindow.showing.value)
    }
}

private fun Modifier.offsetPx(x: Int, y: Int) = offset { IntOffset(x, y) }

@Composable
private fun Modifier.sizePx(w: Int, h: Int): Modifier {
    val d = LocalDensity.current
    return size(with(d) { w.toDp() }, with(d) { h.toDp() })
}

private val RUN_TITLES = setOf("Meg run", "Meg stop")
