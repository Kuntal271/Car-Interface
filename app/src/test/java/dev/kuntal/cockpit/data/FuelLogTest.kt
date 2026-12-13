package dev.kuntal.cockpit.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.LocalDate
import java.time.ZoneOffset

/** Mileage and running cost from fill-ups and the trips between them (full-tank method). */
class FuelLogTest {
    @get:Rule val tmp = TemporaryFolder()
    private val zone = ZoneOffset.UTC
    private fun ms(day: Int, h: Int = 12) = LocalDate.of(2026, 12, day).atTime(h, 0).toInstant(zone).toEpochMilli()
    private fun trip(day: Int, km: Double) = TripRecord(day.toLong(), ms(day, 9), ms(day, 10), km, 40.0, 80.0, null, null, emptyList(), emptyList())

    @Test fun oneFillIsNotEnoughForMileage() {
        val s = FuelStats.of(listOf(FuelFill(1, ms(1), 30.0, 3_200)), emptyList(), ms(5), zone)
        assertNull(s.kmPerL); assertNull(s.rupeesPerKm)
        assertEquals(3_200, s.monthRupees)
        assertEquals(106.67, s.lastPerLitre!!, 0.01)
    }

    @Test fun mileageLeavesOutTheFirstFill() {
        val fills = listOf(FuelFill(1, ms(1), 40.0, 4_000), FuelFill(2, ms(5), 20.0, 2_100), FuelFill(3, ms(9), 10.0, 1_050))
        val trips = listOf(trip(2, 150.0), trip(3, 130.0), trip(6, 140.0), trip(10, 33.0))
        val s = FuelStats.of(fills, trips, ms(11), zone)
        assertEquals(420.0 / 30.0, s.kmPerL!!, 1e-9)
        assertEquals(3_150 / 420.0, s.rupeesPerKm!!, 1e-9)
        assertEquals(14.0, s.lastKmPerL!!, 1e-9)
        assertEquals(33.0, s.kmSinceLast!!, 1e-9)
        assertEquals(7_150, s.monthRupees)
    }

    @Test fun theOdometerBeatsTheTrips() {
        val fills = listOf(FuelFill(1, ms(1), 40.0, odoKm = 10_000), FuelFill(2, ms(5), 25.0, odoKm = 10_400))
        assertEquals(16.0, FuelStats.of(fills, listOf(trip(2, 50.0)), ms(6), zone).kmPerL!!, 1e-9)
    }

    @Test fun aMissingPriceHidesTheCostRatherThanLoweringIt() {
        val fills = listOf(FuelFill(1, ms(1), 40.0, 4_000), FuelFill(2, ms(5), 20.0, null))
        val s = FuelStats.of(fills, listOf(trip(2, 300.0)), ms(6), zone)
        assertEquals(15.0, s.kmPerL!!, 1e-9)
        assertNull(s.rupeesPerKm)
    }

    @Test fun demoFillsGiveTheMileageTheyClaim() {
        val now = ms(12, 20)
        val d = CockpitData(true, MemoryTripStore(), nowMs = now, zone = zone)
        val s = FuelStats.of(d.fuel.all(), d.trips.all(), now, zone)
        assertEquals(14.2, s.kmPerL!!, 0.05)
    }

    @Test fun fileRoundTripSkipsCorruptLines() {
        val f = tmp.newFile("fuel.tsv")
        val log = FileFuelLog(f)
        log.add(FuelFill(1, ms(1), 32.5, 3_450, 12_345))
        log.add(FuelFill(2, ms(2), 10.0))
        f.appendText("garbage\n1\t2\tNaN\t-\t-\n")
        val back = FileFuelLog(f).all()
        assertEquals(listOf(2L, 1L), back.map { it.id })
        assertEquals(FuelFill(1, ms(1), 32.5, 3_450, 12_345), back[1])
        log.delete(2)
        assertEquals(listOf(1L), FileFuelLog(f).all().map { it.id })
    }
}
