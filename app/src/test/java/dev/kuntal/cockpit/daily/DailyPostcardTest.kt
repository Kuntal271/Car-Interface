package dev.kuntal.cockpit.daily

import dev.kuntal.cockpit.monkey.MonkeyHarness
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode

/** C6: a finished drive turns over to its postcard and back, and the postcard names the drive's own stops. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class DailyPostcardTest : DailyBase() {
    @Test fun aDriveTurnsOverToItsPostcardAndBack() {
        val d = drive("Trips")
        assertTrue("${d.texts()}", d.waitFor { d.has("Postcard") && d.has("Average") })
        d.tap("Postcard")
        assertTrue("the postcard: ${d.texts()}", d.waitFor { d.has("Set off") && d.has("Arrived") && !d.has("Postcard") })
        assertTrue("its longest stop: ${d.texts()}", d.texts().any { it.startsWith("Longest stop") })
        d.tap("Figures")
        assertTrue("the figures again: ${d.texts()}", d.waitFor { d.has("Average") && !d.has("Set off") })
    }
}
