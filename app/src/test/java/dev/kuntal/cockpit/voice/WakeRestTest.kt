package dev.kuntal.cockpit.voice

import dev.kuntal.cockpit.voice.core.WakeRest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** "Hey Meg" rests only after ten whole minutes with nothing using the unit. */
class WakeRestTest {
    private val rest = WakeRest()
    private val min = 60_000L

    @Test fun tenMinutesUnusedAndNoSooner() {
        assertFalse(rest.rests(0, inUse = true))
        assertFalse(rest.rests(5 * min, inUse = false))
        assertFalse(rest.rests(14 * min, inUse = false))
        assertTrue(rest.rests(15 * min, inUse = false))
        assertTrue("and it goes on", rest.rests(600 * min, inUse = false))
    }

    @Test fun anyUseEndsItAndTheTenMinutesStartAgain() {
        rest.rests(0, inUse = false)
        assertTrue(rest.rests(10 * min, inUse = false))
        assertFalse(rest.rests(11 * min, inUse = true))
        assertFalse(rest.rests(12 * min, inUse = false))
        assertFalse(rest.rests(21 * min, inUse = false))
        rest.used()                                    // the driver called her: in use, whatever the screen says
        assertFalse(rest.rests(23 * min, inUse = false))
        assertTrue(rest.rests(33 * min, inUse = false))
    }
}
