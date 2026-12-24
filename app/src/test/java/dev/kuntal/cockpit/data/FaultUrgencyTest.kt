package dev.kuntal.cockpit.data

import dev.kuntal.cockpit.vehicle.VehicleSample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Night review C4: overheating and oil-pressure codes are named, put first, and said as "stop the engine", above low fuel. */
class FaultUrgencyTest {
    private fun dtc(code: String, status: DtcStatus = DtcStatus.Stored) = Dtc(code, DtcText.title(code), status, "", null)

    @Test fun theCodesThatMeanStopHaveTheirNames() {
        assertEquals("Cylinder head overheat protection on", DtcText.title("P1299"))
        assertEquals("Engine oil pressure too low", DtcText.title("P0524"))
        assertEquals("Engine overheating", DtcText.title("P0217"))
        assertEquals("Ford-specific code.", DtcText.family("P1299"))
        assertEquals("Ford code this app does not know. Note it for the workshop.", DtcText.family("P1A42"))
    }

    @Test fun p1299BehindP0456IsTheOneSaidAsStopTheEngine() {
        val a = CarAlerts().faults(listOf(dtc("P0456"), dtc("P1299")))!!
        assertEquals(AlertKind.FaultStop, a.kind)
        assertEquals("Stop when it's safe and switch the engine off. Fault code P1299: cylinder head overheat protection on.", a.says)
    }

    @Test fun theDemosCodesAreNeverStopTheEngine() {
        val a = CarAlerts().faults(listOf(dtc("P1299")), CarAlerts.DEMO_PREFIX)!!
        assertEquals(AlertKind.NewFault, a.kind)
    }

    @Test fun theMostUrgentOfSeveralIsNamed() {
        val a = CarAlerts().faults(listOf(dtc("P0442"), dtc("P0300"), dtc("P0171", DtcStatus.Pending)))!!
        assertTrue(a.says, "The most urgent is P0300" in a.says)
    }

    @Test fun fuelLowAndP1299InTheQueueSayP1299First() {
        val alerts = CarAlerts()
        val q = AlertQueue()
        alerts.check(VehicleSample(tsMs = 1, rpm = 900.0, fuelPct = 5.0, batteryV = 14.0), 0).forEach { q.add(it, 0) }
        q.add(alerts.faults(listOf(dtc("P0456"), dtc("P1299")))!!, 0)
        assertEquals(AlertKind.FaultStop, q.next(1)!!.kind)
        assertEquals(AlertKind.FuelLow, q.next(1)!!.kind)
    }

    @Test fun theFaultListIsInTheSameOrder() {
        assertEquals(listOf("P1299", "P0300", "P0456"), DtcText.byUrgency(listOf(dtc("P0456"), dtc("P0300"), dtc("P1299"))).map { it.code })
    }
}
