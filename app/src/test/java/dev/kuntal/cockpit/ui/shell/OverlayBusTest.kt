package dev.kuntal.cockpit.ui.shell

import dev.kuntal.cockpit.data.Overlay
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The bus keeps the newest post per kind, and every host reads what it has not seen yet. Two hosts can exist at once (an activity
 * being rebuilt, a test's leftover activity): one host taking a post must not leave the other without it.
 */
class OverlayBusTest {
    @Test fun twoHostsBothGetABurstAndNothingIsDropped() {
        val a = OverlayBus.Cursor(); val b = OverlayBus.Cursor()
        a.take(); b.take()                                           // both up to date
        OverlayBus.post(Overlay.IncomingCall("Aarav", "A"))
        repeat(9) { OverlayBus.post(Overlay.Notice("notice $it")) }
        val expected = listOf(Overlay.IncomingCall("Aarav", "A"), Overlay.Notice("notice 8"))
        assertEquals(expected, a.take())
        assertEquals(expected, b.take())
        assertEquals(emptyList<Overlay>(), a.take())
    }
}
