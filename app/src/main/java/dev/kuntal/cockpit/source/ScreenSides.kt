package dev.kuntal.cockpit.source

import dev.kuntal.cockpit.voice.core.Box

/**
 * Where a blocked app shows beside the app in front (guard G-09): Cockpit opens apps side by side, so PhonePe in the other half is a
 * normal layout. A picture would take it in, and a tap by coordinates could land in it, so while one is on screen there is no
 * picture, and no tap at a point inside it.
 */
internal object ScreenSides {
    /** The boxes of app windows on screen whose app is in [blocked]. */
    fun blocked(windows: List<UiWindow>, blocked: Set<String>): List<Box> =
        windows.filter { it.type == WindowType.APP && !it.box.empty && it.root?.pkg in blocked }.map { it.box }

    fun inside(x: Int, y: Int, boxes: List<Box>): Boolean = boxes.any { x in it.left..it.right && y in it.top..it.bottom }
}
