package dev.kuntal.cockpit.data

import dev.kuntal.cockpit.voice.core.DriveHabit
import org.junit.Assert.assertEquals
import org.junit.Test

/** Item 22: Cockpit Lite has the speed alone, so it cannot know the engine idled at a light; it must not lose points for it. */
class LiteIdleScoreTest {
    /** A 20-minute drive with 8 minutes stood at lights, one sample a second, the engine's rpm being [rpm]. */
    private fun drive(rpm: Double?): DriveHabits {
        val h = HabitCounter()
        var t = 0L
        fun run(sec: Int, kmh: Double) = repeat(sec) { t += 1_000; h.accept(t, kmh, 1_000, rpm) }
        run(300, 40.0); run(480, 0.0); run(420, 40.0)
        return h.habits()
    }

    @Test fun withoutRpmStandingStillIsNotIdling() {
        assertEquals("the GPS alone", 0, drive(rpm = null).idleSec)
        assertEquals(0, DriveScore.of(drive(rpm = null), km = 8.0, durationSec = 1_200).losses.first { it.habit == DriveHabit.Idling }.points)
    }

    @Test fun withTheEngineReadItStillCounts() {
        assertEquals("control: the adapter reads 800 rpm at the lights", 480, drive(rpm = 800.0).idleSec)
    }
}
