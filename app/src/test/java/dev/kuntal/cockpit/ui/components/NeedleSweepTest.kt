package dev.kuntal.cockpit.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Night review L19: the painted dial never swept when Drive first opened. */
class NeedleSweepTest {
    @Test fun sweepsToFullScaleAndBack() {
        assertEquals(0f, NeedleSweep.at(0), 0f)
        assertEquals(1f, NeedleSweep.at(NeedleSweep.UP_MS), 1e-4f)
        assertTrue(NeedleSweep.at(NeedleSweep.UP_MS / 2) in .5f..1f)
        assertTrue(NeedleSweep.at(NeedleSweep.UP_MS + NeedleSweep.DOWN_MS / 2) in .1f..1f)
        assertEquals(0f, NeedleSweep.at(NeedleSweep.TOTAL_MS), 0f)
        var last = 0f
        for (ms in 0L..NeedleSweep.UP_MS step 10) { val v = NeedleSweep.at(ms); assertTrue("rises at $ms", v >= last); last = v }
    }

    @Test fun oncePerProcessAndOnlyWhenAllowed() {
        NeedleSweep.forget()
        assertFalse(NeedleSweep.claim(false))
        assertTrue(NeedleSweep.claim(true))
        assertFalse(NeedleSweep.claim(true))
        NeedleSweep.forget()
    }
}
