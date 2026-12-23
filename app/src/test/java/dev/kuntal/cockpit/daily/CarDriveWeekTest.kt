package dev.kuntal.cockpit.daily

import dev.kuntal.cockpit.data.ClockFormat
import dev.kuntal.cockpit.data.FileFuelLog
import dev.kuntal.cockpit.data.FileTripStore
import dev.kuntal.cockpit.data.HomeLayout
import dev.kuntal.cockpit.data.HomeTile
import dev.kuntal.cockpit.data.MockTripStore
import dev.kuntal.cockpit.data.TripFmt
import dev.kuntal.cockpit.data.TripPoint
import dev.kuntal.cockpit.data.TripRecord
import dev.kuntal.cockpit.monkey.MonkeyHarness
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

/**
 * The car's part of the drive tester's week (docs/teams/findings/drive.md, findings 10, 14, 17 and 18): each test is the tester's,
 * brought over from claude/team-qa-drive with its fix.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class CarDriveWeekTest : DriveWeekRig() {
    @Before fun clean() = cleanRecords()

    /** Finding 10. A bumpy forecourt: the finger lands twice on Save within half a second. */
    @Test fun aDoubleTapOnSaveLogsOneFillUp() {
        lite()
        val d = drive("Trips")
        d.tap("Fuel log")
        assertTrue("${d.texts()}", d.waitFor { d.has("Save fill-up") })
        d.tap("Save fill-up", 150); d.tap("Save fill-up", 150)
        d.settle(1_000)
        assertEquals("one tank, one entry", 1, FileFuelLog(File(app.filesDir, "fuel.tsv")).all().size)
    }

    /** Finding 14. */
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

    /** Finding 17. The phone demo on the way to work: its made-up history must not hold a drive that has not happened yet. */
    @Test fun theDemoHistoryHasNoDriveFromLaterToday() {
        val zone = ZoneId.systemDefault()
        val morning = LocalDate.now().atTime(8, 15).atZone(zone).toInstant().toEpochMilli()
        val later = MockTripStore(morning, zone).all().filter { it.startMs > morning }.map { TripFmt.title(it.startMs, morning, zone) }
        assertEquals("listed at 08:15", emptyList<String>(), later)
    }

    /** Finding 18. */
    @Test fun theLiteSplashPromisesNoVehicleServices() {
        lite()
        val d = drive("Boot")
        assertFalse("Cockpit Lite reads nothing from the car: ${d.texts()}", d.texts().any { "vehicle" in it })
    }
}
