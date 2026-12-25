package dev.kuntal.cockpit.data

import dev.kuntal.cockpit.vehicle.VehicleSample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** Spoken car alerts under damaged readings, absurd mileage and a clock that jumps: nothing nonsensical is ever said. */
class AlertFuzzTest {
    private val nonsense = Regex("NaN|Infinity|-\\d|\\d{5,}")

    private fun odd(rnd: Random): Double? = when (rnd.nextInt(12)) {
        0 -> null; 1 -> Double.NaN; 2 -> Double.POSITIVE_INFINITY; 3 -> Double.NEGATIVE_INFINITY; 4 -> -rnd.nextDouble() * 1e6
        5 -> rnd.nextDouble() * 1e12; else -> rnd.nextDouble() * 150
    }

    @Test fun randomReadingsNeverSayNonsense() {
        val rnd = Random(31)
        repeat(200) { round ->
            val a = CarAlerts()
            val q = AlertQueue()
            var t = rnd.nextLong(0, 1L shl 40)
            repeat(400) {
                t += when (rnd.nextInt(8)) { 0 -> -rnd.nextLong(0, 1L shl 30); 1 -> rnd.nextLong(0, 1L shl 32); else -> 1_000 }
                val s = VehicleSample(tsMs = t, rpm = odd(rnd), coolantC = odd(rnd), fuelPct = odd(rnd), batteryV = odd(rnd))
                val kmpl = listOf(null, 0.0, -3.0, Double.NaN, Double.POSITIVE_INFINITY, 1e9, 14.0)[rnd.nextInt(7)]
                for (x in a.check(s, t, kmpl)) {
                    assertTrue("round $round $s kmpl $kmpl -> ${x.says}", !nonsense.containsMatchIn(x.says))
                    q.add(x, t)
                }
                q.next(t)
            }
        }
    }

    @Test fun anImpossibleReadingIsNotAnnounced() {
        val a = CarAlerts()
        assertEquals(emptyList<CarAlert>(), a.check(VehicleSample(0, coolantC = Double.POSITIVE_INFINITY, fuelPct = -5.0), 0))
        val hot = a.check(VehicleSample(1, rpm = 900.0, coolantC = 118.0), 1).single()
        assertTrue(hot.says, hot.says.contains("118 degrees"))
    }

    @Test fun anAbsurdMileageGivesNoRange() {
        val low = CarAlerts().check(VehicleSample(0, fuelPct = 8.0), 0, kmPerL = 1e9).single()
        assertTrue(low.says, !low.says.contains("km left"))
    }

    @Test fun absurdFillsGiveNoMileage() {
        // An odometer typo with an extra digit: 480,000 km on 30 litres is not 16,000 km/l.
        val s = FuelStats.of(listOf(FuelFill(1, 1, 30.0, 3_000, 48_000), FuelFill(2, 2, 30.0, 3_000, 528_000)), emptyList(), 3, java.time.ZoneOffset.UTC)
        assertNull(s.kmPerL); assertNull(s.lastKmPerL); assertNull(s.rupeesPerKm)
    }
}
