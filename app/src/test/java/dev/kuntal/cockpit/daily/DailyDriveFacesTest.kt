package dev.kuntal.cockpit.daily

import dev.kuntal.cockpit.monkey.MonkeyHarness
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode

/** C29: on Drive the other faces can be seen and reached: "Boost ›" on its card, a Cruise key; each opens its face. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class DailyDriveFacesTest : DailyBase() {
    @Test fun boostAndCruiseCanBeSeenAndOpened() {
        val d = drive("Drive")
        assertTrue("${d.texts()}", d.waitFor { d.has("Boost \u203A") && d.has("Cruise") })
        d.tap("Cruise")
        assertTrue("the Cruise face, with its tabs: ${d.texts()}", d.waitFor { d.has("Cluster") })
        d.tap("Cluster")
        assertTrue(d.waitFor { d.has("Boost \u203A") })
        d.tap("Boost \u203A")
        assertTrue("the Boost face: ${d.texts()}", d.waitFor { d.has("Cluster") && !d.has("Boost \u203A") })
    }
}
