package dev.kuntal.cockpit.data

import dev.kuntal.cockpit.AlertTicker
import dev.kuntal.cockpit.vehicle.VehicleSample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Night review C5 and C45: the engine's heat in two steps, one wording everywhere, nothing stale or with the engine off. */
class EngineHeatStepsTest {
    private fun at(c: Double, rpm: Double = 900.0) =
        VehicleUiState(VehicleSample(tsMs = 1, rpm = rpm, coolantC = c, fuelPct = 60.0, batteryV = 14.1), Link.Connected)

    /** One reading a second for [sec] seconds; [free] false: a call. What was said. */
    private fun AlertTicker.run(sec: Int, s: VehicleUiState, from: Long, free: Boolean = true): List<CarAlert> =
        (0 until sec).mapNotNull { tick(s, from + it * 1_000L, null, on = true) { free } }

    @Test fun hotThenStopSpeaksTwiceInOneWording() {
        val t = AlertTicker(CarAlerts())
        val said = t.run(5, at(106.0), 0) + t.run(5, at(116.0), 10_000)
        assertEquals(listOf(AlertKind.EngineHot, AlertKind.EngineStop), said.map { it.kind })
        assertEquals("The engine is running hot, 106 degrees. Turn the AC off, ease off, and stop when it's safe.", said[0].says)
        assertEquals("The engine is at 116 degrees. Stop now and switch the engine off. Don't open the coolant cap until it's cold.", said[1].says)
        assertEquals("the card and banner say the same", "Stop now. Switch the engine off.", OverlayRules.coolantAdvice(116))
        assertTrue(OverlayRules.coolantUrgent(116))
        assertEquals("Turn the AC off, ease off, and stop when it's safe.", OverlayRules.coolantAdvice(106))
    }

    @Test fun jitterAroundTheSecondStepSaysItOnce() {
        val t = AlertTicker(CarAlerts())
        var said = t.run(3, at(116.0), 0)
        for (i in 0 until 60) said = said + t.run(1, at(if (i % 2 == 0) 114.0 else 116.0), 3_000 + i * 1_000L)
        assertEquals(1, said.count { it.kind == AlertKind.EngineStop })
    }

    @Test fun hotThenCooledDuringACallSaysNothing() {
        val t = AlertTicker(CarAlerts())
        assertEquals(emptyList<CarAlert>(), t.run(30, at(107.0), 0, free = false))
        assertEquals("cooled by the end of the call", emptyList<CarAlert>(), t.run(5, at(92.0), 30_000))
    }

    @Test fun whatWaitedIsSaidWithTodaysReading() {
        val t = AlertTicker(CarAlerts())
        t.run(10, at(106.0), 0, free = false)
        val said = t.run(1, at(109.0), 10_000)
        assertTrue(said.single().says, "109 degrees" in said.single().says)
    }

    @Test fun withTheEngineOffNothingIsSaid() {
        val t = AlertTicker(CarAlerts())
        assertEquals(emptyList<CarAlert>(), t.run(10, at(118.0, rpm = 0.0), 0))
    }

    @Test fun aStopHeldAMinuteGivesNoThird() {
        val t = AlertTicker(CarAlerts())
        val said = t.run(5, at(106.0), 0) + t.run(60, at(116.0), 5_000)
        assertEquals(2, said.size)
    }

    @Test fun aLongCallDoesNotLoseAWarningThatStillHolds() {
        val t = AlertTicker(CarAlerts())
        assertEquals(emptyList<CarAlert>(), t.run(12 * 60, at(116.0), 0, free = false))
        val said = t.run(5, at(118.0), 720_000)
        assertEquals(listOf(AlertKind.EngineStop), said.map { it.kind })
        assertTrue(said[0].says, "118 degrees" in said[0].says)
    }

    @Test fun withTheLinkLostForLongAnOldReadingIsNotSaidAsTodays() {
        val t = AlertTicker(CarAlerts())
        t.run(60, at(116.0), 0, free = false)
        assertEquals(emptyList<CarAlert>(), t.run(11 * 60, VehicleUiState(link = Link.Lost), 60_000, free = false))
        assertEquals(emptyList<CarAlert>(), t.run(5, VehicleUiState(link = Link.Lost), 720_000))
    }

    @Test fun aReadingMissedForAMomentKeepsTheWarningThatWaits() {
        val t = AlertTicker(CarAlerts())
        t.run(3, at(116.0), 0, free = false)
        val hot = at(116.0)
        t.run(1, hot.copy(sample = hot.sample!!.copy(coolantC = null)), 3_000, free = false)
        t.run(1, hot.copy(sample = hot.sample!!.copy(rpm = null)), 4_000, free = false)
        assertEquals(listOf(AlertKind.EngineStop), t.run(5, at(117.0), 5_000).map { it.kind })
    }

    @Test fun theEngineSwitchedOffStillDropsIt() {
        val t = AlertTicker(CarAlerts())
        t.run(3, at(116.0), 0, free = false)
        t.run(1, at(116.0, rpm = 0.0), 3_000, free = false)
        assertEquals(emptyList<CarAlert>(), t.run(5, at(117.0), 4_000))
    }
}
