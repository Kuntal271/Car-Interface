package dev.kuntal.cockpit.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Night C1: with an OBD adapter the GPS is held only when a trip opens; a fix from then is not where the car was left. */
class ParkingDrivenTest {
    private val start = LatLon(12.9716, 77.5946)
    private val stop = LatLon(13.05, 77.5946)

    @Test fun `a fix in the first minute and twenty minutes driven without one - the stop fix is the spot`() {
        val d = DrivingFix()
        d.note(25.0, start)
        repeat(20 * 60) { d.moved(40.0, 1_000) }                      // 20 minutes at 40 km/h, no fix
        assertEquals(stop, Parking.spot(d.take(), null, stop))
    }

    @Test fun `the last fix just before parking stays the spot - creeping into the space and walking away do not count`() {
        val d = DrivingFix()
        d.note(30.0, stop)
        repeat(20) { d.moved(30.0, 1_000) }                           // 170 m to the space
        repeat(300) { d.moved(5.0, 1_000) }                           // walking pace: not counted
        assertEquals(stop, d.take())
        assertNull("the next trip starts with none", d.take())
    }

    @Test fun `a new fix starts the count again`() {
        val d = DrivingFix()
        d.note(30.0, start)
        repeat(60) { d.moved(40.0, 1_000) }
        d.note(30.0, stop)
        assertEquals(stop, d.take())
    }
}
