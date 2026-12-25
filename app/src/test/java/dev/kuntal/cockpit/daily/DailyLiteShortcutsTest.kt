package dev.kuntal.cockpit.daily

import dev.kuntal.cockpit.monkey.MonkeyHarness
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode

/** Cockpit Lite's Home on a unit with none of the default apps: useful shortcuts, no "Not installed" (both Home faces share the row). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class DailyLiteShortcutsTest : DriveWeekRig() {
    @Test fun noNotInstalledOnAFreshLiteHome() {
        lite()
        val d = drive("Home")
        assertTrue("${d.texts()}", d.waitFor { d.has("Go home") })
        assertFalse("${d.texts()}", d.has("Not installed"))
    }
}
