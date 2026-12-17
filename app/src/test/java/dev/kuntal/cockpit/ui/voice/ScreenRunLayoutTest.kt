package dev.kuntal.cockpit.ui.voice

import dev.kuntal.cockpit.voice.core.Box
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Where the run overlay's pill and stop button sit, and where a target in screen pixels lands in the overlay. */
class ScreenRunLayoutTest {
    private fun inside(inner: Box, outer: Box) =
        inner.left >= outer.left && inner.right <= outer.right && inner.top >= outer.top && inner.bottom <= outer.bottom

    @Test fun onTheHeadUnitThePillIsTheDesignsOwnSize() {
        val l = ScreenRunLayout(1280, 800)
        assertEquals(1f, l.scale)
        assertEquals(Box(200, 16, 1080, 104), l.pill)
        assertTrue("the stop button is inside the pill", inside(l.stop, l.pill))
        assertEquals("the stop button's right edge is inset from the pill's", 1068, l.stop.right)
    }

    @Test fun onTheS24ItScalesWithTheShorterSideAndStaysCentred() {
        val l = ScreenRunLayout(2340, 1080)                      // Galaxy S24 in landscape
        assertEquals(1.35f, l.scale, 0.001f)
        val p = l.pill
        assertEquals("centred", 2340 - p.right, p.left)
        assertTrue("on screen", p.right <= 2340 && p.bottom <= 1080)
        assertTrue(inside(l.stop, p))
        assertTrue("the stop button is at least 56 design px tall to touch", (l.stop.bottom - l.stop.top) >= 56 * l.scale)
    }

    @Test fun aTargetLandsWhereItIsOnTheScreenWhateverTheOverlaysOffset() {
        val target = Box(400, 300, 600, 380)
        assertEquals(target, ScreenRunLayout.toOverlay(target, 0, 0))
        assertEquals("a window that starts under a 48 px status bar", Box(400, 252, 600, 332), ScreenRunLayout.toOverlay(target, 0, 48))
        assertEquals("beside a 90 px cutout", Box(310, 300, 510, 380), ScreenRunLayout.toOverlay(target, 90, 0))
    }

    @Test fun noTargetOrAnEmptyOneDrawsNothing() {
        assertNull(ScreenRunLayout.toOverlay(null, 0, 0))
        assertNull(ScreenRunLayout.toOverlay(Box(10, 10, 10, 50), 0, 0))
    }
}
