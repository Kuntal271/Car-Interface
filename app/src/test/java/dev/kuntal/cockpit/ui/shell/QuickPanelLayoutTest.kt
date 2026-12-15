package dev.kuntal.cockpit.ui.shell

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.mutableStateOf
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.kuntal.cockpit.ui.screens.QuickPanel
import dev.kuntal.cockpit.ui.theme.DesignCanvas
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.concurrent.TimeUnit

/** PM r2 N3 (no live strip on Parking) and N9 (the panel does not jump under the finger when a safety banner comes up). */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [30], qualifiers = "w1280dp-h800dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)      // real pixels: the default mode draws nothing
class QuickPanelLayoutTest {
    private var c: ActivityController<ComponentActivity>? = null
    private var closed = 0
    private val bannerUp = mutableStateOf(false)

    private fun idle(ms: Long = 300) = shadowOf(Looper.getMainLooper()).idleFor(ms, TimeUnit.MILLISECONDS)

    private fun open(dockShown: Boolean): ComponentActivity {
        dev.kuntal.cockpit.testing.ComposeMain.unstick()      // an earlier Compose test can leave the main dispatcher asleep
        val a = Robolectric.buildActivity(ComponentActivity::class.java).setup().also { c = it }.get()
        a.setContent {
            DesignCanvas {
                QuickPanel(
                    Brightness(null, 60), SystemVolume(null, frozen = false), QuickControls(a), night = false,
                    onNight = {}, onSimulator = {}, onStandby = {}, onSettings = {}, onDashcam = {}, onNotice = {},
                    onClose = { closed++ }, onEditHome = {}, bannerUp = bannerUp.value, dockShown = dockShown,
                )
            }
        }
        idle()
        return a
    }

    @After fun done() { c?.pause()?.stop()?.destroy(); idle(16) }

    private fun root(a: ComponentActivity) = a.findViewById<android.view.ViewGroup>(android.R.id.content)

    private fun tapDesign(a: ComponentActivity, x: Float, y: Float) {
        val v = root(a)
        val s = minOf(v.width / 1280f, v.height / 800f)
        val px = (v.width - 1280 * s) / 2 + x * s; val py = (v.height - 800 * s) / 2 + y * s
        val t = SystemClock.uptimeMillis()
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val e = MotionEvent.obtain(t, SystemClock.uptimeMillis(), action, px, py, 0).apply { source = InputDevice.SOURCE_TOUCHSCREEN }
            v.dispatchTouchEvent(e); e.recycle(); idle(60)
        }
    }

    @Test fun withoutADockTheBackdropCoversTheRightStripToo() {
        val a = open(dockShown = false)
        tapDesign(a, 1220f, 740f)
        assertEquals("a tap on the right strip closes the panel", 1, closed)
    }

    @Test fun withTheDockTheRightStripIsTheDocks() {
        val a = open(dockShown = true)
        tapDesign(a, 1220f, 740f)
        assertEquals(0, closed)
    }

    @Test fun aSafetyBannerArrivingWhileOpenDoesNotMoveThePanel() {
        val a = open(dockShown = true)
        val before = card(a)
        bannerUp.value = true; idle()
        assertFalse("nothing drawn: the check would prove nothing", before.all { it == before[0] })
        assertTrue("the panel moved under the finger", card(a).contentEquals(before))
    }

    /** A grid of pixels over the panel card, design x 40..1120, y 60..476. */
    private fun card(a: ComponentActivity): IntArray {
        val v = root(a)
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(Canvas(b))
        val s = minOf(v.width / 1280f, v.height / 800f); val ox = (v.width - 1280 * s) / 2; val oy = (v.height - 800 * s) / 2
        return IntArray(28 * 53) { i -> b.getPixel((ox + (40 + (i % 28) * 40) * s).toInt(), (oy + (60 + (i / 28) * 8) * s).toInt()) }
    }
}
