package dev.kuntal.cockpit.data

import dev.kuntal.cockpit.vehicle.VehicleSample
import dev.kuntal.cockpit.voice.core.DriveHabit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

/** The drive score: what counts as a hard stop, how points are lost, and that old trips without counts stay unscored. */
class DriveScoreTest {
    private val zone = ZoneId.of("Asia/Kolkata")

    @Test fun aCleanDriveScoresFull() {
        val s = DriveScore.of(DriveHabits(), 40.0, 3_600)
        assertEquals(100, s.total)
        assertEquals("Smooth", s.grade)
        assertNull(s.worst)
        assertEquals("Smooth drive. No points lost.", s.tip(SpeedUnit.KMH))
    }

    @Test fun hardStopsCostPerTenKilometres() {
        // 3 hard stops over 30 km: 1 per 10 km, 6 points
        val s = DriveScore.of(DriveHabits(hardBrakes = 3), 30.0, 3_600)
        assertEquals(94, s.total)
        assertEquals(DriveHabit.Braking, s.worst?.habit)
        assertEquals("Brake a little earlier. 3 hard stops cost 6 points.", s.tip(SpeedUnit.KMH))
        // a short trip counts as 5 km, so one stop on 1 km is not ten per 10 km
        assertEquals(88, DriveScore.of(DriveHabits(hardBrakes = 1), 1.0, 600).total)
    }

    @Test fun eachHabitHasACap() {
        val s = DriveScore.of(DriveHabits(hardBrakes = 99, hardStarts = 99, idleSec = 3_600, fastSec = 3_600), 10.0, 3_600)
        assertEquals(35, s.loss(DriveHabit.Braking).points)
        assertEquals(25, s.loss(DriveHabit.Starts).points)
        assertEquals(20, s.loss(DriveHabit.Idling).points)
        assertEquals(0, s.total.coerceAtLeast(0))
        assertEquals("Rough", s.grade)
    }

    @Test fun idlingBeyondATenthAndTimeOverTheMark() {
        // 20 % idling: 10 points; 6 of the 48 moving minutes over 120: 13 points (12.5 rounds up)
        val s = DriveScore.of(DriveHabits(idleSec = 720, fastSec = 360), 50.0, 3_600)
        assertEquals(10, s.loss(DriveHabit.Idling).points)
        assertEquals(13, s.loss(DriveHabit.Speed).points)
        assertEquals("Ease off above 75 mph. 6 min cost 13 points.", s.tip(SpeedUnit.MPH))
    }

    @Test fun damagedFiguresDoNotBreakIt() {
        val s = DriveScore.of(DriveHabits(idleSec = 10_000, fastSec = 10_000), Double.NaN, 0)
        assertTrue(s.total in 0..100)
    }

    @Test fun habitsSurviveTheFileAndOldLinesStayUnscored() {
        val t = MockTripStore.synth(7, 1_700_000_000_000, 600, 5.0, 30.0, 60.0, 1).copy(demo = false, habits = DriveHabits(2, 1, 60, 30))
        val line = FileTripStore.encode(t)
        assertEquals(DriveHabits(2, 1, 60, 30), FileTripStore.decode(line)?.habits)
        val old = line.substringBeforeLast('\t')
        val back = FileTripStore.decode(old)
        assertNotNull(back)
        assertNull(back?.habits)
        assertNull(DriveScore.of(back!!))
        assertNull(DriveHabits.decode("1,2,x,4"))
        assertNull(DriveHabits.decode("1,2,-3,4"))
        assertNull(DriveHabits.decode("1,2,3"))
    }

    @Test fun theRecorderCountsHardStopsOnceAndStartsAndIdling() {
        val r = TripRecorder(wallNow = { 1_700_000_000_000 }, nextId = { 1 })
        var t = 0L
        fun at(kmh: Double, rpm: Double = 1_500.0) = r.accept(VehicleSample(tsMs = t, speedKmh = kmh, rpm = rpm)).also { t += 500 }
        // pull away hard: 0 -> 60 in 4 s (15 km/h per second), then cruise for a few km
        for (i in 0..8) at(i * 7.5)
        repeat(400) { at(60.0) }
        // a hard stop: 60 -> 0 in 3 s (20 km/h per second), sampled twice a second: one stop, not three
        for (i in 1..6) at(60.0 - i * 10.0)
        // standing 60 s with the engine running, then 60 s with start-stop (rpm 0)
        repeat(120) { at(0.0) }
        repeat(120) { at(0.0, rpm = 0.0) }
        // and away gently
        for (i in 1..20) at(i * 2.0)
        repeat(400) { at(40.0) }
        val trip = r.flush()
        val h = trip!!.habits!!
        assertEquals(1, h.hardBrakes)
        assertEquals(1, h.hardStarts)
        assertEquals("a minute at a light with the engine on is traffic, not idling (night C24)", 0, h.idleSec)
        assertEquals(0, h.fastSec)
        assertNotNull(DriveScore.of(trip!!))
    }

    /** Night C24: an hour with 42 stops of 30 s costs nothing; five of 170 s cost about 14 points. */
    @Test fun onlyLongStopsCountAsIdling() {
        fun hour(stops: Int, stopSec: Int): DriveScore {
            val r = TripRecorder(wallNow = { 1_700_000_000_000 }, nextId = { 1 })
            var t = 0L
            fun at(kmh: Double) { r.accept(VehicleSample(tsMs = t, speedKmh = kmh, rpm = if (kmh > 0) 2_000.0 else 800.0)); t += 500 }
            val drive = (3_600 - stops * stopSec) / stops
            repeat(stops) { repeat(drive * 2) { at(40.0) }; for (i in 1..8) at(40.0 - i * 5.0); repeat(stopSec * 2) { at(0.0) }; for (i in 1..8) at(i * 5.0) }
            repeat(120) { at(40.0) }
            return DriveScore.of(r.flush()!!)!!
        }
        assertEquals(0, hour(42, 30).losses.first { it.habit == DriveHabit.Idling }.points)
        assertEquals(14.0, hour(5, 170).losses.first { it.habit == DriveHabit.Idling }.points.toDouble(), 3.0)
    }

    /** Night C41: moving the car 300 m leaves the last real drive's score where it was; scores weigh by distance. */
    @Test fun aHopIsNotScoredAndScoresWeighByDistance() {
        fun t(id: Long, km: Double, brakes: Int, startMs: Long) =
            TripRecord(id, startMs, startMs + (km / 40 * 3_600_000).toLong() + 60_000, km, 40.0, 60.0, null, null, emptyList(), emptyList(), habits = DriveHabits(brakes, 0, 0, 0))
        val now = 1_765_000_000_000L
        val drive = t(1, 20.0, 0, now - 3_600_000)
        val hop = t(2, 0.3, 1, now - 600_000)
        assertEquals(null, DriveScore.of(hop))
        val facts = DriveScore.facts(listOf(hop, drive), now, java.time.ZoneId.of("Asia/Kolkata"))!!
        assertEquals("the 20 km drive's score stands", DriveScore.of(drive)!!.total, facts.score)
        val long = t(3, 60.0, 0, now - 7_200_000); val short = t(4, 3.0, 1, now - 5_000_000)
        assertEquals(100, DriveScore.of(long)!!.total); assertEquals(88, DriveScore.of(short)!!.total)
        assertEquals(99, DriveScore.average(listOf(long, short)))
    }

    @Test fun theStandstillThatEndsATripIsNotIdling() {
        val r = TripRecorder(wallNow = { 1_700_000_000_000 }, nextId = { 1 })
        var t = 0L
        var done: TripRecord? = null
        repeat(600) { done = done ?: r.accept(VehicleSample(tsMs = t, speedKmh = 50.0, rpm = 1_800.0)); t += 1_000 }
        repeat(TripRecorder.STOP_END_SEC + 5) { done = done ?: r.accept(VehicleSample(tsMs = t, speedKmh = 0.0, rpm = 800.0)); t += 1_000 }
        assertEquals(0, done?.habits?.idleSec)
    }

    @Test fun weekAverageAndWhatMegSays() {
        val now = 1_765_000_000_000L
        val a = MockTripStore.synth(1, now - 3_600_000, 1_800, 20.0, 40.0, 90.0, 1).copy(habits = DriveHabits())
        val b = MockTripStore.synth(2, now - 7_200_000, 1_800, 20.0, 40.0, 90.0, 2).copy(habits = DriveHabits(hardBrakes = 4))
        val old = MockTripStore.synth(3, now - 30L * 86_400_000, 1_800, 20.0, 40.0, 90.0, 3).copy(habits = DriveHabits(hardBrakes = 20))
        assertEquals(94 to 2, DriveScore.week(listOf(a, b, old), now, zone))
        val f = DriveScore.facts(listOf(a.copy(habits = null), b, old), now, zone)
        assertEquals(88, f?.score)
        assertEquals(DriveHabit.Braking, f?.worst)
        assertEquals(4, f?.worstCount)
        assertNull(DriveScore.facts(listOf(a.copy(habits = null)), now, zone))
    }

    @Test fun theHomeTile() {
        val now = 1_765_000_000_000L
        assertEquals("No scores yet", HomeTiles.driveScore(emptyList(), now, zone).title)
        val a = MockTripStore.synth(1, now - 3_600_000, 1_800, 20.0, 40.0, 90.0, 1).copy(habits = DriveHabits())
        val b = MockTripStore.synth(2, now - 7_200_000, 1_800, 20.0, 40.0, 90.0, 2).copy(habits = DriveHabits(hardBrakes = 4))
        val tile = HomeTiles.driveScore(listOf(a, b), now, zone)
        assertEquals("100", tile.value)
        assertEquals("Smooth drive", tile.title)
        assertEquals("Week average 94", tile.subtitle)
    }

    @Test fun demoTripsAreScored() {
        val trips = MockTripStore(1_765_000_000_000L, zone).all()
        assertTrue(trips.all { DriveScore.of(it) != null })
        assertTrue(trips.any { DriveScore.of(it)!!.total < 90 })
    }

    /** Cockpit Lite (GPS only, no engine speed): a drive with long stops loses nothing for idling it could not measure. */
    @Test fun aDriveWithoutEngineSpeedIsNotJudgedOnIdling() {
        val r = TripRecorder(wallNow = { 1_700_000_000_000 }, nextId = { 1 })
        var t = 0L
        fun at(kmh: Double) { r.accept(VehicleSample(tsMs = t, speedKmh = kmh)); t += 1_000 }
        repeat(300) { at(40.0) }
        repeat(600) { at(0.0) }                              // ten minutes at a standstill: engine on or off, nobody knows
        repeat(300) { at(40.0) }
        val trip = r.flush()!!
        val h = trip.habits!!
        assertEquals(false, h.rpm)
        val score = DriveScore.of(trip)!!
        assertEquals(0, score.loss(DriveHabit.Idling).points)
        assertEquals(false, score.loss(DriveHabit.Idling).measured)
        assertEquals(100, score.total)
        assertEquals("Based on braking, pull-aways and speed. Idling needs the engine's data.", score.basis)
        assertTrue("the tip never blames idling", !score.tip(SpeedUnit.KMH).contains("idl", ignoreCase = true))
    }

    @Test fun theSameDriveWithEngineSpeedIsJudgedOnIdlingAsBefore() {
        val h = DriveHabits(idleSec = 720, fastSec = 0)
        assertEquals(10, DriveScore.of(h, 50.0, 3_600).loss(DriveHabit.Idling).points)
        assertEquals("Based on braking, pull-aways, idling and speed.", DriveScore.of(h, 50.0, 3_600).basis)
    }

    @Test fun habitsWithoutEngineSpeedSurviveTheTripsFileAndOldLinesReadAsBefore() {
        val gps = DriveHabits(1, 2, 600, 30, rpm = false)
        assertEquals("1,2,600,30,gps", gps.encode())
        assertEquals(gps, DriveHabits.decode(gps.encode()))
        assertEquals(DriveHabits(1, 2, 600, 30), DriveHabits.decode("1,2,600,30"))
        assertEquals("1,2,600,30", DriveHabits(1, 2, 600, 30).encode())
        assertEquals(null, DriveHabits.decode("1,2,600,30,x"))
    }
}
