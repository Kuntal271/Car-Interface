package dev.kuntal.cockpit.daily

import android.content.Context
import android.content.pm.PackageManager
import dev.kuntal.cockpit.data.ClockFormat
import dev.kuntal.cockpit.data.FileFuelLog
import dev.kuntal.cockpit.data.FileTripStore
import dev.kuntal.cockpit.data.FuelFill
import dev.kuntal.cockpit.data.HomeLayout
import dev.kuntal.cockpit.data.HomeTile
import dev.kuntal.cockpit.data.MockTripStore
import dev.kuntal.cockpit.data.NavState
import dev.kuntal.cockpit.data.SourceKind
import dev.kuntal.cockpit.data.TripFmt
import dev.kuntal.cockpit.data.TripPoint
import dev.kuntal.cockpit.data.TripRecord
import dev.kuntal.cockpit.monkey.MonkeyHarness
import dev.kuntal.cockpit.source.NavStore
import dev.kuntal.cockpit.ui.screens.SplitHost
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

/**
 * A week of drives through the real MainActivity, each test one journey of docs/teams/findings/drive.md. A test here fails until its
 * finding is fixed.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class DriveWeekTest : DriveWeekRig() {
    @Before fun clean() = cleanRecords()

    // ---- the tunnel, the car park ------------------------------------------------------------------------------------------------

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

    // ---- the jam on the way to the office ----------------------------------------------------------------------------------------

    @Test fun standbyNeverCoversARouteBeingGuided() {
        settings { it.copy(standbyMin = 5, source = SourceKind.ObdTcp, tcpHost = "") }      // no adapter answers: the GPS alone knows the car moves
        gpsOn()
        val d = drive("Split")
        fix(40f); startGuiding(); fix(40f); d.settle(1_000)
        repeat(12) { d.settle(30_000); fix(40f) }                              // six minutes at 40 km/h, no hand on the screen
        d.waitReal(LOOP_REAL_MS) { fix(40f); !d.has("Turn left onto 100 Feet Road") }
        assertTrue("guiding: ${maps.nav.state.value}", maps.nav.state.value is NavState.Guiding)
        assertTrue("the clock covers the next turn: ${d.texts()}", d.has("Turn left onto 100 Feet Road"))
    }

    /** The map open with no route: the clock stays away while the GPS says the car moves, and comes once it stands. */
    @Test fun standbyNeverCoversTheMapOfAMovingCar() {
        settings { it.copy(standbyMin = 5, source = SourceKind.ObdTcp, tcpHost = "") }
        gpsOn()
        val d = drive("Split")
        fix(40f); d.settle(1_000)
        repeat(12) { d.settle(30_000); fix(40f) }
        d.waitReal(LOOP_REAL_MS) { fix(40f); !d.has("Where to?") }
        assertTrue("the clock covers the map at 40 km/h: ${d.texts()}", d.has("Where to?"))
        repeat(12) { d.settle(30_000); fix(0f) }
        assertTrue("parked for six minutes: ${d.texts()}", d.waitReal(LOOP_REAL_MS) { fix(0f); d.has("Tap to wake") })
    }

    /** A look at Home on the way: its Maps tile is the only sign of the map there. */
    @Test fun homeKnowsThatARouteIsRunning() {
        gpsOn()
        val d = drive("Home")
        fix(40f); startGuiding(); fix(40f); d.settle(1_500)
        assertTrue("guiding: ${maps.nav.state.value}", maps.nav.state.value is NavState.Guiding)
        assertFalse("on the way to Toit, Home asks where to: ${d.texts()}", d.has("Where to?"))
    }

    // ---- parking and coming back -------------------------------------------------------------------------------------------------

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

    // ---- the unit loses power on the way -----------------------------------------------------------------------------------------

    @Test fun afterAPowerCutTheDriveGoesOnByItself() {
        gpsOn()
        // what OpenNav left on disk a minute before the power went
        NavStore(app.getSharedPreferences("opennav", Context.MODE_PRIVATE)) { System.currentTimeMillis() - 60_000 }.save(SplitHost.TO)
        val d = drive("Home")                                                  // the unit boots to Home
        repeat(5) { fix(50f); d.settle(1_000) }
        val told = d.texts().any { "Toit" in it }
        val on = gps.locationUpdateListeners.isNotEmpty()
        assertTrue("the drive to Toit is neither resumed (GPS on: $on) nor offered: ${d.texts()}", told || on)
    }

    // ---- fuel stop ---------------------------------------------------------------------------------------------------------------

    @Test fun theFirstFillUpIsNotNoFillUps() {
        lite()
        val now = System.currentTimeMillis()
        FileFuelLog(File(app.filesDir, "fuel.tsv")).add(FuelFill(now - 60_000, now - 60_000, 30.0, 3_200))
        val d = drive("Home")
        assertTrue("${d.texts()}", d.waitFor { d.has("Mileage") && !d.has("Loading") })
        d.settle(1_000)
        assertFalse("30 L was logged a minute ago: ${d.texts()}", d.has("No fill-ups yet"))
    }

    /** A bumpy forecourt: the finger lands twice on Save within half a second. */
    @Test fun aDoubleTapOnSaveLogsOneFillUp() {
        lite()
        val d = drive("Trips")
        d.tap("Fuel log")
        assertTrue("${d.texts()}", d.waitFor { d.has("Save fill-up") })
        d.tap("Save fill-up", 150); d.tap("Save fill-up", 150)
        d.settle(1_000)
        assertEquals("one tank, one entry", 1, FileFuelLog(File(app.filesDir, "fuel.tsv")).all().size)
    }

    // ---- looking at the drive afterwards -----------------------------------------------------------------------------------------

    @Test fun tripTimesFollowTheTwelveHourClock() {
        lite()
        val at = LocalDate.now().minusDays(1).atTime(18, 12).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val trip = TripRecord(at, at, at + 40 * 60_000L, 18.0, 27.0, 61.0, null, null, List(480) { TripPoint(30.0, null) }, emptyList())
        FileTripStore(File(app.filesDir, "trips.tsv")).add(trip)
        settings { it.copy(clock = ClockFormat.H12, home = HomeLayout(tiles = listOf(HomeTile.LastTrip, HomeTile.Radio, HomeTile.Maps))) }
        val d = drive("Trips")
        assertTrue("${d.texts()}", d.waitFor { d.texts().any { "12" in it && "·" in it } })
        assertEquals("times in 24 h with the 12 h clock chosen", emptyList<String>(), d.texts().filter { Regex("\\b18:\\d\\d").containsMatchIn(it) })
    }

    /** The phone demo on the way to work: its made-up history must not hold a drive that has not happened yet. */
    @Test fun theDemoHistoryHasNoDriveFromLaterToday() {
        val zone = ZoneId.systemDefault()
        val morning = LocalDate.now().atTime(8, 15).atZone(zone).toInstant().toEpochMilli()
        val later = MockTripStore(morning, zone).all().filter { it.startMs > morning }.map { TripFmt.title(it.startMs, morning, zone) }
        assertEquals("listed at 08:15", emptyList<String>(), later)
    }

    // ---- the first start ---------------------------------------------------------------------------------------------------------

    /** Android stops asking after two refusals: it answers "no" at once, with no dialog. The driver comes back the next day and taps. */
    @Test fun locationRefusedForGoodTheTapStillLeadsSomewhere() {
        lite()
        shadowOf(app).denyPermissions(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION)
        val d = drive("Home")
        assertTrue("${d.texts()}", d.waitFor { d.has("Tap to allow location") })
        d.tap("Tap to allow location")
        val ask = checkNotNull(shadowOf(d.m.activity).lastRequestedPermission)
        val no = IntArray(ask.requestedPermissions.size) { PackageManager.PERMISSION_DENIED }
        d.m.activity.onRequestPermissionsResult(ask.requestCode, ask.requestedPermissions, no)      // no dialog was shown
        d.settle(1_000)
        val settings = generateSequence { shadowOf(app).nextStartedActivity }.any { it.action == android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS }
        assertTrue("the tap did nothing the driver can see: ${d.texts()}", settings || d.texts().any { "Settings" in it && "ocation" in it })
    }

    /** The first question ever, closed with a tap beside it: nothing was refused, so the next tap asks again. */
    @Test fun locationQuestionClosedUnansweredIsAskedAgain() {
        lite()
        shadowOf(app).denyPermissions(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION)
        val d = drive("Home")
        assertTrue("${d.texts()}", d.waitFor { d.has("Tap to allow location") })
        d.tap("Tap to allow location")
        val ask = checkNotNull(shadowOf(d.m.activity).lastRequestedPermission)
        d.settle(2_000)                                                        // the question was on the screen
        val no = IntArray(ask.requestedPermissions.size) { PackageManager.PERMISSION_DENIED }
        d.m.activity.onRequestPermissionsResult(ask.requestCode, ask.requestedPermissions, no)
        d.settle(1_000)
        assertFalse("Android would ask again: ${d.texts()}", d.texts().any { "won't ask again" in it })
        shadowOf(app).clearNextStartedActivities()
        d.tap("Tap to allow location")
        assertTrue("asked again", shadowOf(d.m.activity).lastRequestedPermission !== ask)
        val settings = generateSequence { shadowOf(app).nextStartedActivity }.any { it.action == android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS }
        assertFalse("not sent to Android's settings", settings)
    }

    /** The first question ever takes a while to show on a slow unit, and the driver taps again: nothing may open over it. */
    @Test fun aSecondTapBeforeTheLocationQuestionShowsOpensNothing() {
        lite()
        shadowOf(app).denyPermissions(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION)
        val d = drive("Home")
        assertTrue("${d.texts()}", d.waitFor { d.has("Tap to allow location") })
        d.tap("Tap to allow location")
        val ask = checkNotNull(shadowOf(d.m.activity).lastRequestedPermission)
        shadowOf(app).clearNextStartedActivities()
        d.tap("Tap to allow location")
        val settings = generateSequence { shadowOf(app).nextStartedActivity }.any { it.action == android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS }
        assertFalse("Android's settings over its own question", settings)
        assertTrue("one question is enough", shadowOf(d.m.activity).lastRequestedPermission === ask)
        assertFalse("${d.texts()}", d.texts().any { "won't ask again" in it })
    }

    @Test fun theLiteSplashPromisesNoVehicleServices() {
        lite()
        val d = drive("Boot")
        assertFalse("Cockpit Lite reads nothing from the car: ${d.texts()}", d.texts().any { "vehicle" in it })
    }

    @Test fun approximateLocationOnlyIsNotTheSkysFault() {
        lite()
        shadowOf(app).denyPermissions(android.Manifest.permission.ACCESS_FINE_LOCATION)
        shadowOf(app).grantPermissions(android.Manifest.permission.ACCESS_COARSE_LOCATION)
        gps.setLocationEnabled(true)
        val d = drive("Home")
        d.settle(3_000)
        assertFalse("only approximate location is allowed, no sky will help: ${d.texts()}", d.has("It needs a clear view of the sky"))
    }

    private companion object { const val LOOP_REAL_MS = 12_500L }
}
