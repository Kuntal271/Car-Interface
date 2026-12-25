package dev.kuntal.cockpit.data

import dev.kuntal.cockpit.MegCar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Night C2 and S11: with a real adapter chosen, nothing invented about the car itself is shown, mixed in or said. */
class MadeUpCarTest {
    private fun data(s: Settings) = CockpitData(s.demoData, MemoryTripStore(), madeUpCar = s.madeUpCar)

    @Test fun `an adapter chosen from the default settings - the car's own fault codes, and no invented trips, fills or service`() {
        val s = Settings(source = SourceKind.ObdBluetooth)
        assertTrue("the default still has Demo data on", s.demoData)
        val d = data(s)
        assertTrue(d.diag is ObdDiagSource)
        assertFalse(d.diag!!.demo)
        assertTrue(d.trips.all().none { it.demo })
        assertTrue(d.fuel.all().none { it.demo })
        assertTrue(d.service.all().none { it.demo })
        assertNull("the stand-in Canbox's odometer is still never written as the car's", MegCar.realOdo(d, 48_214))
    }

    @Test fun `back to the simulator the demo is as it was - the stored switch was never changed`() {
        val adapter = Settings(source = SourceKind.ObdTcp, demoData = true)
        val back = adapter.copy(source = SourceKind.Simulator)
        assertTrue(back.madeUpCar)
        val d = data(back)
        assertTrue(d.diag is MockDiagSource)
        assertTrue(d.trips.all().any { it.demo })
        assertEquals("true", Settings.fromMap(adapter.toMap()).toMap()["demoData"])
    }

    @Test fun `a made-up fault code is said as one`() {
        assertEquals(
            "In the demo data, the engine computer has a new fault code, P0301: cylinder 1 misfire.",
            CarAlerts.demoSaid("The engine computer has a new fault code, P0301: cylinder 1 misfire."),
        )
    }
}
