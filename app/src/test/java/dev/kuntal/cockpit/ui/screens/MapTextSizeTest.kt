package dev.kuntal.cockpit.ui.screens

import org.junit.Assert.assertTrue
import org.junit.Test

/** Night review M13: what the driver reads on the map is the largest small text there, never under the 18 sp floor. */
class MapTextSizeTest {
    @Test fun theTurnTheArrivalAndTheUnitAreLargeEnough() {
        assertTrue("the turn's words", TURN_SP >= 26 && TURN_SMALL_SP >= 22)
        assertTrue("distance and arrival larger than the name they sit under", TRIP_SUB_SP > TRIP_NAME_SP && TRIP_NAME_SP >= 18)
        assertTrue("km/h under the speed", SPEED_UNIT_SP >= 18)
    }
}
