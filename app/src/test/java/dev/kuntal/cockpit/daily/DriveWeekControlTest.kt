package dev.kuntal.cockpit.daily

import dev.kuntal.cockpit.data.FileFuelLog
import dev.kuntal.cockpit.data.SourceKind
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

/**
 * The same journeys as [DriveWeekTest] with the one thing changed that its finding is about. These pass: what fails there fails for
 * the finding, not because of how the rig drives the app.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class DriveWeekControlTest : DriveWeekRig() {
    @Before fun clean() = cleanRecords()

    @Test fun withNoRouteTheGpsRestsOnceCockpitIsLeft() {
        gpsOn()
        val d = drive("Split")
        fix(20f); d.settle(1_000)
        assertFalse("the map holds the GPS while it shows", gps.locationUpdateListeners.isEmpty())
        d.m.leave()
        d.settle(1_000)
        assertTrue("nobody needs it now", gps.locationUpdateListeners.isEmpty())
    }

    @Test fun standingWithAFreshFixTheSearchCanBeTyped() {
        gpsOn()
        val d = drive("Split")
        fix(25f); d.settle(1_000); fix(0f); d.settle(1_000)
        d.tap("Where to?")
        assertTrue("${d.texts()}", d.has("Search a place or address"))
    }

    @Test fun parkedWithNoRouteStandbyComes() {
        settings { it.copy(standbyMin = 5, source = SourceKind.ObdTcp, tcpHost = "") }
        gpsOn()
        val d = drive("Split")
        fix(0f); d.settle(1_000)
        repeat(12) { d.settle(30_000); fix(0f) }
        assertTrue("the standby clock: ${d.texts()}", d.waitReal(LOOP_REAL_MS) { d.has("Tap to wake") })
    }

    @Test fun oneTapOnSaveLogsOneFillUp() {
        lite()
        val d = drive("Trips")
        d.tap("Fuel log")
        assertTrue("${d.texts()}", d.waitFor { d.has("Save fill-up") })
        d.tap("Save fill-up"); d.settle(1_000)
        assertEquals(1, FileFuelLog(File(app.filesDir, "fuel.tsv")).all().size)
    }

    private companion object { const val LOOP_REAL_MS = 12_500L }
}
