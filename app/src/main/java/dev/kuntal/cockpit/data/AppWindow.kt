package dev.kuntal.cockpit.data

import kotlin.math.min
import kotlin.math.roundToInt

/** The launcher's chrome on the 1280 x 800 design canvas. Shell.kt draws the status bar and the dock from these numbers. */
object ShellFrame {
    const val W = 1280
    const val H = 800
    const val STATUS_BAR_H = 56
    const val DOCK_W = 112
    const val DOCK_X = W - DOCK_W
}

/** A rectangle in real screen pixels (what ActivityOptions.setLaunchBounds takes), right and bottom exclusive like android.graphics.Rect. */
data class PxRect(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width get() = right - left
    val height get() = bottom - top
}

/** Which part of the content area a window takes: all of it, or one side of the side-by-side view. */
enum class Pane { Content, Left, Right }

/** How a music or video app is opened: in a window over Cockpit's content area, or the plain full-screen launch. */
enum class LaunchStyle { Window, Fullscreen }

/**
 * Where YouTube Music / YouTube open (docs/INSTALL.md, "Music in a window"): a freeform window that covers exactly Cockpit's content
 * area, so the status bar and the dock stay visible around it. Pure: the screen size and the platform checks come in as arguments.
 */
object AppWindow {
    /** Smaller than this (a broken display size) is not worth a window: the plain launch is used instead. */
    const val MIN_SIDE = 200

    /**
     * The content area (below the status bar, left of the dock) in real pixels on a [screenW] x [screenH] display. The design canvas is
     * scaled uniformly and centred, exactly as DesignCanvas does it, so on a display that is not 16:10 the letterbox bars are left out.
     * Null when the display size is unusable.
     */
    fun contentBounds(screenW: Int, screenH: Int): PxRect? {
        if (screenW <= 0 || screenH <= 0) return null
        val s = min(screenW / ShellFrame.W.toFloat(), screenH / ShellFrame.H.toFloat())
        val bx = (screenW - ShellFrame.W * s) / 2f
        val by = (screenH - ShellFrame.H * s) / 2f
        val r = PxRect(
            left = bx.roundToInt(),
            top = (by + ShellFrame.STATUS_BAR_H * s).roundToInt(),
            right = (bx + ShellFrame.DOCK_X * s).roundToInt(),
            bottom = (by + ShellFrame.H * s).roundToInt(),
        )
        return r.takeIf { it.width >= MIN_SIDE && it.height >= MIN_SIDE }
    }

    /** The left app's share: it is usually the map, which needs the room; a player or a list reads fine in a narrower column. */
    const val LEFT_SHARE = 0.6f

    /** The gap between the two windows of the split view, in design pixels (scaled like the rest of the canvas). */
    const val GAP = 8

    /**
     * The part of [content] a window in [pane] takes. Left and Right split the content area [LEFT_SHARE] to the rest, with [GAP]
     * between them; null when that side would be narrower than [MIN_SIDE] (then the split view is not offered).
     */
    fun pane(content: PxRect, pane: Pane): PxRect? {
        if (pane == Pane.Content) return content
        val gap = (GAP * content.width / ShellFrame.DOCK_X.toFloat()).roundToInt()
        val cut = content.left + (content.width * LEFT_SHARE).roundToInt()
        val r = if (pane == Pane.Left) content.copy(right = cut - gap / 2) else content.copy(left = cut + (gap - gap / 2))
        return r.takeIf { it.width >= MIN_SIDE && it.height >= MIN_SIDE }
    }

    /**
     * The fallback table. A window only when the owner wants one ([enabled], Settings > Display), the system has freeform windows
     * ([freeformSupported]: the device feature, or `enable_freeform_support` set over adb) and the bounds are usable; every other case
     * is today's full-screen launch.
     */
    fun style(enabled: Boolean, freeformSupported: Boolean, bounds: PxRect?): LaunchStyle =
        if (enabled && freeformSupported && bounds != null) LaunchStyle.Window else LaunchStyle.Fullscreen
}
