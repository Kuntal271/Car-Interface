package dev.kuntal.cockpit.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Design round 2: the three default tiles read word / state / reason, and a tile with nothing behind it is drawn muted. */
class HomeCopyTest {
    @Test fun mapsSaysWhatTheTapDoes() {
        val m = HomeContent.EMPTY.maps
        assertEquals(listOf("Navigate", "Where to?", "Opens Maps"), listOf(m.value, m.title, m.subtitle))
        assertFalse(m.muted)
    }

    @Test fun radioWithoutARadioAppDoesNotShoutFm() {
        val r = HomeContent.EMPTY.radio
        assertTrue("the FM value is muted", r.muted)
        assertEquals("No radio app", r.title)
        assertFalse(HomeContent.RADIO_DEMO.muted)
    }

    @Test fun climateWithoutTheCanboxShowsAWordNotADash() {
        val c = HomeContent.live(HomeContent.EMPTY, null, null).climate
        assertEquals("A/C", c.value)
        assertTrue(c.muted)
        assertEquals("Not connected", c.title)
        val on = HomeContent.live(HomeContent.EMPTY, null, CanboxState(climate = Climate(acOn = true, setC = 22.0, fan = 3))).climate
        assertFalse("live climate is not muted", on.muted)
    }
}
