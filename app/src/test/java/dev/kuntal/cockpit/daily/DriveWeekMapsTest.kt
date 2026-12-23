package dev.kuntal.cockpit.daily

import dev.kuntal.cockpit.data.NavState
import dev.kuntal.cockpit.monkey.MonkeyHarness
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode

/**
 * The map's findings from the everyday-drive tester (docs/teams/findings/drive.md 3, 4, 8, 13 and 19, with guard G-13), each the
 * tester's own test, brought here with its fix (team maps).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class DriveWeekMapsTest : DriveWeekRig() {
    @Before fun clean() = cleanRecords()

    @Test fun inATunnelTheMapSaysThePositionIsOld() {
        gpsOn()
        val d = drive("Split")
        fix(60f); startGuiding(); fix(60f); d.settle(1_000)
        assertTrue("guiding: ${d.texts()}", d.has("Turn left onto 100 Feet Road"))
        d.settle(40_000)                                                       // 40 s at 60 km/h without a fix: 660 m further on
        val told = d.texts().any { t -> Regex("GPS|signal|location", RegexOption.IGNORE_CASE).containsMatchIn(t) }
        assertTrue("the turn's distance is 40 s old and nothing says so: ${d.texts()}", told)
    }

    @Test fun parkedUndergroundTheSearchCanBeTyped() {
        gpsOn()
        val d = drive("Split")
        fix(25f); d.settle(1_000)                                               // down the ramp, the last fix before the basement
        d.settle(10 * 60_000L)                                                 // parked for ten minutes
        d.tap("Where to?")
        assertFalse("parked, yet: ${d.texts()}", d.has("Pull over to type"))
    }

    /** Parked a street away without End, the phone put away; the app is still alive when the driver is back three hours later. */
    @Test fun aRouteLeftOpenIsNotStillGuidedHoursLater() {
        gpsOn()
        val d = drive("Split")
        fix(20f); startGuiding(); fix(0f); d.settle(1_000)
        d.m.leave()
        repeat(18) { d.settle(10 * 60_000L) }
        assertTrue("the GPS has been on for three hours in the driver's pocket", gps.locationUpdateListeners.isEmpty())
        d.m.comeBack(); d.settle(1_000)
        assertFalse("a restart forgets a drive after two hours, this did not: ${d.texts()}", d.has("Toit Brewpub"))
    }

    @Test fun afterArrivingUndergroundTheGpsRests() {
        gpsOn()
        val d = drive("Split")
        fix(20f); arrive(); d.settle(1_000)
        assertTrue("${d.texts()}", d.has("You have arrived"))
        d.m.leave()                                                            // no fix ever comes in the basement
        d.settle(30 * 60_000L)
        assertTrue("half an hour after arriving the GPS is still held", gps.locationUpdateListeners.isEmpty())
    }

    @Test fun afterTheLastTurnTheCardDoesNotSayYouHaveArrived() {
        gpsOn()
        val d = drive("Split")
        fix(40f); startGuiding(); d.settle(1_500)
        fix(40f, lat = 12.9756 + 0.0012, lon = 77.6186); d.settle(1_000)                  // the left is behind, 670 m to go
        assertTrue("guiding: ${maps.nav.state.value}", maps.nav.state.value is NavState.Guiding)
        assertFalse("past the turn: ${d.texts()}", d.has("Turn left onto 100 Feet Road"))
        assertFalse("still on the way: ${d.texts()}", d.has("You have arrived"))
    }
}
