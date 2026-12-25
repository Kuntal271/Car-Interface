package dev.kuntal.cockpit.voice.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Night round, M31: when the place and the weather are looked up again, and how old weather is told. */
class WorldMemoryTest {
    private val m = WorldMemory()
    private val rain = Weather(61, 24.0)
    private fun min(n: Int) = n * 60_000L

    @Test fun `a failed look-up is tried again after half a minute, a good one after a quarter of an hour`() {
        assertTrue(m.weatherDue(0))
        m.weatherTried(null, 0); m.placeTried("Hebbal", 0)
        assertFalse(m.weatherDue(29_000)); assertTrue(m.weatherDue(31_000))
        assertFalse("the place was found: only the weather is asked for again", m.placeDue(31_000))
        m.weatherTried(rain, 31_000)
        assertFalse(m.weatherDue(31_000 + min(14))); assertTrue(m.weatherDue(31_000 + min(15)))
    }

    @Test fun `after a success a failure still waits only half a minute`() {
        m.weatherTried(rain, 0); m.weatherTried(null, min(16))
        assertTrue(m.weatherDue(min(16) + 31_000))
        assertEquals("what was known stays", "Weather there now: Light rain, 24°C.", m.sentence(min(16)))
    }

    @Test fun `old weather is told with its age and very old not at all`() {
        m.placeTried("Hebbal", 0); m.weatherTried(rain, 0)
        assertEquals("The car is in Hebbal. Weather there now: Light rain, 24°C.", m.sentence(min(5)))
        assertEquals("The car is in Hebbal. Weather about 25 minutes ago: Light rain, 24°C.", m.sentence(min(25)))
        assertEquals("the car has left the place", "Weather about 40 minutes ago: Light rain, 24°C.", m.sentence(min(40)))
        assertEquals("", m.sentence(min(9 * 60)))
    }
}
