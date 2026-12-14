package dev.kuntal.cockpit.ui.voice

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import dev.kuntal.cockpit.ui.theme.DesignCanvas
import dev.kuntal.cockpit.ui.theme.FordPalette
import dev.kuntal.cockpit.ui.theme.MidnightPalette
import dev.kuntal.cockpit.ui.theme.Palette
import dev.kuntal.cockpit.ui.theme.night
import dev.kuntal.cockpit.voice.core.MegLevel
import dev.kuntal.cockpit.voice.core.MegUi
import dev.kuntal.cockpit.voice.core.Option
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Before
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowChoreographer
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Meg's mark and line in her layer, drawn for real: every state lights the mark and the line in its own colour (amber only for the
 * car alert), and nothing is drawn while she is idle. With -PphoneShot=<dir> it also writes a sheet per palette (each state at four
 * moments, with the driver silent, loud, soft and silent again) for design review.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = "w1280dp-h800dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class MegMarkTest {
    private val dir = System.getProperty("phoneShot").orEmpty()
    private val looper get() = shadowOf(Looper.getMainLooper())

    @Before fun freshFrames() {
        // Compose caches its main-thread dispatcher (and with it the Choreographer of the first test in this JVM) in a ThreadLocal, and
        // Robolectric resets the Choreographer between tests: after any other Compose test no frame would reach this one's Recomposer.
        val f = Class.forName("androidx.compose.ui.platform.AndroidUiDispatcher").getDeclaredField("currentThread")
        f.isAccessible = true
        (f.get(null) as ThreadLocal<*>).remove()
        android.animation.ValueAnimator::class.java.getMethod("setDurationScale", Float::class.javaPrimitiveType).invoke(null, 1f)
    }

    @After fun quiet() = MegLevel.quiet()

    @Test fun everyStateDrawsItsMarkInItsColour() {
        // Frames 16 ms apart, as on the unit: the test runtime otherwise runs frames back to back and an endless animation never idles.
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(FRAME_MS))
        for ((name, palette) in listOf("day" to FordPalette, "night" to FordPalette.night(), "midnight" to MidnightPalette)) {
            val flow = MutableStateFlow<MegUi>(MegUi.Idle)
            val c = Robolectric.buildActivity(ComponentActivity::class.java).setup()
            c.get().setContent { DesignCanvas(palette) { MegLayer(flow, onDismiss = {}) } }
            val root = c.get().window.decorView
            frames(10)
            val idle = grab(root)
            assertTrue("$name: nothing while idle", !lit(idle.getPixel(CORE_X, CORE_Y), palette))
            val sheet = Bitmap.createBitmap(SHEET_W, SHEET_ROW * STATES.size, Bitmap.Config.ARGB_8888)
            STATES.forEachIndexed { row, (state, ui) ->
                flow.value = ui
                for (col in 0 until COLS) {
                    repeat(COL_FRAMES) { MegLevel.mic(VOICE_DB[col]); frames(1) }
                    val b = grab(root)
                    val core = b.getPixel(CORE_X, CORE_Y)
                    val amber = state == "alert"
                    assertTrue("$name $state: the core is lit", lit(core, palette))
                    assertTrue("$name $state: amber only for the alert", isAmber(core) == amber)
                    assertTrue("$name $state: the line is lit", (LINE_X0 until LINE_X1 step LINE_STEP).any { lit(b.getPixel(it, LINE_Y), palette) })
                    Canvas(sheet).drawBitmap(b, Rect(0, CROP_Y, DESIGN_W, DESIGN_H), Rect(col * CELL_W, row * SHEET_ROW, (col + 1) * CELL_W, (row + 1) * SHEET_ROW), null)
                }
            }
            if (dir.isNotEmpty()) File(dir).also { it.mkdirs() }.resolve("meg-mark-$name.png").outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, PNG_Q, it) }
            c.pause().stop().destroy()
        }
    }

    // Compose's GlobalSnapshotManager is bound to the main looper of the first test in this JVM: in any later test a state write (the
    // layer collecting the flow) is never announced unless the test does it, and the layer would stay idle.
    private fun frames(n: Int) = repeat(n) {
        androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
        looper.idleFor(FRAME_MS, TimeUnit.MILLISECONDS)
    }

    private fun grab(v: android.view.View) = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888).also { v.draw(Canvas(it)) }

    /** Clearly brighter than the background behind the layer. */
    private fun lit(px: Int, p: Palette): Boolean {
        val bg = (p.bg.red + p.bg.green + p.bg.blue) * 255f
        return android.graphics.Color.red(px) + android.graphics.Color.green(px) + android.graphics.Color.blue(px) > bg + LIT_MARGIN
    }

    /** Red over green and well over blue: amber, not the Ford cyan or Midnight's lime (whose green is over its red). */
    private fun isAmber(px: Int) = android.graphics.Color.red(px) > android.graphics.Color.green(px) &&
        android.graphics.Color.red(px) > android.graphics.Color.blue(px) + AMBER_MARGIN

    private companion object {
        const val FRAME_MS = 16L
        const val COLS = 4
        const val COL_FRAMES = 25                   // 400 ms between the sheet's columns
        val VOICE_DB = floatArrayOf(-2f, 9f, 4f, -2f)
        const val CORE_X = 1096                     // the mark: 80 px, 32 px from the layer's right edge (1168) and 34 from the bottom
        const val CORE_Y = 726
        const val LINE_Y = 786                      // the 4 px line, 12 px above the bottom
        const val LINE_X0 = 24
        const val LINE_X1 = 1144
        const val LINE_STEP = 8
        const val LIT_MARGIN = 120
        const val AMBER_MARGIN = 60
        const val DESIGN_W = 1280
        const val DESIGN_H = 800
        const val CROP_Y = 540
        const val CELL_W = 640
        const val SHEET_W = CELL_W * COLS
        const val SHEET_ROW = 130
        const val PNG_Q = 100
        val OPTIONS = listOf(Option("Phoenix Marketcity", "Whitefield, 9 km"), Option("Phoenix Palladium", "Lower Parel, 980 km"))
        val STATES = listOf(
            "listening" to MegUi.Listening("navigate to phoenix"),
            "your-turn" to MegUi.Listening(answering = true, asked = "Which one?", options = OPTIONS),
            "thinking" to MegUi.Working("call mum"),
            "speaking" to MegUi.Speaking("what's the time", "It's ten past four."),
            "asking" to MegUi.Asking("navigate to phoenix", "Which Phoenix?", "Say first or second", OPTIONS),
            "alert" to MegUi.Speaking("", "The battery is low. Get it checked soon.", alert = "Low battery · 11.6 V"),
        )
    }
}
