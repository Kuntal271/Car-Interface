package dev.kuntal.cockpit.voice

import dev.kuntal.cockpit.voice.core.PhoneFormat
import org.junit.Assert.assertEquals
import org.junit.Test

class PhoneFormatTest {
    @Test fun mobilesGroupFiveFive() {
        assertEquals("+91 98765 43210", PhoneFormat.pretty("+919876543210"))
        assertEquals("+91 98765 43210", PhoneFormat.pretty("098765 43210"))
        assertEquals("+91 98765 43210", PhoneFormat.pretty("9876543210"))
    }

    @Test fun metroLandlinesKeepTheirTwoDigitCode() { assertEquals("+91 11 4000 1234", PhoneFormat.pretty("+911140001234"))   // 6-9 lead is always read as a mobile }

    @Test fun anythingElseIsLeftAlone() {
        assertEquals("+1 415 555 0100", PhoneFormat.pretty("+1 415 555 0100")); assertEquals("100", PhoneFormat.pretty("100"))
    }

    @Test fun volumeIsClampedToTheUnitsOwnScale() {
        val ctx = dev.kuntal.cockpit.voice.core.PlanContext(dev.kuntal.cockpit.voice.core.Lang.En, volumeMax = 15)
        val out = dev.kuntal.cockpit.voice.core.Planner.plan(dev.kuntal.cockpit.voice.core.MegCommand.Volume(level = 20), ctx)
        assertEquals("Volume 15.", (out as dev.kuntal.cockpit.voice.core.Outcome.Done).says)
    }
}
