package dev.kuntal.cockpit.ui.screens

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Night review L5: at a steady 99 to 100 the speed jumped between its two sizes. */
class SpeedSizeTest {
    @Test fun threeDigitSizeHoldsDownTo95() {
        var three = false
        val seen = listOf(98, 99, 100, 99, 97, 95, 99, 94, 99).map { three = threeDigits(it, three); three }
        assertTrue(seen == listOf(false, false, true, true, true, true, true, false, false))
        assertFalse(threeDigits(null, true))
        assertTrue(threeDigits(188, false))
    }
}
