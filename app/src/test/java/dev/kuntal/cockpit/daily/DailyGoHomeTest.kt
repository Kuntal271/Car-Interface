package dev.kuntal.cockpit.daily

import dev.kuntal.cockpit.data.Destination
import dev.kuntal.cockpit.data.HomeLayout
import dev.kuntal.cockpit.data.HomeLink
import dev.kuntal.cockpit.data.LatLon
import dev.kuntal.cockpit.data.NavState
import dev.kuntal.cockpit.data.SavedKind
import dev.kuntal.cockpit.monkey.MonkeyHarness
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode

/**
 * PM item 21, Go home / Go to work on Home: one tap drives to the place saved on Cockpit's map, at once, on Cockpit's own map; with
 * none saved yet it opens the place search there, where Home is saved.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class DailyGoHomeTest : DriveWeekRig() {
    private val flat = Destination("Home", "HSR Layout, Bengaluru", LatLon(12.9116, 77.6389))

    private fun shortcuts() = settings { it.copy(home = HomeLayout().withLink(0, HomeLink.GoHome.name).withLink(1, HomeLink.GoWork.name)) }

    @Test fun goHomeDrivesToTheSavedHomeAtOnce() {
        gpsOn(); shortcuts()
        maps.nav.save(SavedKind.Home, flat)
        val d = drive("Home")
        fix(0f)
        d.tap("Go home")
        val st = maps.nav.state.value
        val to = (st as? NavState.Planning)?.to ?: (st as? NavState.Guiding)?.route?.to
            ?: (st as? NavState.Failed)?.to              // no internet in a test: asked for, and tried again on its own
        assertEquals("the route goes to the saved Home: $st", flat, to)
        assertTrue("on Cockpit's map: ${d.texts()}", d.has("to Home"))
    }

    @Test fun goToWorkWithNoWorkSavedOpensThePlaceSearch() {
        gpsOn(); shortcuts()
        maps.nav.save(SavedKind.Work, null)
        val d = drive("Home")
        d.tap("Go to work")
        assertEquals("nothing is driven to", NavState.Idle, maps.nav.state.value)
        assertTrue("the search, where Work is saved: ${d.texts()}", d.waitFor { d.has("Set work") })
    }
}
