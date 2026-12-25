package dev.kuntal.cockpit.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Night findings S2, S3, S5: the screen stays on while driving, and only then. */
class KeepAwakeTest {
    private fun on(standby: Boolean = false, routed: Boolean = false, meg: Boolean = false, kmh: Double? = null, sim: Boolean = false, since: Long? = null) =
        KeepAwake.wanted(standby, routed, meg, kmh, sim, since)

    @Test fun whileARouteRunsOrMegIsUp() { assertTrue(on(routed = true)); assertTrue(on(meg = true)) }

    @Test fun whileMovingAndAtARedLight() {
        assertTrue(on(kmh = 40.0))
        assertTrue("stopped 40 s ago at a red light", on(kmh = 0.0, since = 40_000))
        assertFalse("parked 5 minutes ago", on(kmh = 0.0, since = KeepAwake.AFTER_MOVING_MS))
        assertFalse("never moved, nothing on", on())
    }

    @Test fun neverTheSimulatorsSpeedNorOnStandby() {
        assertFalse("a demo on a desk", on(kmh = 60.0, sim = true, since = 1_000))
        assertFalse(on(standby = true, routed = true, kmh = 60.0))
        assertFalse(KeepAwake.moving(60.0, simulated = true)); assertTrue(KeepAwake.moving(3.0, simulated = false))
    }
}
