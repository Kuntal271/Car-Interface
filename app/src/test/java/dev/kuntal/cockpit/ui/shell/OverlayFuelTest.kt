package dev.kuntal.cockpit.ui.shell

import dev.kuntal.cockpit.data.Overlay
import dev.kuntal.cockpit.data.OverlayQueue
import dev.kuntal.cockpit.data.OverlayWatch
import org.junit.Assert.assertEquals
import org.junit.Test

/** The host redraws the overlays only for the fuel reading that raises the warning: [OverlayWatch.fuel] must say so for exactly that one. */
class OverlayFuelTest {
    @Test fun onlyTheReadingThatRaisesTheWarningSaysSo() {
        val q = OverlayQueue()
        val w = OverlayWatch(q)
        val said = listOf(40.0, 12.4, null, Double.NaN, 11.9, 11.5, 14.0, 11.0, 15.2, 11.8).map { w.fuel(it, 0) }
        assertEquals(listOf(false, false, false, false, true, false, false, false, false, true), said)
        assertEquals(listOf<Overlay>(Overlay.LowFuel(12, null)), q.shown(0))
    }
}
