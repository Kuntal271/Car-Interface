package dev.kuntal.cockpit.ui.screens

import org.junit.Assert.assertTrue
import org.junit.Test

/** Night review M20: in India a U-turn is made at the median, to the right: the arrow comes back down in the right half. */
class UTurnArrowTest {
    @Test fun theHeadIsInTheRightHalf() = assertTrue(uTurnHeadX(100f) > 50f)
}
