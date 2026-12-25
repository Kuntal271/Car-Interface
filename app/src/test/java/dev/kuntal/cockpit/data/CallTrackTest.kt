package dev.kuntal.cockpit.data

import dev.kuntal.cockpit.data.CallPhase.Active
import dev.kuntal.cockpit.data.CallPhase.None
import dev.kuntal.cockpit.data.CallPhase.Ringing
import dev.kuntal.cockpit.data.CallTrack.Step
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The owner: "there should be no blockers when I tap call, the phone's app now blocks". */
class CallTrackTest {
    private val t = CallTrack()

    @Test fun `a call from Cockpit puts Cockpit back in front once it is up`() {
        t.at(0, None, front = true)
        t.placed("98", 100, front = true)
        assertEquals(Step.Nothing, t.at(350, None, front = false))        // the phone's screen is up, the call is not yet
        assertEquals(Step.Began, t.at(600, Active, front = false))
        assertEquals("98", t.line?.number)
        assertEquals(Step.Nothing, t.at(850, Active, front = false))
        assertEquals(Step.ComeBack, t.at(1_100, Active, front = false))
        assertEquals(Step.Nothing, t.at(1_350, Active, front = true))
    }

    @Test fun `the phone's screen rising again is answered again, but not for ever`() {
        t.placed("98", 0, front = true); t.at(100, Active, front = false)
        val back = (200L..60_000L step 250).filter { t.at(it, Active, front = false) == Step.ComeBack }
        assertEquals(CallTrack.MAX_TRIES, back.size)
        assertTrue("$back", back.zipWithNext().all { (a, b) -> b - a >= CallTrack.AGAIN_MS } && back.last() <= 100 + CallTrack.WINDOW_MS)
    }

    @Test fun `which SIM is the driver's to answer, however long it takes`() {
        t.placed("98", 0, front = true)
        for (ms in 250L..20_000L step 250) assertEquals(Step.Nothing, t.at(ms, None, front = false))
        assertEquals(Step.Began, t.at(20_250, Active, front = false))
        assertEquals(Step.ComeBack, t.at(21_000, Active, front = false))
    }

    @Test fun `a ringing phone is never covered, and answered it gives the screen back`() {
        t.at(0, None, front = true)
        for (ms in 1_000L..15_000L step 250) assertEquals(Step.Nothing, t.at(ms, Ringing, front = false))
        assertEquals(CallLine(Ringing), t.line)
        assertEquals(Step.Began, t.at(15_250, Active, front = false))
        assertEquals(Step.ComeBack, t.at(16_000, Active, front = false))
    }

    @Test fun `the call screen opened later by the driver stays`() {
        t.placed("98", 0, front = true); t.at(100, Active, front = true)
        for (ms in 1_000L..30_000L step 1_000) t.at(ms, Active, front = true)
        assertEquals(Step.Nothing, t.at(31_000, Active, front = false))
    }

    @Test fun `a call that began behind another app leaves that app alone`() {
        t.at(0, None, front = false)
        assertEquals(Step.Nothing, t.at(5_000, Active, front = false))
        assertEquals(Step.Nothing, t.at(6_000, Active, front = false))
        t.at(7_000, None, front = false)
        t.placed("98", 8_000, front = false)                                 // Meg over Maps
        assertEquals(Step.Nothing, t.at(8_500, Active, front = false))
        assertEquals(Step.Nothing, t.at(9_500, Active, front = false))
    }

    @Test fun `the end of a call clears it, and the next one knows nothing of its number`() {
        t.placed("98", 0, front = true); t.at(100, Active, front = true)
        t.at(5_000, None, front = true)
        assertNull(t.line); assertFalse(t.busy)
        t.at(6_000, Ringing, front = true)
        assertEquals(CallLine(Ringing), t.line)
    }

    @Test fun `a call that never came up is forgotten`() {
        t.placed("98", 0, front = true)
        t.at(1_000, None, front = true); assertTrue(t.busy)
        t.at(CallTrack.NEVER_RANG_MS + 1, None, front = true); assertFalse(t.busy)
    }
}
