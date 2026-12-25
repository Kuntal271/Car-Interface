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
}
