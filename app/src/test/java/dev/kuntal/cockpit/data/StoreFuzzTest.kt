package dev.kuntal.cockpit.data

import dev.kuntal.cockpit.voice.core.DueState
import dev.kuntal.cockpit.voice.core.ServiceItems
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.time.ZoneOffset
import kotlin.random.Random

/** The fuel, service and trip files as a hostile disk would leave them, and the maths on top of what they hold. */
class StoreFuzzTest {
    private val zone = ZoneOffset.UTC
    private val now = 1_765_000_000_000L
    private fun tmp(name: String) = File(Files.createTempDirectory("store").toFile(), name)

    private fun junkLine(rnd: Random): String {
        val cells = listOf("1", "-1", "0", "", "-", "NaN", "Infinity", "-Infinity", "1e309", "9223372036854775807", "99999999999", "30.5",
            "oil", "puc", "tyres", "nope", "\uFEFF1", "2\r", "\u0000", "😀", "3,200", " 7 ", "0x10")
        return List(rnd.nextInt(0, 8)) { cells[rnd.nextInt(cells.size)] }.joinToString(if (rnd.nextInt(8) == 0) "\t\t" else "\t")
    }

    @Test fun randomFuelFilesLoadSaneFillsAndSaneStats() {
        val rnd = Random(11)
        repeat(300) { round ->
            val f = tmp("fuel.tsv")
            f.writeText(List(rnd.nextInt(0, 30)) { junkLine(rnd) }.joinToString(if (rnd.nextBoolean()) "\n" else "\r\n"))
            val fills = FileFuelLog(f).all()
            for (x in fills) {
                assertTrue("round $round $x", x.litres.isFinite() && x.litres > 0 && x.litres <= 1_000)
                x.rupees?.let { assertTrue("round $round $x", it >= 0) }
                x.odoKm?.let { assertTrue("round $round $x", it >= 0) }
            }
            assertEquals("round $round: one fill per id", fills.size, fills.map { it.id }.distinct().size)
            val s = FuelStats.of(fills, emptyList(), now, zone)
            for (v in listOfNotNull(s.kmPerL, s.rupeesPerKm, s.lastKmPerL, s.lastPerLitre, s.kmSinceLast, s.monthLitres)) {
                assertTrue("round $round $s", v.isFinite() && v >= 0)
            }
            assertTrue("round $round $s", s.monthRupees >= 0)
        }
    }

    @Test fun aBomAndWindowsLineEndsKeepEveryField() {
        val f = tmp("fuel.tsv")
        f.writeText("\uFEFF1\t1000\t30.0\t3200\t48000\r\n2\t2000\t20.0\t-\t48400\r\n")
        val fills = FileFuelLog(f).all()
        assertEquals(listOf(2L, 1L), fills.map { it.id })
        assertEquals(listOf(48_400, 48_000), fills.map { it.odoKm })
        val s = tmp("service.tsv")
        s.writeText("\uFEFFoil\t1000\t38500\r\n")
        assertEquals(listOf(ServiceRecord(ServiceItems.OIL, 1000, 38_500)), FileServiceLog(s).all())
    }

    @Test fun randomServiceFilesNeverOverflowTheDueMaths() {
        val rnd = Random(12)
        repeat(300) { round ->
            val f = tmp("service.tsv")
            f.writeText(List(rnd.nextInt(0, 30)) { junkLine(rnd) }.joinToString("\n"))
            val records = FileServiceLog(f).all()
            val odo = listOf(null, 0, 10, 48_000, Int.MAX_VALUE, -5)[rnd.nextInt(6)]
            for (l in ServiceDue.lines(records, odo, emptyList(), now, zone)) {
                l.kmLeft?.let { assertTrue("round $round $records odo $odo -> $l", it <= 20_000 && it > -10_000_000) }
                l.daysLeft?.let { assertTrue("round $round $records -> $l", it in -1_000_000..1_000_000) }
            }
        }
    }

    @Test fun anOdometerFarBelowTheRecordIsNotAWrapAround() {
        val r = ServiceRecord(ServiceItems.OIL, now - 86_400_000L, Int.MIN_VALUE + 5)
        val l = ServiceDue.line(r, 100, emptyList(), now, zone)
        assertTrue("$l", l.kmLeft == null || l.kmLeft!! in -10_000_000..10_000)
    }

    @Test fun fuelStatsSurviveZeroLitresBackwardOdometersAndSameTimeFills() {
        val trips = listOf(MockTripStore.synth(1, 1_500, 600, 50.0, 30.0, 60.0, 1), MockTripStore.synth(2, 2_500, 600, 50.0, 30.0, 60.0, 2))
        val fills = listOf(FuelFill(1, 1_000, 30.0, 3_000, 48_000), FuelFill(3, 2_000, 10.0, 1_000, 47_000), FuelFill(2, 2_000, 0.0, 0, 48_500),
            FuelFill(4, 3_000, 0.0, null), FuelFill(5, 3_000, Double.NaN, null))
        val s = FuelStats.of(fills, trips, now, zone)
        for (v in listOfNotNull(s.kmPerL, s.rupeesPerKm, s.lastKmPerL, s.lastPerLitre)) assertTrue("$s", v.isFinite() && v >= 0)
    }

    @Test fun anOdometerTypoFallsBackToTheTripsNotToZeroKm() {
        // The second odometer is a typo (lower than the first): the 50 km of trips in between still count, the litres are not wasted.
        // (The second fill comes after that drive: one logged in the middle of it takes only its share, TripShare.)
        val trips = listOf(MockTripStore.synth(1, 1_500, 600, 50.0, 30.0, 60.0, 1).copy(demo = false))      // a drive of the owner's own
        val s = FuelStats.of(listOf(FuelFill(1, 1_000, 30.0, null, 48_000), FuelFill(2, 1_000_000, 5.0, null, 4_800)), trips, now, zone)
        assertEquals(10.0, s.kmPerL!!, 1e-9)
    }

    @Test fun anUnwritableFileNeverCrashesTheCaller() {
        val dir = Files.createTempDirectory("ro").toFile()
        val asDir = File(dir, "fuel.tsv").apply { mkdirs() }          // a directory where the file should be: read and write both fail
        val log = FileFuelLog(asDir)
        assertEquals(emptyList<FuelFill>(), log.all())
        log.add(FuelFill(1, 1, 30.0))
        assertEquals(1, log.all().size)                               // kept in memory for this run
        val svc = FileServiceLog(File(dir, "service.tsv").apply { mkdirs() })
        svc.put(ServiceRecord(ServiceItems.OIL, 1))
        assertEquals(1, svc.all().size)
        val trips = FileTripStore(File(dir, "trips.tsv").apply { mkdirs() })
        assertEquals(emptyList<TripRecord>(), trips.all())
        trips.add(MockTripStore.synth(1, 1, 600, 5.0, 30.0, 60.0, 1))
        assertEquals(1, trips.all().size)
    }

    @Test fun randomTripLinesNeverLoadAsNonsense() {
        val rnd = Random(13)
        val good = FileTripStore.encode(MockTripStore.synth(7, now, 600, 5.0, 30.0, 60.0, 1).copy(demo = false))
        repeat(3_000) {
            val cells = good.split('\t').toMutableList()
            val i = rnd.nextInt(cells.size)
            cells[i] = listOf("NaN", "-1", "Infinity", "", "1e309", "-5.0", "9223372036854775807", "x")[rnd.nextInt(8)]
            val t = FileTripStore.decode(cells.joinToString("\t")) ?: return@repeat
            assertTrue("cell $i -> $t", t.distanceKm.isFinite() && t.distanceKm >= 0 && t.avgKmh.isFinite() && t.avgKmh >= 0)
            assertTrue("cell $i -> $t", t.topKmh.isFinite() && t.topKmh >= 0 && t.endMs >= t.startMs && t.durationSec >= 0)
        }
    }

    @Test fun aRecordedTripIsDatedByTheWallClockNotTheMonotonicStamps() {
        val wall = 1_765_000_000_000L
        val r = TripRecorder(nextId = { 1 }, wallNow = { wall })
        var t = 5_000L                                                    // monotonic: five seconds after boot
        var trip: TripRecord? = null
        while (t <= 605_000L) { r.accept(dev.kuntal.cockpit.vehicle.VehicleSample(tsMs = t, speedKmh = 60.0)); t += 1_000 }
        while (trip == null && t < 2_000_000L) { trip = r.accept(dev.kuntal.cockpit.vehicle.VehicleSample(tsMs = t, speedKmh = 0.0)); t += 1_000 }
        assertEquals(wall, trip!!.startMs)
        assertEquals(600, trip.durationSec)
    }

    @Test fun aNanSpeedNeverMakesANanTrip() {
        val r = TripRecorder(nextId = { 1 }, wallNow = { now })
        r.accept(dev.kuntal.cockpit.vehicle.VehicleSample(tsMs = 0, speedKmh = Double.NaN))
        for (t in 1_000L..400_000L step 1_000) r.accept(dev.kuntal.cockpit.vehicle.VehicleSample(tsMs = t, speedKmh = if (t % 7_000 == 0L) Double.NaN else 30.0))
        val trip = r.flush()!!
        assertTrue("$trip", trip.distanceKm.isFinite() && trip.avgKmh.isFinite() && trip.distanceKm > 3.0)
    }

    @Test fun dueStatesStayConsistentForAnyRecord() {
        val rnd = Random(14)
        repeat(5_000) {
            val r = ServiceRecord(ServiceItems.ALL[rnd.nextInt(ServiceItems.ALL.size)], now + rnd.nextLong(-1L shl 40, 1L shl 40), rnd.nextInt(-1, 300_000))
            val l = ServiceDue.line(r, rnd.nextInt(-1, 300_000), emptyList(), now, zone)
            val left = listOfNotNull(l.kmLeft, l.daysLeft)
            if (l.state == DueState.Due) assertTrue("$r -> $l", left.any { it <= 0 })
        }
    }
}
