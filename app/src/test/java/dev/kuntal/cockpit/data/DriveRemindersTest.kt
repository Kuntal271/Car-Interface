package dev.kuntal.cockpit.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** Backlog 7, the rule alone on a clock given in: one reading a second, as CarWatch feeds it. */
class DriveRemindersTest {
    private val r = DriveReminders()
    private var t = 0L
    private val said = mutableListOf<String>()

    /** [sec] seconds at [kmh] (null: no reading), one a second. */
    private fun run(sec: Int, kmh: Double?, limit: Int = 100, breakH: Int = 2, quiet: Boolean = false, unit: SpeedUnit = SpeedUnit.KMH) =
        repeat(sec) { t += 1_000; r.tick(t, kmh, limit, breakH, quiet, unit)?.let { said += it.says } }

    @Test fun overTheLimitForFiveSecondsIsSaidOnce() {
        run(60, 90.0); run(4, 105.0)
        assertEquals("four seconds: nothing yet", emptyList<String>(), said)
        run(120, 105.0)
        assertEquals(listOf("You're over 100."), said)
    }

    @Test fun againOnlyAfterFiveUnderAndFiveMinutes() {
        run(10, 110.0)
        run(60, 98.0); run(10, 110.0)
        assertEquals("98 is not 5 under, and a minute is not 5", 1, said.size)
        run(240, 90.0); run(10, 110.0)
        assertEquals("5 under and 5 minutes since: a new episode", 2, said.size)
        run(10, 90.0); run(10, 110.0)
        assertEquals("under again, but only 20 s since", 2, said.size)
    }

    /** Night round S50: a limit chosen mid-drive is its own; the old one's "said" does not keep the new one silent. */
    @Test fun aLimitLoweredWhileOverIsSaidForTheNewLimit() {
        run(10, 110.0, limit = 100)
        assertEquals(listOf("You're over 100."), said)
        run(10, 110.0, limit = 80)
        assertEquals(listOf("You're over 100.", "You're over 80."), said)
    }

    @Test fun aLimitRaisedWhileStillOverIsSaidForTheNewLimit() {
        run(10, 130.0, limit = 100)
        run(10, 130.0, limit = 120)
        assertEquals(listOf("You're over 100.", "You're over 120."), said)
        run(10, 110.0, limit = 120)
        assertEquals("under the new one: nothing more", 2, said.size)
    }

    @Test fun offByDefaultAndOffSaysNothing() {
        assertEquals(DrivingChoices.OFF, Settings().speedReminderKmh)
        run(60, 150.0, limit = DrivingChoices.OFF)
        assertEquals(emptyList<String>(), said)
    }

    @Test fun inMphTheLimitIsSaidInMph() {
        run(10, 100.0, limit = DrivingChoices.mphToKmh(50), unit = SpeedUnit.MPH)
        assertEquals(listOf("You're over 50."), said)
    }

    @Test fun aTurnOrACallHoldsItAndItIsSaidAfterIfStillTrue() {
        run(20, 110.0, quiet = true)
        assertEquals(emptyList<String>(), said)
        run(1, 110.0)
        assertEquals(listOf("You're over 100."), said)
        val r2 = DriveReminders(); var t2 = 0L; val said2 = mutableListOf<String>()
        fun run2(sec: Int, kmh: Double, quiet: Boolean) = repeat(sec) { t2 += 1_000; r2.tick(t2, kmh, 100, 2, quiet, SpeedUnit.KMH)?.let { said2 += it.says } }
        run2(20, 110.0, quiet = true); run2(5, 90.0, quiet = false)
        assertEquals("slowed down during the turn: nothing stale is said", emptyList<String>(), said2)
    }

    @Test fun twoHoursAtTheWheelIsABreakOncePerTwoHours() {
        run(2 * 3600 - 10, 60.0)
        assertEquals(emptyList<String>(), said)
        run(20, 60.0)
        assertEquals(listOf("Two hours of driving. A chai stop would do you good."), said)
        run(3600, 60.0)
        assertEquals("once per two hours", 1, said.size)
        run(3600, 60.0)
        assertEquals("Four hours of driving. A chai stop would do you good.", said.last())
    }

    @Test fun shortStopsCountTenMinutesStartsAgain() {
        run(3600, 60.0); run(9 * 60, 0.0); run(3600 - 9 * 60 + 5, 60.0)
        assertEquals("a nine-minute stop at the toll is still the same drive", 1, said.size)
        said.clear()
        run(10 * 60, 0.0); run(3600 + 50 * 60, 60.0)
        assertEquals("a chai stop of ten minutes started it again", emptyList<String>(), said)
    }

    @Test fun aDriveCutByARestartKeepsItsTime() {
        r.resume(110 * 60_000L)
        run(11 * 60, 60.0)
        assertEquals(listOf("Two hours of driving. A chai stop would do you good."), said)
    }

    /** The lead's case: said at 2 h, the engine off 5 min at a petrol pump, on again: silent until 4 h, in one process or across a restart. */
    @Test fun aPetrolStopDoesNotRepeatTheBreak() {
        run(2 * 3600 + 30, 60.0)
        assertEquals(1, said.size)
        run(5 * 60, null)                                                           // engine off: the adapter is silent
        run(2 * 3600 - 6 * 60, 60.0)
        assertEquals("same process: silent until 4 h", 1, said.size)

        val again = DriveReminders().apply { resume(2 * 3600_000L + 30_000, breakSaidAtMs = 2 * 3600_000L + 1_000) }
        var t2 = 0L; val said2 = mutableListOf<String>()
        fun drive(sec: Int) = repeat(sec) { t2 += 1_000; again.tick(t2, 60.0, 100, 2, false, SpeedUnit.KMH)?.let { said2 += it.says } }
        drive(2 * 3600 - 60)
        assertEquals("restarted at the pump: silent until 4 h", emptyList<String>(), said2)
        drive(120)
        assertEquals(listOf("Four hours of driving. A chai stop would do you good."), said2)
    }

    @Test fun afterARestartItIsNotTheGreeting() {
        r.resume(2 * 3600_000L + 60_000)                                            // past two hours, not said before the restart
        run(30, 0.0); run(50, 60.0)
        assertEquals("not within the car's first minute of moving", emptyList<String>(), said)
        run(15, 60.0)
        assertEquals(listOf("Two hours of driving. A chai stop would do you good."), said)
        assertTrue(r.breakSaidAtMs > 2 * 3600_000L)
    }

    @Test fun breakOffSaysNothing() {
        run(5 * 3600, 60.0, breakH = DrivingChoices.OFF)
        assertEquals(emptyList<String>(), said)
    }

    @Test fun googleMapsNextTurnIsNearInItsOwnWords() {
        for (d in listOf("150 m", "0.1 km", "400 ft", "0.05 mi")) assertTrue(d, DriveReminders.nearTurn(d))
        for (d in listOf("300 m", "1.2 km", "0.5 mi", "2,000 ft", null, "soon")) assertTrue("$d", !DriveReminders.nearTurn(d))
    }

    // ---- the storm -------------------------------------------------------------------------------------------------------------

    @Test fun spikesSayNothing() {
        repeat(200) { run(30, 80.0); run(1, 180.0); run(1, 255.0) }               // the GPS or the adapter, a reading at a time
        repeat(200) { run(3, 104.0); run(1, 96.0) }                                  // hovering at the limit, never 5 s over
        assertEquals(emptyList<String>(), said.filter { it.startsWith("You're") })
    }

    @Test fun aReadingThatJumpsAndStaysIsBelievedOnTheSecond() {
        run(60, 60.0); run(10, 112.0)                                               // the adapter came back from a gap at a new speed
        assertEquals(listOf("You're over 100."), said)
    }

    @Test fun aTunnelNeitherEndsNorStartsAnEpisode() {
        run(10, 110.0)
        assertEquals(1, said.size)
        run(240, null); run(10, 110.0)
        assertEquals("no reading for 4 min: not under the limit, the episode goes on", 1, said.size)
        val r2 = DriveReminders(); var t2 = 0L; var n = 0
        repeat(3) { t2 += 1_000; r2.tick(t2, 110.0, 100, 2, false, SpeedUnit.KMH) }
        repeat(120) { t2 += 1_000; if (r2.tick(t2, null, 100, 2, false, SpeedUnit.KMH) != null) n++ }
        assertEquals("3 s over then a tunnel: the tunnel does not finish the 5 s", 0, n)
    }

    @Test fun aTunnelInsideABreakCountsAsDriving() {
        run(3600, 60.0); run(5 * 60, null); run(3600 - 5 * 60 + 5, 60.0)
        assertEquals(1, said.size)
    }

    @Test fun midnightAndTheWallClockChangeNothing() {
        // the rule never reads the wall clock: a drive from 23:10 to 01:20 is 2 h 10 like any other
        run(2 * 3600 + 600, 60.0)
        assertEquals(1, said.size)
    }

    @Test fun aClockThatJumpsDoesNotSayAnything() {
        run(30, 60.0)
        t += 6 * 3600_000L; run(30, 60.0)                                           // forward six hours (the unit slept)
        t -= 3 * 3600_000L; run(30, 60.0)                                           // back three hours
        assertEquals("a jump is no drive: no break after a minute", emptyList<String>(), said)
    }

    @Test fun aRandomStormNeverSaysTheSameEpisodeTwiceOrABreakTooSoon() {
        val rnd = Random(7)
        var lastSpeed = Long.MIN_VALUE / 2
        repeat(20_000) {
            t += if (rnd.nextInt(500) == 0) rnd.nextLong(-60_000, 3_600_000) else 1_000
            val kmh = when (rnd.nextInt(10)) { 0 -> null; 1 -> rnd.nextDouble(0.0, 400.0); else -> rnd.nextDouble(60.0, 130.0) }
            r.tick(t, kmh, 100, 2, rnd.nextInt(20) == 0, SpeedUnit.KMH)?.let {
                if (it is DriveReminder.Speed) { assertTrue("two speed reminders within 5 min", t - lastSpeed >= DriveReminders.AGAIN_MS); lastSpeed = t }
            }
        }
    }
}
