package dev.kuntal.cockpit.ui.voice

import dev.kuntal.cockpit.voice.core.Box
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Where Meg's run overlay sits on a screen of [width] x [height] pixels, while she works another app (ADR-0016): a pill across the top
 * centre with the app, the step and what she is doing, and its stop button at the pill's right end. Sizes are the 1280 x 800 design's,
 * scaled to the screen as Cockpit's own canvas is ([scale]), so the pill reads the same on the head unit and on the S24.
 * Pure: the stop button's own window (the only part that takes a touch) is placed from the same numbers as the drawing.
 */
data class ScreenRunLayout(val width: Int, val height: Int) {
    /** Design px to screen px: the largest 1280 x 800 that fits, as DesignCanvas does. */
    val scale: Float = min(width / DESIGN_W.toFloat(), height / DESIGN_H.toFloat())

    private fun px(design: Int) = (design * scale).roundToInt()

    /** The pill, in screen pixels. */
    val pill: Box get() {
        val w = px(PILL_W); val h = px(PILL_H)
        val left = (width - w) / 2
        return Box(left, px(TOP), left + w, px(TOP) + h)
    }

    /** The stop button, inside the pill's right end, in screen pixels. Its window is exactly this rectangle. */
    val stop: Box get() {
        val p = pill
        val inset = px(STOP_INSET)
        val w = px(STOP_W)
        return Box(p.right - inset - w, p.top + inset, p.right - inset, p.bottom - inset)
    }

    companion object {
        const val DESIGN_W = 1280
        const val DESIGN_H = 800
        const val PILL_W = 880
        const val PILL_H = 88
        const val TOP = 16
        const val STOP_W = 168
        const val STOP_INSET = 12

        /**
         * [target] (screen pixels, from the accessibility service) in the overlay's own pixels, given where the overlay's top left is
         * on the screen ([originX], [originY]: a window can start under the status bar or beside a cutout). Null when nothing is left
         * to draw.
         */
        fun toOverlay(target: Box?, originX: Int, originY: Int): Box? {
            if (target == null || target.empty) return null
            return Box(target.left - originX, target.top - originY, target.right - originX, target.bottom - originY)
        }
    }
}
