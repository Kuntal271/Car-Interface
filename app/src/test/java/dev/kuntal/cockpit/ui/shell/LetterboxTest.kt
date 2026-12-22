package dev.kuntal.cockpit.ui.shell

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import dev.kuntal.cockpit.testing.ComposeMain
import dev.kuntal.cockpit.ui.theme.DesignCanvas
import dev.kuntal.cockpit.ui.theme.FordPalette
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.max

/**
 * The S24 letterbox (design's review): the phone is wider than 16:10, so bars sit left and right of the canvas. They used to be flat
 * background against the canvas's glows, a hard vertical seam at its edge; now the canvas's background carries on into them.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = "w780dp-h360dp-land-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class LetterboxTest {
    private var c: ActivityController<ComponentActivity>? = null

    @After fun tearDown() { c?.let { runCatching { it.pause().stop().destroy() } } }

    @Test fun noSeamWhereTheCanvasMeetsTheBars() {
        ComposeMain.unstick()
        c = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        c!!.get().setContent { DesignCanvas(FordPalette) {} }
        shadowOf(Looper.getMainLooper()).idleFor(200, TimeUnit.MILLISECONDS)
        val v = c!!.get().window.decorView
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888).also { v.draw(Canvas(it)) }
        val s = minOf(v.width / 1280f, v.height / 800f)
        val bx = ((v.width - 1280 * s) / 2f).toInt()
        assertTrue("a phone wider than 16:10 has bars: ${v.width}x${v.height}", bx > 4)
        val worst = listOf(.05f, .3f, .6f, .95f).maxOf { f ->
            val y = (v.height * f).toInt()
            max(step(b.getPixel(bx - 3, y), b.getPixel(bx + 3, y)), step(b.getPixel(v.width - bx + 3, y), b.getPixel(v.width - bx - 3, y)))
        }
        b.recycle()
        assertTrue("the colour jumps by $worst at the canvas edge", worst <= SEAM)
    }

    private fun step(a: Int, z: Int) = listOf(16, 8, 0).maxOf { sh -> abs((a shr sh and 0xFF) - (z shr sh and 0xFF)) }

    private companion object { const val SEAM = 4 }
}
