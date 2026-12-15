package dev.kuntal.cockpit.daily

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import dev.kuntal.cockpit.monkey.MonkeyHarness

/**
 * What the driver sees, read off the real MainActivity that [MonkeyHarness] drives: the texts on screen, where a text sits (to tap
 * it as a finger would), which dock slot is lit, and the colour of a pixel. The head-unit window is 1280 x 800 mdpi, so a design
 * pixel is a window pixel.
 */
class DailyRig(val m: MonkeyHarness) {
    private fun nodes(): List<SemanticsNode> {
        val out = mutableListOf<SemanticsNode>()
        fun walk(n: SemanticsNode) { out += n; n.children.forEach(::walk) }
        fun find(v: View) {
            if (v is ViewRootForTest) walk(v.semanticsOwner.unmergedRootSemanticsNode)
            if (v is ViewGroup) for (i in 0 until v.childCount) find(v.getChildAt(i))
        }
        find(m.activity.window.decorView)
        return out
    }

    /** Every text on screen, in tree order. */
    fun texts(): List<String> = nodes().flatMap { n -> n.config.getOrNull(SemanticsProperties.Text)?.map { it.text }.orEmpty() }

    /** The centre (window pixels) of the first (or [last]) node showing exactly [text], or null when nothing shows it. */
    fun where(text: String, last: Boolean = false): Pair<Float, Float>? = nodes().filter { n ->
        n.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true
    }.let { if (last) it.lastOrNull() else it.firstOrNull() }?.boundsInWindow?.let { it.center.x to it.center.y }

    /** Taps the text [text] where it is drawn (the last one of that name with [last]: a card's button after its title), as a finger would. */
    fun tapText(text: String, settle: Long = SETTLE, last: Boolean = false) {
        val (x, y) = checkNotNull(where(text, last)) { "\"$text\" is not on screen: ${texts()}" }
        m.tapPx(x, y); m.idle(settle)
    }

    /** One dock tap (design coordinates of slot [i], 0 = Home ... 7 = Settings). */
    fun dock(i: Int, settle: Long = SETTLE) { m.tapDesign(MonkeyHarness.DOCK_X, MonkeyHarness.DOCK_Y0 + MonkeyHarness.DOCK_STEP * i); m.idle(settle) }

    /**
     * Real time passes while the main looper runs and the virtual clock moves a frame a step. A `delay()` inside a Compose effect
     * waits in REAL time in this runtime (kotlinx's DefaultExecutor; see monkey/StandbyWakeTest), so the standby loop, the end of
     * the boot splash and a notice's timeout only move on with this.
     */
    fun pumpRealTime(ms: Long) {
        val end = System.nanoTime() + ms * 1_000_000
        while (System.nanoTime() < end) { Thread.sleep(PUMP_SLEEP_MS); m.idle(MonkeyHarness.FRAME_MS) }
    }

    /** Waits (real and virtual time) until [ok] holds, at most [ms] of real time; true when it did. */
    fun waitFor(ms: Long, ok: () -> Boolean): Boolean {
        val end = System.nanoTime() + ms * 1_000_000
        while (System.nanoTime() < end) { if (ok()) return true; Thread.sleep(PUMP_SLEEP_MS); m.idle(MonkeyHarness.FRAME_MS * 4) }
        return ok()
    }

    /** The window bounds (left, top, right, bottom) of the first node showing exactly [text]. */
    fun bounds(text: String): FloatArray? = nodes().firstOrNull { n ->
        n.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true
    }?.boundsInWindow?.let { floatArrayOf(it.left, it.top, it.right, it.bottom) }

    private fun bitmap(): Bitmap {
        val v = m.activity.window.decorView
        return Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888).also { v.draw(Canvas(it)) }
    }

    fun pixel(x: Int, y: Int): Int { val b = bitmap(); return b.getPixel(x, y).also { b.recycle() } }

    /**
     * The lit dock slot: the tile whose fill (a point inside it, clear of its icon and label) stands out from the dock's own
     * background just left of it. Null when none or more than one is lit (no dock, or nothing lit).
     */
    fun litSlot(): Int? {
        val b = bitmap()
        val lit = (0 until SLOTS).filter { i ->
            val y = DOCK_TILE_Y + DOCK_STEP * i + 42
            distance(b.getPixel(DOCK_TILE_X + 8, y), b.getPixel(DOCK_GUTTER_X, y)) > LIT_DISTANCE
        }
        b.recycle()
        return lit.singleOrNull()
    }

    private fun distance(a: Int, b: Int): Int =
        listOf(16, 8, 0).sumOf { sh -> kotlin.math.abs((a shr sh and 0xFF) - (b shr sh and 0xFF)) }

    companion object {
        /**
         * AndroidViewModelFactory keeps its first Application in a static: in a JVM that runs many tests, the ViewModel of a later
         * test got an EARLIER test's Application (and so that test's files folder: a crash record written for this test was never
         * found). A device has one Application per process; this puts the test back in that world.
         */
        fun freshViewModelFactory() {
            val type = androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory::class.java
            (type.declaredFields + (type.declaredClasses.flatMap { it.declaredFields.toList() }))
                .filter { java.lang.reflect.Modifier.isStatic(it.modifiers) && it.type == type }
                .forEach { it.isAccessible = true; it.set(null, null) }
        }

        const val SETTLE = 600L
        const val PUMP_SLEEP_MS = 40L
        const val SLOTS = 8
        const val DOCK_TILE_X = 1168 + 11
        const val DOCK_TILE_Y = 56 + 8 + 3
        const val DOCK_STEP = 91
        const val DOCK_GUTTER_X = 1168 + 5
        const val LIT_DISTANCE = 60
    }
}
