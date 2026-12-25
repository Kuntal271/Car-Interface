package dev.kuntal.cockpit.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import kotlin.math.abs

/** Against published times (UTC): the mean month is up to 14 hours off a real one, about .02 of the month. */
class MoonTest {
    private fun at(iso: String) = Moon.phase(Instant.parse(iso).toEpochMilli())

    @Test fun knownFullMoons() {
        assertEquals(.5f, at("2024-01-25T17:54:00Z"), .025f)
        assertEquals(.5f, at("2025-03-14T06:55:00Z"), .025f)
        assertEquals(.5f, at("2025-10-07T03:48:00Z"), .025f)
    }

    @Test fun knownNewMoonsAndQuarters() {
        for (iso in listOf("2024-04-08T18:21:00Z", "2025-03-29T10:58:00Z")) at(iso).let { assertTrue("$it", minOf(it, abs(1 - it)) < .025f) }
        assertEquals(.25f, at("2025-01-06T23:56:00Z"), .03f)
        assertEquals(.75f, at("2025-01-21T20:31:00Z"), .03f)
    }

    @Test fun aClockThatWasNeverSetHasNoMoon() {
        assertFalse(Moon.known(0)); assertFalse(Moon.known(1_600_000_000_000)); assertTrue(Moon.known(1_766_600_000_000))
    }
}
