package dev.kuntal.cockpit.data

import dev.kuntal.cockpit.vehicle.VehicleSample
import org.junit.Assert.assertEquals
import org.junit.Test

/** Night review C21: a dead alternator while driving is marked on the screens, with the spoken alerts' limits and hold. */
class BatteryStateTest {
    @Test fun theStatesByVoltsAndEngine() {
        assertEquals("11.4 V at 2,000 rpm: not charging", BatteryState.NotCharging, BatteryState.of(11.4, 2_000.0))
        assertEquals(BatteryState.Ok, BatteryState.of(14.1, 2_000.0))
        assertEquals("engine off", BatteryState.Low, BatteryState.of(11.5, 0.0))
        assertEquals(BatteryState.Ok, BatteryState.of(12.4, null))
        assertEquals(BatteryState.Unknown, BatteryState.of(null, 900.0))
        assertEquals("Not charging", BatteryState.NotCharging.word)
    }

    @Test fun aDipForAMomentIsNoWarningThirtySecondsIs() {
        val h = BatteryHold()
        fun at(t: Long, v: Double) = h.of(VehicleSample(tsMs = t, rpm = 2_000.0, batteryV = v))
        assertEquals(BatteryState.Ok, at(0, 14.0))
        assertEquals("the fan kicks in", BatteryState.Ok, at(1_000, 12.1))
        assertEquals(BatteryState.Ok, at(2_000, 14.0))
        at(10_000, 11.4)
        assertEquals("held 20 s", BatteryState.Ok, at(30_000, 11.4))
        assertEquals("held 30 s", BatteryState.NotCharging, at(40_000, 11.4))
    }
}
