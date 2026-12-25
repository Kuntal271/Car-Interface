package dev.kuntal.cockpit.data

import dev.kuntal.cockpit.voice.core.CarReplies
import dev.kuntal.cockpit.voice.core.FuelFacts
import dev.kuntal.cockpit.voice.core.Lang
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Night review C16: the demo's two invented fills are never averaged with the owner's own, nor quoted as his. */
class DemoFillsApartTest {
    private val now = 1_766_400_000_000L
    private val data get() = CockpitData(demo = true, MemoryTripStore(), nowMs = now)

    @Test fun oneRealFillIsTheWholeLog() {
        val d = data
        d.fuel.add(FuelFill(now - 3_600_000, now - 3_600_000, 30.0, 3_150))
        val s = FuelStats.of(d.fuel.all(), d.trips.all(), now)
        assertEquals(1, s.fills)
        assertNull("one fill gives no mileage", s.kmPerL)
        assertEquals(3_150, s.monthRupees)
        assertFalse(s.demo)
    }

    @Test fun anEmptyLogShowsTheDemoFillsAsDemo() {
        val d = data
        val s = FuelStats.of(d.fuel.all(), d.trips.all(), now)
        assertTrue("the demo's own pair", s.fills == 2 && s.demo)
        val says = CarReplies(Lang.En).fuelReport(FuelFacts(s.fills, s.kmPerL, s.rupeesPerKm, s.monthRupees, s.monthLitres, demo = s.demo))
        assertTrue(says, says.startsWith("From the demo fill-ups"))
        assertEquals("Demo fill-ups", HomeTiles.mileage(s).subtitle)
    }
}
