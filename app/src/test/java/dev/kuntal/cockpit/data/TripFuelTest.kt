package dev.kuntal.cockpit.data

import dev.kuntal.cockpit.vehicle.VehicleSample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Night C11: a real trip's litres, by the estimate Cruise already shows live; never a figure from half the readings. */
class TripFuelTest {
    private fun smp(t: Long, rpm: Double? = 2_000.0, map: Double? = 60.0, intake: Double? = 30.0) =
        VehicleSample(tsMs = t, speedKmh = 50.0, rpm = rpm, mapKpa = map, intakeC = intake)

    @Test fun `ten minutes of steady readings use a sixth of the hourly figure`() {
        val r = TripRecorder()
        for (t in 0L..600_000L step 1_000) r.accept(smp(t))
        val lph = FuelEstimate.litresPerHour(2_000.0, 60.0, 30.0)!!
        assertEquals(lph / 6, r.flush()!!.fuelL!!, 0.01)
    }

    @Test fun `a car without manifold pressure gives no figure, not a small one`() {
        val r = TripRecorder()
        for (t in 0L..600_000L step 1_000) r.accept(smp(t, map = if (t < 120_000) 60.0 else null))
        assertNull(r.flush()!!.fuelL)
    }

    @Test fun `an engine at rest counts as none used, not as missing`() {
        val r = TripRecorder()
        for (t in 0L..600_000L step 1_000) r.accept(smp(t, rpm = if (t % 120_000 < 10_000) 0.0 else 2_000.0))
        val lph = FuelEstimate.litresPerHour(2_000.0, 60.0, 30.0)!!
        assertEquals(lph / 6 * 110 / 120, r.flush()!!.fuelL!!, 0.02)
    }

    @Test fun `two parts joined have a figure only when both had one`() {
        val a = TripRecord(1, 0, 600_000, 8.0, 48.0, 60.0, null, 0.5, emptyList(), emptyList())
        assertEquals(1.0, TripJoin.join(a, a.copy(id = 2, startMs = 700_000, endMs = 1_300_000)).fuelL!!, 1e-9)
        assertNull(TripJoin.join(a, a.copy(id = 2, startMs = 700_000, endMs = 1_300_000, fuelL = null)).fuelL)
    }
}
