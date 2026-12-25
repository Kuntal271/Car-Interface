package dev.kuntal.cockpit.data

import dev.kuntal.cockpit.vehicle.VehicleSample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Meg speaks up first: once per episode, after the battery has stayed bad for a while, and new fault codes once. */
class CarAlertsTest {
    private val running = VehicleSample(0, rpm = 900.0, coolantC = 90.0, batteryV = 14.1, fuelPct = 50.0)

    @Test fun hotEngineIsSaidOncePerEpisode() {
        val a = CarAlerts()
        assertTrue(a.check(running, 0).isEmpty())
        val hot = a.check(running.copy(coolantC = 107.0), 1_000)
        assertEquals(listOf(AlertKind.EngineHot), hot.map { it.kind })
        assertTrue(hot[0].says.contains("107 degrees"))
        assertTrue(a.check(running.copy(coolantC = 108.0), 2_000).isEmpty())          // still the same episode
        assertTrue(a.check(running.copy(coolantC = 102.0), 3_000).isEmpty())          // under 105 but not yet cleared (100)
        assertTrue(a.check(running.copy(coolantC = 99.0), 4_000).isEmpty())           // cleared
        assertTrue("cooldown", a.check(running.copy(coolantC = 106.0), 5_000).isEmpty())
        a.check(running, 6_000)
        val again = a.check(running.copy(coolantC = 106.0), 6_000 + CarAlerts.COOLDOWN_MS)
        assertEquals(listOf(AlertKind.EngineHot), again.map { it.kind })
    }

    @Test fun notChargingNeedsToHoldThirtySeconds() {
        val a = CarAlerts()
        val low = running.copy(batteryV = 12.1)
        assertTrue(a.check(low, 0).isEmpty())
        assertTrue(a.check(low, 29_000).isEmpty())
        assertEquals(listOf(AlertKind.NotCharging), a.check(low, 30_000).map { it.kind })
        // a dip that recovers never fires
        val b = CarAlerts()
        b.check(low, 0); b.check(running, 10_000)
        assertTrue(b.check(low, 31_000).isEmpty())
    }

    @Test fun lowBatteryOnlyWithTheEngineOff() {
        val a = CarAlerts()
        val off = VehicleSample(0, rpm = 0.0, batteryV = 11.5)
        a.check(off, 0)
        val said = a.check(off, CarAlerts.HOLD_MS)
        assertEquals(listOf(AlertKind.BatteryLow), said.map { it.kind })
        assertTrue(said[0].says.contains("11.5 volts"))
    }

    @Test fun lowFuelGivesTheRangeFromTheOwnersMileage() {
        val a = CarAlerts()
        val said = a.check(running.copy(fuelPct = 10.0), 0, kmPerL = 15.0)
        assertEquals(listOf(AlertKind.FuelLow), said.map { it.kind })
        // 10 % of 45 L at 15 km/l = 67.5 km, said to the nearest 5
        assertTrue(said[0].says, said[0].says.contains("About 70 km left"))
        assertTrue(a.check(running.copy(fuelPct = 13.0), 1_000).isEmpty())            // a slosh is not a refill
    }

    @Test fun alertsSpeakTheUnitsSettingsShows() {
        // Fahrenheit and miles, as Settings > Units: 107 °C is 225 °F; 67.5 km is 41.9 miles, said to the nearest 5 (40).
        val a = CarAlerts().apply { temp = TempUnit.F; dist = SpeedUnit.MPH }
        val hot = a.check(running.copy(coolantC = 107.0), 0)
        assertTrue(hot[0].says, hot[0].says.contains("225 degrees"))
        val fuel = CarAlerts().apply { dist = SpeedUnit.MPH }.check(running.copy(fuelPct = 10.0), 0, kmPerL = 15.0)
        assertTrue(fuel[0].says, fuel[0].says.contains("About 40 miles left"))
    }

    @Test fun newFaultCodesOnceAndAgainAfterTheyClear() {
        val seen = MemorySeenCodes()
        val a = CarAlerts(seen)
        val p420 = Dtc("P0420", "Catalyst efficiency below threshold, bank 1", DtcStatus.Stored, "", null)
        val p171 = Dtc("P0171", "System too lean, bank 1", DtcStatus.Pending, "", null)
        assertNull(a.faults(null))
        val first = a.faults(listOf(p420))
        assertTrue(first!!.says, first.says.contains("P0420: catalyst efficiency"))
        assertNull(a.faults(listOf(p420)))
        // across a restart: the saved set is read back
        assertNull(CarAlerts(seen).faults(listOf(p420)))
        val two = a.faults(listOf(p420, p171))!!
        assertTrue(two.says, two.says.contains("a new fault code, P0171"))
        a.faults(emptyList())
        assertTrue(a.faults(listOf(p420)) != null)
    }

    @Test fun demoCodesDoNotTouchTheCarsOwn() {
        val seen = MemorySeenCodes(setOf("P0420"))
        val a = CarAlerts(seen)
        val demo = MockDiagSource().faults()
        val said = a.faults(demo, CarAlerts.DEMO_PREFIX)!!
        assertTrue(said.says, said.says.startsWith("The engine computer has 3 new fault codes"))
        assertTrue("P0420" in seen.load())
        assertNull(a.faults(demo, CarAlerts.DEMO_PREFIX))
    }

    @Test fun queueSaysTheMostUrgentFirstAndDropsStaleOnes() {
        val q = AlertQueue()
        q.add(CarAlert(AlertKind.NewFault, "f"), 0)
        q.add(CarAlert(AlertKind.EngineHot, "h"), 0)
        q.add(CarAlert(AlertKind.FuelLow, "old"), 0)
        q.add(CarAlert(AlertKind.FuelLow, "new"), 10)
        assertEquals("h", q.next(20)?.says)
        assertEquals("new", q.next(20)?.says)
        assertNull(q.next(AlertQueue.MAX_AGE_MS + 1))
        assertTrue(q.isEmpty())
    }

    /** Night round, M29: an alert a call cut off waits again with its own time, so the ten-minute limit still holds. */
    @Test fun anAlertCutOffWaitsAgainAsOldAsItIs() {
        val a = CarAlert(AlertKind.Service, "Service is due.")
        val q = AlertQueue()
        q.add(a, 0)
        assertEquals(a, q.next(1_000))
        q.putBack(); q.putBack()
        assertEquals(a, q.next(60_000))
        assertEquals("put back once", null, q.next(60_000))
        q.putBack()
        assertEquals("too old by now", null, q.next(AlertQueue.MAX_AGE_MS + 1))
    }
}
