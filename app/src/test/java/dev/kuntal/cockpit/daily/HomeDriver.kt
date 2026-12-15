package dev.kuntal.cockpit.daily

import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import dev.kuntal.cockpit.monkey.MonkeyHarness

/**
 * The driver's eyes and finger for the everyday journeys (team home, QA B): what is written on screen and where (in design px, the
 * 1280 x 800 canvas), and taps on what the driver reads, the way the owner finds a control. Built on [MonkeyHarness], so every
 * journey runs through the real MainActivity.
 */
class HomeDriver(val m: MonkeyHarness) {
    /** One piece of text on screen and its box on the design canvas. */
    data class Seen(val text: String, val x0: Float, val y0: Float, val x1: Float, val y1: Float) {
        val cx get() = (x0 + x1) / 2
        val cy get() = (y0 + y1) / 2
    }

    private fun composeView(v: View): View? {
        if (v.javaClass.name.endsWith("AndroidComposeView")) return v
        if (v is ViewGroup) for (i in 0 until v.childCount) composeView(v.getChildAt(i))?.let { return it }
        return null
    }

    /** Window px -> design px (DesignCanvas: one uniform scale, centred). */
    private fun design(x: Float, y: Float): Pair<Float, Float> {
        val (ox, oy) = m.px(0f, 0f)
        val (ex, ey) = m.px(MonkeyHarness.DESIGN_W, MonkeyHarness.DESIGN_H)
        return (x - ox) / (ex - ox) * MonkeyHarness.DESIGN_W to (y - oy) / (ey - oy) * MonkeyHarness.DESIGN_H
    }

    /** Every text on screen, in drawing order, with its box. */
    fun seen(): List<Seen> {
        val root = composeView(m.activity.window.decorView) as RootForTest
        val out = mutableListOf<Seen>()
        fun walk(n: SemanticsNode) {
            n.config.getOrNull(SemanticsProperties.Text)?.forEach { t ->
                val b = n.boundsInWindow
                val (x0, y0) = design(b.left, b.top)
                val (x1, y1) = design(b.right, b.bottom)
                out += Seen(t.text, x0, y0, x1, y1)
            }
            n.children.forEach(::walk)
        }
        walk(root.semanticsOwner.unmergedRootSemanticsNode)
        return out
    }

    fun texts(): List<String> = seen().map { it.text }

    /** Whether the control that reads [text] is marked selected (a chip or segment), for "Settings agrees" checks. */
    fun selected(text: String): Boolean {
        val root = composeView(m.activity.window.decorView) as RootForTest
        var found = false
        fun marked(n: SemanticsNode?, up: Int): Boolean =
            n != null && up >= 0 && (n.config.getOrNull(SemanticsProperties.Selected) == true || marked(n.parent, up - 1))
        fun walk(n: SemanticsNode) {
            if (n.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true && marked(n, 3)) found = true
            n.children.forEach(::walk)
        }
        walk(root.semanticsOwner.unmergedRootSemanticsNode)
        return found
    }

    /** The colour (ARGB) the window shows at a design point. */
    fun pixel(x: Int, y: Int): Int {
        val v = m.activity.window.decorView
        val b = android.graphics.Bitmap.createBitmap(v.width, v.height, android.graphics.Bitmap.Config.ARGB_8888)
        v.draw(android.graphics.Canvas(b))
        val (px, py) = m.px(x.toFloat(), y.toFloat())
        return b.getPixel(px.toInt(), py.toInt()).also { b.recycle() }
    }

    /** The last (topmost) text that reads exactly [text], or null. */
    fun find(text: String): Seen? = seen().lastOrNull { it.text == text }

    fun has(text: String) = seen().any { it.text == text }

    /** Taps the middle of the topmost [text] left of the dock (or anywhere, with [inDock]), as a finger would, then lets the app settle. */
    fun tap(text: String, settle: Long = SETTLE, inDock: Boolean = false) {
        val s = seen().lastOrNull { it.text == text && (inDock || it.x0 < DOCK_LEFT) } ?: error("no \"$text\" on screen: ${texts()}")
        tapAt(s.cx, s.cy, settle)
    }

    fun tapAt(x: Float, y: Float, settle: Long = SETTLE) { m.tapDesign(x, y); m.idle(settle) }

    fun settle(ms: Long = SETTLE) = m.idle(ms)

    /**
     * Lets time pass in steps until [cond] holds (true) or [maxMs] ran out (false). Some wall-clock time passes with each step too:
     * a coroutine delay inside Compose waits on the real clock in the test runtime, the looper's clock alone does not end it.
     */
    fun waitFor(maxMs: Long = WAIT_MS, step: Long = STEP_MS, cond: () -> Boolean): Boolean {
        var waited = 0L
        while (!cond()) {
            if (waited >= maxMs) return false
            Thread.sleep(step / REAL_SHARE); m.idle(step); waited += step
        }
        return true
    }

    /** Taps [text] and waits (up to [maxMs]) for [expect] to be on screen; false if it never came. */
    fun tapAndSee(text: String, expect: String, maxMs: Long = WAIT_MS): Boolean { tap(text, MonkeyHarness.FRAME_MS * 2); return waitFor(maxMs) { has(expect) } }

    /**
     * Real time passing too: the overlay host's expiry wait is a coroutine delay that, in the test runtime, follows the wall clock
     * as well as the looper's virtual clock.
     */
    fun waitReal(maxMs: Long, cond: () -> Boolean): Boolean {
        val end = System.nanoTime() + maxMs * NS_PER_MS
        while (!cond()) {
            if (System.nanoTime() > end) return false
            Thread.sleep(REAL_STEP_MS); m.idle(MonkeyHarness.FRAME_MS * 2)
        }
        return true
    }

    /** The quick panel, opened by a tap on the middle of the status bar, as the owner does. */
    fun openQuick() {
        repeat(3) {
            tapAt(QUICK_BAR_X, QUICK_BAR_Y)
            if (quickOpen()) return
        }
        error("the quick panel never opened: ${texts()}")
    }

    fun quickOpen() = has("Brightness") && has("Edit Home")

    /** Which screen the driver is looking at, from the words only that screen shows. */
    fun screen(): String {
        val t = texts().toSet()
        return SCREENS.firstOrNull { (_, words) -> words.all { it in t } }?.first ?: "unknown: $t"
    }

    /** The volume figure in the status bar (the number right of the speaker icon at the top right). */
    fun statusVolume(): String = seen().filter { it.y1 <= MonkeyHarness.STATUS_H && it.x0 > STATUS_READOUTS_X && it.text.all(Char::isDigit) }
        .maxByOrNull { it.x0 }?.text ?: error("no volume in the status bar: ${seen().filter { it.y1 <= MonkeyHarness.STATUS_H }}")

    companion object {
        const val SETTLE = 400L
        const val WAIT_MS = 3_000L
        const val STEP_MS = 100L
        const val REAL_STEP_MS = 40L
        const val REAL_SHARE = 4
        const val NS_PER_MS = 1_000_000L
        const val QUICK_BAR_X = 600f
        const val QUICK_BAR_Y = 28f
        const val STATUS_READOUTS_X = 1000f
        const val DOCK_LEFT = 1168f

        /** The words each screen shows and no other does (checked in order: the more specific first). */
        val SCREENS: List<Pair<String, List<String>>> = listOf(
            "Settings > Home" to listOf("Big tiles", "Original layout"),
            "Home" to listOf("Shortcuts", "Edit Home ›"),
        )
    }
}
