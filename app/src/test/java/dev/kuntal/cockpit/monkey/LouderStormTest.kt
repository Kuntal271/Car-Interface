package dev.kuntal.cockpit.monkey

import dev.kuntal.cockpit.data.LouderWithSpeed
import dev.kuntal.cockpit.data.SpeedVolume
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.random.Random

/**
 * Louder with speed over random drives: speeds, tunnels with no reading, calls and Meg (hold), Low and High, restarts. The driver
 * sets the level once, parked, and touches nothing after. Parked again it must be theirs; during a call nothing moves; and
 * it never moves more than one level in 1.5 s.
 */
class LouderStormTest {
    private val seed = System.getProperty("monkey.seed")?.toLongOrNull() ?: 0L

    private class Kept : LouderWithSpeed.Memory {
        private var v: Pair<Int, Int>? = null
        override fun read() = v
        override fun write(base: Int, applied: Int) { v = base to applied }
        override fun clear() { v = null }
    }

    private fun drive(s: Long): String? {
        val rnd = Random(s)
        val max = listOf(15, 25, 30, 100).random(rnd)
        val own = rnd.nextInt(1, max + 1)
        var level = own
        val kept = Kept()
        var rule = LouderWithSpeed(kept)
        var setting = SpeedVolume.High
        var t = 0L
        var movedAt = -10_000L
        val log = ArrayDeque<String>()
        fun tick(speed: Double?, hold: Boolean, muted: Boolean): String? {
            t += 1_000
            val to = rule.tick(LouderWithSpeed.In(setting, speed, level, max, muted, hold, t)) ?: return null
            log += "$setting ${speed?.toInt()} hold=$hold muted=$muted $level->$to"
            if (log.size > SHOWN) log.removeFirst()
            val off = setting == SpeedVolume.Off          // switched off by the driver: that one step is theirs, also in a call
            val why = when {
                hold && !off -> "moved during a call"
                muted -> "moved while muted"
                !off && kotlin.math.abs(to - level) > 1 -> "jumped"
                !off && t - movedAt < LouderWithSpeed.STEP_MS -> "too fast"
                to !in 0..max -> "out of range"
                else -> null
            }
            level = to; movedAt = t
            return why
        }
        repeat(6) { tick(0.0, hold = false, muted = false) }
        repeat(rnd.nextInt(3, 25)) {
            val speed = if (rnd.nextInt(7) == 0) null else rnd.nextDouble(0.0, 160.0)
            val hold = rnd.nextInt(4) == 0
            when (rnd.nextInt(9)) { 0 -> rule = LouderWithSpeed(kept); 1 -> setting = SpeedVolume.entries.random(rnd) }
            repeat(rnd.nextInt(1, 15)) { tick(speed, hold, muted = false)?.let { w -> return "$w (own $own of $max): $log" } }
        }
        repeat(PARKED) { tick(0.0, hold = false, muted = false)?.let { w -> return "$w: $log" } }
        return if (level == own) null else "parked at $level, the driver's is $own of $max, setting $setting: $log"
    }

    @Test fun parkedItIsAlwaysTheDriversLevel() {
        val bad = (0 until DRIVES).mapNotNull { i -> drive(seed * DRIVES + i)?.let { "seed ${seed * DRIVES + i}: $it" } }
        assertEquals("${bad.size} of $DRIVES drives:\n" + bad.groupBy { it.substringAfter(": ").take(18) }.values.joinToString("\n") { "${it.size}x ${it.minBy(String::length)}" }, 0, bad.size)
    }

    /** On the motorway (raised from [OWN]), [there] happens, then parked: the level the driver is left with. */
    private fun motorway(there: (tick: (SpeedVolume, Double, Int, Boolean) -> Int) -> Int): Int {
        val rule = LouderWithSpeed(Kept())
        var t = 0L
        val tick = { set: SpeedVolume, kmh: Double, level: Int, muted: Boolean ->
            t += 2_000
            rule.tick(LouderWithSpeed.In(set, kmh, level, MAX, muted, hold = false, t)) ?: level
        }
        var level = OWN
        repeat(3) { level = tick(SpeedVolume.High, 0.0, level, false) }
        repeat(20) { level = tick(SpeedVolume.High, 120.0, level, false) }
        check(level > OWN + 2) { "raised to $level" }
        return there { s, k, l, m -> level = tick(s, k, l, m); level }
    }

    /**
     * Muted at 120 km/h and unmuted a minute later. Android reads a muted stream's level as 0 (AudioManager.getStreamVolume), and the
     * app's own fallback mute sets it to 0 (Robolectric's audio keeps the level, so no app test shows this): the rule took the 0, and then the raised level, for the driver's.
     */
    @Test fun mutedAndUnmutedOnTheMotorwayTheDriversLevelIsKept() {
        val parked = motorway { tick ->
            val raised = tick(SpeedVolume.High, 120.0, OWN + RAISE, false)
            repeat(5) { tick(SpeedVolume.High, 120.0, 0, true) }
            var level = raised
            repeat(20) { level = tick(SpeedVolume.High, 120.0, level, false) }
            repeat(40) { level = tick(SpeedVolume.High, 0.0, level, false) }
            level
        }
        assertEquals("parked", OWN, parked)
    }

    /** Switched off while the music is muted: unmuted later, it stays as loud as the motorway had made it. */
    @Test fun switchedOffWhileMutedTheDriversLevelComesBack() {
        val parked = motorway { tick ->
            val raised = tick(SpeedVolume.High, 120.0, OWN + RAISE, false)
            tick(SpeedVolume.Off, 120.0, 0, true)
            var level = raised
            repeat(5) { level = tick(SpeedVolume.Off, 0.0, level, false) }
            level
        }
        assertEquals("parked", OWN, parked)
    }

    private companion object { const val OWN = 10; const val MAX = 30; const val RAISE = 8; const val DRIVES = 4_000; const val PARKED = 260; const val SHOWN = 8 }
}
