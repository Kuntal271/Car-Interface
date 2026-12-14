package dev.kuntal.cockpit.ui.shell

import dev.kuntal.cockpit.data.Overlay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * PM r2 N2: notices are drawn by the overlay layer. They stay visible while the quick panel is open (the panel raises its own) and
 * their band never overlaps a warning, a modal's button, the quick panel's card or Meg's caption (design px, x0 y0 x1 y1).
 */
class OverlayPlacementTest {
    @Test fun noticesStayWhileTheQuickPanelIsOpenToastsDoNot() {
        val shown = listOf(Overlay.Volume(3, 15), Overlay.Notice("Choose an OBD adapter in Settings first"))
        assertEquals(listOf(Overlay.Notice("Choose an OBD adapter in Settings first")), drawnOverlays(shown, quickOpen = true))
        assertEquals(shown, drawnOverlays(shown, quickOpen = false))
    }

    @Test fun theNoticeBandIsClearOfEverythingThatMatters() {
        val notice = intArrayOf(24, NOTICE_Y, 1144, NOTICE_Y + NOTICE_H)
        val keepClear = mapOf(
            "safety banner" to intArrayOf(24, 64, 1144, 140),
            "fuel / battery banner" to intArrayOf(24, 708, 1144, 776),
            "coolant OK" to intArrayOf(500, 620, 780, 700),
            "call buttons" to intArrayOf(656, 312, 1124, 388),
            "quick panel card (lowest position)" to intArrayOf(24, 152, 1144, 468),
            "Meg caption" to intArrayOf(0, 560, 1280, 800),
        )
        for ((name, r) in keepClear) assertFalse("notice overlaps the $name", overlaps(notice, r))
    }

    private fun overlaps(a: IntArray, b: IntArray) = a[0] < b[2] && b[0] < a[2] && a[1] < b[3] && b[1] < a[3]
}
