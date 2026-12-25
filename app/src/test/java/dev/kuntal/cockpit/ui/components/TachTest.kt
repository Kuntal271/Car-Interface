package dev.kuntal.cockpit.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

/** Night review L8: past the redline the lit arc turns to the warning colour; below it, it stays calm. */
class TachTest {
    private fun split(v: Float, red: Float) = litSplit(v, red).let { (a, b) -> listOf(a, b) }

    @Test fun belowTheRedlineAllCalm() = assertEquals(listOf(.5f, 0f), split(.5f, .8f))

    @Test fun pastTheRedlineThePartBeyondIsHot() {
        val (calm, hot) = litSplit(.9f, .8f)
        assertEquals(.8f, calm, 1e-5f); assertEquals(.1f, hot, 1e-5f)
    }

    @Test fun noRedlineOrBrokenValuesStayCalmAndInRange() {
        assertEquals(listOf(.95f, 0f), split(.95f, Float.NaN))
        assertEquals(listOf(0f, 0f), split(Float.NaN, .8f))
        litSplit(7f, .8f).let { (a, b) -> assertEquals(.8f, a, 1e-5f); assertEquals(.2f, b, 1e-5f) }
        assertEquals(listOf(0f, 0f), split(-1f, .8f))
    }

    /** Night review L24: the needle hid the numeral it pointed at; the one it lies across is drawn again on top. */
    @Test fun theNumeralUnderTheNeedleIsFound() {
        assertEquals(4, nearNumeral(4000f / 7000f, 7000f))
        assertEquals(0, nearNumeral(0f, 7000f))
        assertEquals(7, nearNumeral(1f, 7000f))
        assertEquals(null, nearNumeral(4500f / 7000f, 7000f))             // half way between 4 and 5: neither is covered
        assertEquals(null, nearNumeral(Float.NaN, 7000f))
        assertEquals(6, nearNumeral(6100f / 8000f, 8000f))
    }
}
