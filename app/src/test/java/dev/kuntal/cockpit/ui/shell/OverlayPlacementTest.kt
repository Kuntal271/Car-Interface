package dev.kuntal.cockpit.ui.shell

import dev.kuntal.cockpit.data.Overlay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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
            "call buttons" to intArrayOf(656, 312, 1124, 388),
            "quick panel card (lowest position)" to intArrayOf(24, 152, 1144, 468),
            "Meg caption" to intArrayOf(0, 560, 1280, 800),
        )
        for ((name, r) in keepClear) assertFalse("notice overlaps the $name", overlaps(notice, r))
        // the coolant card is modal and drawn after the notice band, so it and its OK cover a notice, never the other way round
    }

    /** Night review C27: Meg speaks the same alert in a caption from y 616, drawn over the card: nothing of the card is under it. */
    @Test fun theEngineHotCardAndItsOkAreClearOfMegAndTheBanner() {
        val card = COOLANT_CARD.toIntArray()
        assertFalse("under Meg's caption", overlaps(card, intArrayOf(0, MEG_BAND_Y, 1280, 800)))
        assertFalse("under the safety banner", overlaps(card, intArrayOf(24, 64, 1144, 140)))
        assertTrue("OK fits in the card", COOLANT_OK_H < card[3] - card[1] && COOLANT_OK_W < card[2] - card[0])
    }

    private fun overlaps(a: IntArray, b: IntArray) = a[0] < b[2] && b[0] < a[2] && a[1] < b[3] && b[1] < a[3]

    private companion object { const val MEG_BAND_Y = 616 }
}
