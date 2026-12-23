package dev.kuntal.cockpit.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The seam's timer: real time from the first route to arrival, standing time and the farthest reroute counted on the way. */
class DriveTimingTest {
    @Test fun aDriveAsItWent() {
        val t = DriveTiming()
        assertNull("nothing timed yet", t.arrived(0, false))
        t.started(nowMs = 1_000, wallMs = 5_000, routerSeconds = 600.0)
        t.fix(31_000, 10f)                              // moving
        t.fix(91_000, 0.2f)                             // a red light: 60 s standing
        t.rerouted(400.0); t.rerouted(150.0)
        val d = t.arrived(901_000, simulated = false)!!
        assertEquals(GuidedDrive(5_000, 600.0, 900.0, 60.0, 400.0, false), d)
        assertNull("timing stopped at arrival", t.arrived(1_000_000, false))
    }

    @Test fun aStoppedDriveIsForgotten() {
        val t = DriveTiming()
        t.started(0, 0, 600.0); t.forget()
        assertNull(t.arrived(600_000, false))
    }
}
