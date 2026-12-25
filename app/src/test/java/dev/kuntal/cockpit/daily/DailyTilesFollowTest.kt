package dev.kuntal.cockpit.daily

import dev.kuntal.cockpit.data.FileTripStore
import dev.kuntal.cockpit.data.HomeLayout
import dev.kuntal.cockpit.data.HomeTile
import dev.kuntal.cockpit.data.SpeedUnit
import dev.kuntal.cockpit.data.TripPoint
import dev.kuntal.cockpit.data.TripRecord
import dev.kuntal.cockpit.monkey.MonkeyHarness
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import java.io.File

/** S24: "switch to miles" while Home shows: the Last trip tile follows at once (it stayed in km until Home was left). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class DailyTilesFollowTest : DriveWeekRig() {
    @Test fun lastTripFollowsAChangeToMilesWithoutLeavingHome() {
        cleanRecords()
        val now = System.currentTimeMillis()
        FileTripStore(File(app.filesDir, "trips.tsv")).add(TripRecord(now - 3_600_000, now - 3_600_000, now - 1_800_000, 24.0, 48.0, 70.0, null, null, List(60) { TripPoint(40.0, null) }, emptyList()))
        settings { it.copy(demoData = false, home = HomeLayout(tiles = listOf(HomeTile.LastTrip, HomeTile.Radio, HomeTile.Maps))) }
        val d = drive("Home")
        assertTrue("${d.texts()}", d.waitFor { d.has("24.0") })
        settings { it.copy(speedUnit = SpeedUnit.MPH) }                     // as Meg does for "switch to miles"
        assertTrue("in miles now: ${d.texts()}", d.waitFor { d.has("14.9") })
    }
}
