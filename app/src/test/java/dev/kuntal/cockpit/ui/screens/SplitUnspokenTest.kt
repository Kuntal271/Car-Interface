package dev.kuntal.cockpit.ui.screens

import dev.kuntal.cockpit.data.MockMediaSource
import dev.kuntal.cockpit.data.NavState
import dev.kuntal.cockpit.data.RouteProgress
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode

/** A unit that cannot speak the directions says so under the turn, while guided, unless the driver muted them. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [SPLIT_SDK], qualifiers = "w1280dp-h800dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class SplitUnspokenTest {
    @Test fun directionsThatCannotBeSpokenAreToldOnTheMap() {
        val h = SplitHost(media = MockMediaSource())
        fun told(): Boolean { h.idle(500); return h.texts().any { it.startsWith("Directions can't be spoken") } }
        h.fix.value = SplitHost.CAR
        h.voiceFailed.value = true
        assertFalse("not guided", told())
        val r = SplitHost.route()
        h.nav.state.value = NavState.Guiding(r, RouteProgress.of(r, SplitHost.CAR.at))
        assertTrue("${h.texts()}", told())
        h.shot(System.getProperty("splitShots").orEmpty(), "unspoken")
        h.voiceMuted.value = true
        assertFalse("muted: none wanted", told())
        h.voiceMuted.value = false
        assertTrue(told())
        h.voiceFailed.value = false
        assertFalse("spoken again", told())
        h.close()
    }
}
