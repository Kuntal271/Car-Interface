package dev.kuntal.cockpit.daily

import dev.kuntal.cockpit.DebugHooks
import dev.kuntal.cockpit.SavedState
import dev.kuntal.cockpit.monkey.MonkeyHarness
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode

/**
 * An update installed while the old version was left on a screen the new one no longer has (the invented radio): Android hands the old
 * state to the new version, and reading that screen's name would crash it. State saved by another build is left unread.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class SavedByAnotherBuildTest : DailyBase() {
    private fun after(change: (android.os.Bundle) -> Unit): String? {
        val d = drive("Home")
        d.m.tapDesign(MonkeyHarness.DOCK_X, MonkeyHarness.DOCK_Y0 + MonkeyHarness.DOCK_STEP); d.settle()
        assertEquals("control: the dock's second slot", "Drive", DebugHooks.shown)
        d.m.processDeath(change); d.settle()
        return DebugHooks.shown
    }

    @Test fun theSameBuildCarriesOnWhereItWas() = assertEquals("Drive", after {})

    @Test fun whatAnOlderBuildSavedIsNotRead() {
        assertEquals("Home", after { it.putString(SavedState.BY, "1 0ld") })
        assertEquals("before builds were marked", "Home", after { it.remove(SavedState.BY) })
    }
}
