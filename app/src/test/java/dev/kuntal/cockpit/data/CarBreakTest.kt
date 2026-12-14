package dev.kuntal.cockpit.data

import dev.kuntal.cockpit.vehicle.VehicleSample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import dev.kuntal.cockpit.ui.screens.speedAxisTop
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking

/** Team car's breaks: each test failed before its fix. */
class CarBreakTest {
    private fun s(t: Long, kmh: Double, boostKpa: Double? = null) =
        VehicleSample(tsMs = t, speedKmh = kmh, mapKpa = boostKpa?.let { it + 100.0 }, baroKpa = boostKpa?.let { 100.0 })

    // ---- 0-100: a crawl that joins the highway much later is not a run ------------------------------------------------

    @Test fun zeroTo100OfTwentyMinutesIsNotARun() {
        val z = ZeroTo100()
        z.accept(0, 0.0)
        var t = 0L
        var got: Double? = null
        for (sec in 1..1200) { t = sec * 1000L; got = got ?: z.accept(t, 50.0) }        // pulled out, twenty minutes of town
        for (k in 1..10) { t += 1000; got = got ?: z.accept(t, 50.0 + k * 6) }          // then onto the highway
        assertNull("a 20 minute 0-100 was recorded as $got s", got)
        assertNull("the running timer showed ${z.elapsedSec(t)} s", z.elapsedSec(t))
    }

    @Test fun zeroTo100AcrossAnAdapterGapIsNotARun() {
        val z = ZeroTo100()
        z.accept(0, 0.0); z.accept(500, 5.0); z.accept(1_000, 20.0)
        assertNull(z.accept(9_000, 105.0))                                                 // eight seconds of nothing, then 105
    }

    @Test fun aRealZeroTo100IsStillTimed() {
        val z = ZeroTo100()
        z.accept(0, 0.0)
        var r: Double? = null
        for (k in 1..12) r = r ?: z.accept(k * 1000L, k * 9.0)
        assertNotNull(r); assertTrue(r!! in 10.0..12.0)
    }

    @Test fun zeroTo100IgnoresNanSpeeds() {
        val z = ZeroTo100()
        z.accept(0, 0.0); z.accept(1_000, Double.NaN)
        assertEquals(ZeroTo100.Phase.Armed, z.phase)
    }

    @Test fun tripABestIgnoresACrawlThatLaterReaches100() {
        val t = TripTracker()
        t.accept(s(0, 0.0))
        var ts = 0L
        for (sec in 1..600) { ts = sec * 1000L; t.accept(s(ts, 40.0)) }
        for (k in 1..12) { ts += 1000; t.accept(s(ts, 40.0 + k * 6)) }
        assertNull(t.snapshot().zeroTo100Best)
    }

    @Test fun aNanBoostFirstDoesNotFreezeThePeak() {
        val t = TripTracker()
        t.accept(VehicleSample(0, mapKpa = Double.NaN, baroKpa = 100.0))
        t.accept(s(1_000, 10.0, boostKpa = 80.0))
        assertEquals(80.0, t.snapshot().peakBoostKpa!!, 1e-9)
    }

    // ---- saved trips -----------------------------------------------------------------------------------------------

    @Test fun aSingleGlitchedSpeedIsNotTheSavedTopSpeed() {
        val r = TripRecorder(wallNow = { 1_700_000_000_000 }, nextId = { 1 })
        var ts = 0L
        val done = mutableListOf<TripRecord>()
        for (sec in 0..120) { ts = sec * 1000L; r.accept(s(ts, if (sec == 60) 240.0 else 60.0))?.let(done::add) }
        for (sec in 1..200) r.accept(s(ts + sec * 1000L, 0.0))?.let(done::add)
        val trip = done.singleOrNull() ?: error("no trip")
        assertEquals(60.0, trip.topKmh, 0.0)
    }

    @Test fun damagedChartPointsAreDroppedNotDrawn() {
        val ok = TripRecord(5, 1_000, 61_000, 1.0, 60.0, 70.0, 0.5, null, listOf(TripPoint(10.0, 0.2, 900), TripPoint(20.0, null)), emptyList())
        val line = FileTripStore.encode(ok).replace("10.0,0.2,900", "NaN,Infinity,-5")
        val back = FileTripStore.decode(line) ?: error("whole trip lost for one bad point")
        assertEquals(listOf(TripPoint(20.0, null)), back.points)
    }

    // ---- round 1, data-layer QA ---------------------------------------------------------------------------------------

    @Test fun zeroTo100ArmedThenSeenAlreadyFastIsNotATime() {
        val z = ZeroTo100()
        z.accept(0, 0.0); z.accept(500, 0.0)
        assertNull(z.accept(10_500, 130.0))
        assertNull("was -5 s", z.accept(11_000, 131.0))
    }

    @Test fun fuelAverageCountsOnlyStretchesWithBothNumbers() {
        val m = FuelEstimate.Meter()
        m.add(0, 60.0, 6.0)
        for (i in 1..120) m.add(i * 1000L, 60.0, if (i % 2 == 0) 6.0 else null)
        assertEquals(10.0, m.avgLPer100()!!, 0.2)
        val none = FuelEstimate.Meter()
        for (i in 0..120) none.add(i * 1000L, 60.0, null)
        assertNull("no fuel figure at all read as 0.0 L/100 km", none.avgLPer100())
    }

    private val running = VehicleSample(0, rpm = 900.0, coolantC = 90.0, batteryV = 14.1, fuelPct = 50.0)

    @Test fun aMissingFuelReadingDoesNotEndTheLowFuelEpisode() {
        val a = CarAlerts()
        assertEquals(1, a.check(running.copy(fuelPct = 10.0), 0).size)
        a.check(running.copy(fuelPct = null), 1_000)
        assertTrue(a.check(running.copy(fuelPct = 10.0), CarAlerts.COOLDOWN_MS + 2_000).isEmpty())
    }

    @Test fun anOverheatThatStartsInsideTheCooldownIsSaidOnceItEnds() {
        val a = CarAlerts()
        val hot = running.copy(coolantC = 110.0)
        a.check(hot, 0); a.check(running.copy(coolantC = 99.0), 1_000); a.check(hot, 60_000)
        assertEquals(listOf(AlertKind.EngineHot), a.check(hot, CarAlerts.COOLDOWN_MS + 120_000).map { it.kind })
    }

    @Test fun faultCaptionsKeepAcronyms() {
        val said = CarAlerts().faults(listOf(Dtc("P0106", "MAP sensor range", DtcStatus.Stored, "", null)))!!.says
        assertTrue(said, said.contains("MAP sensor"))
        val misfire = CarAlerts().faults(listOf(Dtc("P0300", "Misfire detected", DtcStatus.Stored, "", null)))!!.says
        assertTrue(misfire, misfire.contains("misfire detected"))
    }

    @Test fun theParkingThatEndsATripIsNotItsLongestStop() {
        val r = TripRecorder({ 0 }, { 1 })
        var trip: TripRecord? = null
        for (t in 0..600) trip = trip ?: r.accept(s(t * 1000L, 60.0))
        for (t in 601..1000) trip = trip ?: r.accept(s(t * 1000L, 0.0))
        assertNotNull(trip)
        assertNull(trip!!.events.find { it.kind == TripEventKind.LongestStop })
    }

    @Test fun aLongestStopIsDatedWhenItHappened() {
        val r = TripRecorder({ 0 }, { 1 })
        var ts = 0L
        for (k in 0..300) { ts = k * 1000L; r.accept(s(ts, 60.0)) }
        for (k in 1..120) r.accept(s(ts + k * 1000L, 0.0))                // a two-minute stop at 300 s
        for (k in 121..400) r.accept(s(ts + k * 1000L, 50.0))
        val e = r.flush()!!.events.single { it.kind == TripEventKind.LongestStop }
        assertTrue("at ${e.atSec}", e.atSec in 299..302)
    }

    @Test fun aGlitchedFirstSampleIsNotTheTopAndDoesNotEatTheTrip() {
        val r = TripRecorder({ 0 }, { 1 })
        r.accept(VehicleSample(0, speedKmh = 240.0))
        for (t in 1..600) r.accept(VehicleSample(t * 1000L, speedKmh = 60.0))
        val trip = r.flush()!!
        assertEquals(60.0, trip.topKmh, 0.0)
        assertTrue(trip.distanceKm > 9.5)
    }

    @Test fun tripAAlsoDropsAGlitchedFirstSample() {
        val t = TripTracker()
        t.accept(s(0, 240.0))
        for (k in 1..60) t.accept(s(k * 1000L, 60.0))
        assertEquals(60.0, t.snapshot().topKmh, 0.0)
        assertTrue(t.snapshot().distanceKm > 0.9)
    }

    @Test fun nanRpmDoesNotCrashTheRecorder() {
        val r = TripRecorder({ 0 }, { 1 })
        r.accept(VehicleSample(0, speedKmh = 50.0, rpm = Double.NaN))
        r.accept(VehicleSample(1_000, speedKmh = 50.0, rpm = Double.POSITIVE_INFINITY))
    }

    @Test fun fillsWithNoKnownDistanceDoNotDragMileageDown() {
        val day = 86_400_000L
        val fills = listOf(FuelFill(1, 0, 30.0), FuelFill(2, day, 30.0), FuelFill(3, 2 * day, 30.0))
        val trip = TripRecord(9, day + 1_000, day + 3_600_000, 400.0, 50.0, 90.0, null, null, emptyList(), emptyList())
        assertEquals(13.33, FuelStats.of(fills, listOf(trip), 3 * day, ZoneId.of("UTC")).kmPerL!!, 0.05)
    }

    @Test fun southernZonesGetTheirOwnSeasons() {
        val z = ZoneId.of("Australia/Hobart")
        val t = ZonedDateTime.of(2026, 12, 21, 12, 0, 0, 0, z)
        assertTrue(Place.of(z, t).lat < 0)
        val mel = ZoneId.of("Australia/Melbourne")
        assertTrue(Place.of(mel, ZonedDateTime.of(2026, 12, 21, 12, 0, 0, 0, mel)).lat < 0)
    }

    @Test fun nanBoostLightsNothing() {
        val g = BoostBar.segments(Double.NaN)
        assertEquals(0, g.vacCount); assertEquals(0, g.litCount)
    }

    @Test fun fractionIsAlwaysZeroToOne() {
        assertEquals(0.0, Fmt.fraction(Double.NaN, 0.0, 1.0), 0.0)
        assertEquals(0.0, Fmt.fraction(3.0, 5.0, 5.0), 0.0)
        assertEquals(0.0, Fmt.fraction(Double.POSITIVE_INFINITY, 0.0, 1.0), 0.0)
    }

    @Test fun smallNegativesHaveNoSign() {
        assertEquals("0.0", Fmt.dec(-0.04, 1)); assertEquals("0.00", Fmt.dec(-0.001, 2)); assertEquals("-0.1", Fmt.dec(-0.06, 1))
        assertEquals("0", Fmt.dec(-0.4, 0))
    }

    @Test fun aSpeedingTipNeverSaysZeroMinutes() {
        val tip = DriveScore.of(DriveHabits(fastSec = 25), 3.0, 120).tip(SpeedUnit.KMH)
        assertTrue(tip, !tip.contains(" 0 min"))
    }

    @Test fun anUnknownEventKindLosesTheEventNotTheTrip() {
        val t = TripRecord(5, 1_000, 61_000, 1.0, 60.0, 70.0, null, null, emptyList(), listOf(TripEvent(TripEventKind.TopSpeed, "x", 3)))
        val back = FileTripStore.decode(FileTripStore.encode(t).replace("TopSpeed,", "Future,")) ?: error("trip lost")
        assertTrue(back.events.isEmpty())
    }

    @Test fun odometerFollowsTheUnit() {
        assertEquals("48,213", Fmt.odometer(48_213, SpeedUnit.KMH))
        assertEquals("29,958", Fmt.odometer(48_213, SpeedUnit.MPH))
    }

    @Test fun fanBarScalesToTheCarsOwnTopSpeed() {
        assertEquals(7, Climate.fanSegments(Climate(acOn = true, setC = 22.0, fan = 4, fanMax = 4), 7))
        assertEquals(0, Climate.fanSegments(Climate(acOn = true, setC = 22.0, fan = null), 7))
        assertEquals(0, Climate.fanSegments(Climate(acOn = true, setC = 22.0, fan = 3, fanMax = 0), 7))
    }

    @Test fun noRadarFrameIsNoReadingNotAllClear() = runBlocking {
        val src = object : CanboxSource { override fun states() = flowOf(CanboxState(doorsOpen = emptySet())) }
        assertEquals(listOf<Radar?>(null), CanboxRadar(src).readings().toList())
    }

    // ---- round 2: architect review --------------------------------------------------------------------------------------

    @Test fun aShortDamagedBurstIsNotTheSavedTop() {
        val r = TripRecorder({ 0 }, { 1 })
        var ts = 0L
        for (k in 0..200) { ts = k * 50L; r.accept(s(ts, 60.0)) }
        for (k in 1..4) r.accept(s(ts + k * 50L, 240.0))                    // 200 ms of garbage at 20 Hz
        for (k in 5..20_000) r.accept(s(ts + k * 50L, 60.0))
        assertEquals(60.0, r.flush()!!.topKmh, 0.0)
    }

    @Test fun aBadReadingAfterAGapIsNotTheTop() {
        val r = TripRecorder({ 0 }, { 1 })
        for (k in 0..300) r.accept(s(k * 1000L, 60.0))
        r.accept(s(310_000, 240.0))                                         // ten seconds of nothing, then a damaged reading
        for (k in 311..600) r.accept(s(k * 1000L, 60.0))
        val trip = r.flush()!!
        assertEquals(60.0, trip.topKmh, 0.0)
        assertTrue("no distance across the gap at 240: ${trip.distanceKm}", trip.distanceKm < 9.9)
    }

    @Test fun tripATopIsNotALoneUncheckedReading() {
        val t = TripTracker()
        t.accept(s(0, 240.0))
        assertEquals(0.0, t.snapshot().topKmh, 0.0)
    }

    @Test fun chartTicksAreRound() {
        for (u in SpeedUnit.entries) for (top in listOf(0.0, 90.0, 151.0, 199.0, 260.0, 1e9, Double.NaN)) {
            val a = speedAxisTop(top, u)
            assertEquals("axis $a", 0, a % 30)
            assertTrue(a >= Units.speed(top.takeIf { it.isFinite() && it < 400 } ?: 0.0, u) || a == (if (u == SpeedUnit.MPH) 180 else 300))
        }
    }

    @Test fun lastFillMileageIsTheLatestFillsOrNothing() {
        val day = 86_400_000L
        val fills = listOf(FuelFill(1, 0, 30.0, odoKm = 1_000), FuelFill(2, day, 30.0, odoKm = 1_400), FuelFill(3, 2 * day, 30.0))
        assertNull(FuelStats.of(fills, emptyList(), 3 * day, ZoneId.of("UTC")).lastKmPerL)
    }

    @Test fun freezeFrameBoostIsGauge() {
        assertEquals(-13.3, FreezeFrame(1_900, 52, 90, 31, 88, 0.0).boostKpa, 0.01)
    }

    @Test fun aRadarFrameWithExtraEntriesPointsAtARealSensor() {
        val r = Radar(List(9) { 0 }, List(9) { if (it == 8) 3 else 0 })
        assertNull(r.rearIndex)
        assertEquals(2, Radar(listOf(0, 1, 3, 0, 3), listOf(0, 0, 0, 0)).frontIndex)
    }

    // ---- round 3 ----------------------------------------------------------------------------------------------------------

    @Test fun aDamagedByteIsNotAListedZeroTo100Run() {
        val z = ZeroTo100()
        z.accept(0, 0.0); z.accept(500, 1.0); z.accept(1_000, 3.0)
        assertNull(z.accept(1_300, 200.0))
    }

    @Test fun aZeroTo100UnderThreeSecondsIsNotARun() {
        val z = ZeroTo100()
        z.accept(0, 0.0); z.accept(1_000, 50.0)
        assertNull(z.accept(1_500, 100.0))          // passes the rate check only if spread out; here it is 100 km/h per second
        val y = ZeroTo100()
        y.accept(0, 0.0); for (k in 1..4) y.accept(k * 500L, k * 25.0 - 0.1)
        assertNull("0-100 in about 2 s", y.accept(2_500, 101.0))
    }

    @Test fun smoothnessStartsAgainAfterAPause() {
        val sm = Smoothness()
        repeat(30) { sm.add(100.0) }
        sm.clear()
        repeat(30) { sm.add(0.0) }
        assertEquals(100, sm.score())
    }

    @Test fun radarSwitchedOffIsNoReading() = runBlocking {
        val on = dev.kuntal.cockpit.vehicle.canbox.CanboxReading(rearRadar = listOf(3, 3, 3, 3), rearRadarOn = true)
        val off = on.copy(rearRadarOn = false)
        val got = FrameCanboxSource(flowOf(on, off)).states().toList().map { it.radar }
        assertNotNull(got.first()); assertNull(got.last())
    }
}
