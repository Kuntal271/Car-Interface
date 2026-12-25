package dev.kuntal.cockpit.daily

import android.content.Intent
import dev.kuntal.cockpit.data.FileTripStore
import dev.kuntal.cockpit.data.TripRecord
import dev.kuntal.cockpit.monkey.MonkeyHarness
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import java.io.File
import java.util.TimeZone
import kotlin.math.abs

/** Parked with Trips open, the unit asleep with its process kept: on a new day last night's drive is no longer "Today". */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class DailyNewDayTest : DailyBase() {
    private val before = TimeZone.getDefault()
    @After fun zone() = TimeZone.setDefault(before)

    /** The test cannot move the wall clock, so it moves the zone: it is [minute] minutes past midnight there now (over 1440: the next day). */
    private fun itIs(minute: Int) {
        val utc = (System.currentTimeMillis() / MS_PER_MIN % DAY_MIN).toInt()
        val at = Math.floorMod(BEDTIME - utc + HALF_DAY, DAY_MIN) - HALF_DAY + minute - BEDTIME
        TimeZone.setDefault(TimeZone.getTimeZone("GMT%s%02d:%02d".format(java.util.Locale.ROOT, if (at < 0) "-" else "+", abs(at) / 60, abs(at) % 60)))
    }

    @Test fun lastNightsDriveIsNotTodayInTheMorning() {
        itIs(BEDTIME)                                                          // 23:40
        val start = System.currentTimeMillis() - 60 * MS_PER_MIN
        FileTripStore(File(app.filesDir, "trips.tsv")).add(
            TripRecord(start, start, start + 30 * MS_PER_MIN, 18.0, 27.0, 61.0, null, null, emptyList(), emptyList()),
        )
        settings { it.copy(demoData = false) }
        val d = drive("Trips")
        fun today() = d.texts().any { it.startsWith("Today \u00B7") }
        assertTrue("${d.texts()}", d.waitFor { today() })
        itIs(BEDTIME + 40)                                                     // 00:20, Trips still open
        app.sendBroadcast(Intent(Intent.ACTION_TIME_TICK)); d.settle(500)
        assertFalse("yesterday's drive: ${d.texts()}", today())
    }

    private companion object {
        const val MS_PER_MIN = 60_000L
        const val DAY_MIN = 1_440
        const val HALF_DAY = 720
        const val BEDTIME = 23 * 60 + 40
    }
}
