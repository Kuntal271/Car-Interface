package dev.kuntal.cockpit.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Backlog 8, the rules of "Louder with speed" ([LouderWithSpeed]), driven one speed sample a second the way the app feeds it. */
class LouderWithSpeedTest {
    /** The unit's volume, as the app sets it from the rule; [max] is its scale's top. */
    private inner class Unit(var level: Int, val max: Int = 30, val setting: SpeedVolume = SpeedVolume.Low) {
        val rule = LouderWithSpeed()
        var t = 0L
        var muted = false
        var hold = false
        /** [secs] seconds at [kmh], one sample a second. */
        fun drive(kmh: Double?, secs: Int = 1, s: SpeedVolume = setting) = repeat(secs) {
            t += 1_000
            rule.tick(LouderWithSpeed.In(s, kmh, level, max, muted, hold, t))?.let { level = it }
        }
    }

    @Test fun `Low at 90 is two steps of 15 louder on a 30-level unit, and exactly the base at the light`() {
        val u = Unit(level = 12)
        u.drive(0.0)                                   // first look: 12 is the base
        u.drive(95.0, secs = 20)
        assertEquals(16, u.level)                      // 2 of 15 steps = 4 levels of 30
        u.drive(0.0, secs = 20)
        assertEquals(12, u.level)
    }

    @Test fun `High adds up to four steps, Low only two`() {
        val low = Unit(10).apply { drive(0.0); drive(130.0, 40) }
        val high = Unit(10, setting = SpeedVolume.High).apply { drive(0.0); drive(130.0, 40) }
        assertEquals(14, low.level); assertEquals(18, high.level)
    }

    @Test fun `it moves one level at a time, no faster than one every step time`() {
        val u = Unit(level = 12)
        u.drive(0.0)
        val seen = mutableListOf<Int>()
        repeat(10) { u.drive(95.0); seen += u.level }
        assertEquals("the first step at once, then one every 1.5 s", listOf(13, 13, 14, 14, 15, 15, 16, 16, 16, 16), seen)
    }

    @Test fun `a change by the driver at speed is the new base, with no jump, and the light brings exactly that level`() {
        val u = Unit(level = 12)
        u.drive(0.0); u.drive(95.0, 20)
        assertEquals(16, u.level)
        u.level = 10                                   // the driver turns it down at 95
        u.drive(95.0, 20)
        assertEquals("no boost on top of what they just chose", 10, u.level)
        u.drive(0.0, 20)
        assertEquals("standstill: exactly their level", 10, u.level)
        u.drive(95.0, 20)
        assertEquals("and the next drive boosts from it", 14, u.level)
    }

    @Test fun `Meg's volume 8 at a standstill is the base the next boost starts from`() {
        val u = Unit(level = 12)
        u.drive(0.0)
        u.level = 8
        u.drive(0.0); u.drive(60.0, 20)
        assertEquals(10, u.level)                      // one band of Low on 30 levels: 2
    }

    @Test fun `mute, a call or Meg speaking, the simulator and no speed reading change nothing`() {
        val u = Unit(level = 12)
        u.drive(0.0)
        u.muted = true; u.drive(120.0, 10); assertEquals(12, u.level); u.muted = false
        u.hold = true; u.drive(120.0, 10); assertEquals(12, u.level); u.hold = false
        u.drive(null, 10); assertEquals(12, u.level)
        u.drive(Double.NaN, 10); assertEquals(12, u.level)
        u.drive(-5.0, 10); assertEquals(12, u.level)
    }

    @Test fun `a speed hovering on a band edge does not pump the music`() {
        val u = Unit(level = 12)
        u.drive(0.0); u.drive(92.0, 20)
        val top = u.level
        repeat(30) { u.drive(if (it % 2 == 0) 88.0 else 91.0) }
        assertEquals(top, u.level)
    }

    @Test fun `switched off while raised, the music goes back to the base once, then nothing`() {
        val u = Unit(level = 12)
        u.drive(0.0); u.drive(95.0, 20)
        u.drive(95.0, s = SpeedVolume.Off)
        assertEquals(12, u.level)
        u.level = 20
        u.drive(95.0, 10, s = SpeedVolume.Off)
        assertEquals("off means off: the driver's 20 stays", 20, u.level)
    }

    @Test fun `a coarse unit scale still gets at least one level, and never past its top`() {
        val small = Unit(level = 5, max = 7).apply { drive(0.0); drive(130.0, 20) }
        assertEquals(6, small.level)
        val top = Unit(level = 29).apply { drive(0.0); drive(130.0, 20) }
        assertEquals(30, top.level)
    }

    @Test fun `a storm of speeds and knob turns never sets a level out of range`() {
        val r = kotlin.random.Random(3)
        val u = Unit(level = 10, setting = SpeedVolume.High)
        repeat(5_000) {
            when (r.nextInt(6)) {
                0 -> u.level = r.nextInt(0, 31)
                1 -> u.muted = !u.muted
                2 -> u.hold = r.nextBoolean()
                else -> u.drive(listOf(null, Double.NaN, Double.POSITIVE_INFINITY, r.nextDouble(-20.0, 250.0)).random(r))
            }
            assertTrue(u.level in 0..30)
        }
    }

    @Test fun `start-up volume only ever lowers, scaled to the unit`() {
        assertEquals(12, LouderWithSpeed.startLevel(current = 25, setting = 12, max = 30))
        assertNull("already quieter: kept", LouderWithSpeed.startLevel(current = 8, setting = 12, max = 30))
        assertNull(LouderWithSpeed.startLevel(current = 25, setting = DrivingChoices.LEAVE_IT, max = 30))
        assertEquals(6, LouderWithSpeed.startLevel(current = 15, setting = 12, max = 15))
        assertNull(LouderWithSpeed.startLevel(current = 25, setting = 12, max = 0))
    }
}
