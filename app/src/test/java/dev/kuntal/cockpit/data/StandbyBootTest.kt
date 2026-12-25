package dev.kuntal.cockpit.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StandbyBootTest {
    @Test fun neverWhenOffOrMoving() {
        assertFalse(Standby.shouldSleep(99 * 60_000L, 0, 0.0))
        assertFalse(Standby.shouldSleep(99 * 60_000L, 5, 40.0))
    }
    @Test fun afterTheTimeoutWhenParked() {
        assertFalse(Standby.shouldSleep(4 * 60_000L + 59_000, 5, 0.0)); assertTrue(Standby.shouldSleep(5 * 60_000L, 5, 0.0)); assertTrue(Standby.shouldSleep(5 * 60_000L, 5, null))
    }
    @Test fun settingsChoicesAreLabelled() = assertEquals(listOf("Off", "5 min", "10 min", "30 min"), Standby.CHOICES.map { Standby.label(it) })
    @Test fun driftStaysSmallAndMoves() {
        val all = (0 until 16).map { Standby.driftPx(it) }
        assertTrue(all.all { (x, y) -> Math.abs(x) <= 6 && Math.abs(y) <= 6 }); assertTrue(all.toSet().size > 4)
        assertEquals(Standby.driftPx(3), Standby.driftPx(3 + 8))
    }
    @Test fun nightHoursDimTheClock() {
        assertTrue(Standby.isNight(21)); assertTrue(Standby.isNight(0)); assertTrue(Standby.isNight(5))
        assertFalse(Standby.isNight(6)); assertFalse(Standby.isNight(12)); assertFalse(Standby.isNight(19))
    }
    @Test fun bootTimelineIsMonotonicAndEndsAt3600() {
        var prev = 0f
        for (t in 0L..BootAnim.TOTAL_MS step 100) { val v = BootAnim.loadBar(t); assertTrue(v >= prev); prev = v }
        assertEquals(1f, BootAnim.oval(900), 0f); assertEquals(0f, BootAnim.welcome(1_000), 0f); assertEquals(1f, BootAnim.loadBar(BootAnim.TOTAL_MS), 0f)
        assertFalse(BootAnim.done(3_599)); assertTrue(BootAnim.done(3_600))
    }

    /** Night review L1: a drawn look's closed and open start-up pictures never both stand half see-through. */
    @Test fun oneStartUpPictureIsAlwaysSolidOnceTheClosedOneHasArrived() {
        for (t in 800L..BootAnim.TOTAL_MS step 10) {
            val most = maxOf(BootAnim.closed(t), BootAnim.opened(t))
            assertEquals("at $t ms", 1f, most, 1e-4f)
        }
        assertEquals(0f, BootAnim.closed(BootAnim.TOTAL_MS), 1e-4f)
        assertEquals(0f, BootAnim.opened(0), 1e-4f); assertEquals(1f, BootAnim.opened(BootAnim.TOTAL_MS), 1e-4f)
    }
}
