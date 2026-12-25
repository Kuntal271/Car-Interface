package dev.kuntal.cockpit.ui.screens

import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import dev.kuntal.cockpit.vehicle.Pid
import org.junit.Assert.assertEquals
import org.junit.Test

/** The Hz column of Diagnostics: what it says, and that it is worked out again only when it says something else. */
class RateMeterTest {
    private val meter = RateMeter()
    private var ts = 0L
    private fun run(vararg gaps: Long) = gaps.forEach { ts += it; meter.update(ts) }

    @Test fun eachGroupHasItsShareOfTheRate() {
        assertEquals("\u2013", meter.text); assertEquals("\u2013", meter.of(Pid.RPM))
        run(82, 82, 82, 82)
        assertEquals(listOf("12 Hz", "12", "4", "1"), listOf(meter.text, meter.of(Pid.RPM), meter.of(Pid.MAP), meter.of(Pid.COOLANT_TEMP)))
        meter.update(null)
        assertEquals("the adapter is gone", listOf("\u2013", "\u2013"), listOf(meter.text, meter.of(Pid.RPM)))
    }

    @Test fun aRateThatOnlyWandersWorksNothingOutAgain() {
        run(82, 82, 82, 82)
        var times = 0
        val shown by derivedStateOf { times++; meter.text + meter.of(Pid.RPM) + meter.of(Pid.MAP) }
        assertEquals("12 Hz124", shown)
        repeat(30) { run(if (it % 2 == 0) 81 else 83); assertEquals("12 Hz124", shown) }
        assertEquals(1, times)
    }
}
