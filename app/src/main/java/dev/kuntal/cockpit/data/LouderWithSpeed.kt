package dev.kuntal.cockpit.data

/**
 * "Louder with speed" (backlog 8): road and wind noise grow with speed, so the music grows a little with it, as real car stereos do.
 *
 * - Low adds up to 2 steps of a 15-step scale above 50 km/h, High up to 4; scaled to the unit's own range ([In.max]). The bands
 *   are speeds; a band is left only [HYSTERESIS_KMH] below where it was entered, so a speed hovering on an edge does not pump.
 * - It moves one level at a time, at most one every [STEP_MS].
 * - The driver's level is the base. A change by anyone else (the driver's knob or slider, Meg's "volume 12") becomes the new base at
 *   once, with no jump: the boost already reached at that speed is absorbed into it, and only a faster speed adds again. Back at a
 *   standstill the volume is exactly the base.
 * - Mute stays mute. Nothing moves with no speed reading, from the simulator, during a call, or while Meg or a turn prompt speaks
 *   ([In.hold]): those freeze it where it is.
 * - Switched off while it had raised the music: the music goes back to the base once.
 * Pure: speed, level and clock are given in. One instance per app process.
 */
class LouderWithSpeed(private val memory: Memory? = null) {
    /**
     * The driver's level and the level this last set, kept outside the process (the app's preferences): Android may end Cockpit on
     * the motorway while the music is raised, and a new process that took the raised level for the driver's own climbed with every
     * restart (12, 20, 28, 30 in three drives; qa-monkey 14).
     */
    interface Memory {
        /** (base, applied), or null when nothing is kept. */
        fun read(): Pair<Int, Int>?
        fun write(base: Int, applied: Int)
        fun clear()
    }

    data class In(
        val setting: SpeedVolume,
        val speedKmh: Double?,
        /** The unit's music level now, and the top of its scale. */
        val level: Int,
        val max: Int,
        val muted: Boolean,
        /** A call, Meg or a turn prompt speaking, or the speed comes from the simulator: change nothing now. */
        val hold: Boolean,
        val nowMs: Long,
    )

    private var base: Int? = null        // the driver's level
    private var applied: Int? = null     // the level this last set (or saw): anything else is someone's change
    private var band = 0                 // the speed band now (0 = no boost)
    private var absorbed = 0             // bands already folded into the base by the driver's last change
    private var lastMove = Long.MIN_VALUE / 2

    /** The level to set now, or null to leave it. */
    fun tick(i: In): Int? = when {
        i.max <= 0 -> null
        // muted: Android reads the stream as 0 (and Cockpit's own fallback mute sets 0), which is nobody's chosen level; hold all
        i.muted -> null
        i.setting == SpeedVolume.Off -> off(i)
        else -> on(i, i.speedKmh?.takeIf { it.isFinite() && it >= 0 })
    }

    private fun on(i: In, speed: Double?): Int? {
        val b = base
        val a = applied
        if (b == null && resumed(i, speed)) return null
        if (b == null || a != i.level) {
            // someone else set the volume (or this is the first look): their level is the base, the boost so far is absorbed
            base = i.level; applied = i.level
            if (speed != null) band = bandFor(speed, i.setting, band)
            absorbed = band
            keep()
            return null
        }
        return if (i.hold || speed == null) null else step(i, speed, b, a)
    }

    /** One level towards the base plus the boost for [speed], at most one every [STEP_MS]. */
    private fun step(i: In, speed: Double, b: Int, a: Int): Int? {
        band = bandFor(speed, i.setting, band)
        absorbed = minOf(absorbed, band)                                 // slower again: what was absorbed is given back
        val target = (b + stepsToLevels(band - absorbed, i.max)).coerceIn(0, i.max)
        if (target == a || i.nowMs - lastMove < STEP_MS) return null
        val next = a + if (target > a) 1 else -1
        applied = next; lastMove = i.nowMs
        keep()
        return next
    }

    /**
     * A new process (or the first look after the setting came on): when the unit's level is still the one this last set, the kept
     * base is the driver's, and the boost goes on from there. Any other level means the driver (or another app) set it meanwhile.
     */
    private fun resumed(i: In, speed: Double?): Boolean {
        val (b, a) = runCatching { memory?.read() }.getOrNull() ?: return false
        if (a != i.level || b !in 0..i.max) return false
        base = b; applied = a; absorbed = 0
        if (speed != null) band = bandFor(speed, i.setting, band)
        return true
    }

    private fun keep() { val b = base; val a = applied; if (b != null && a != null) runCatching { memory?.write(b, a) } }

    /** Switched off: the music goes back to the base once, if it is still where this left it; then nothing until switched on. */
    private fun off(i: In): Int? {
        // switched off in a new process while the music was still raised: the kept base is the driver's
        if (base == null) runCatching { memory?.read() }.getOrNull()?.let { (kb, ka) -> base = kb; applied = ka }
        runCatching { memory?.clear() }
        val b = base
        val raised = applied?.takeIf { it == i.level && it != b }
        base = null; applied = null; band = 0; absorbed = 0
        return if (b == null || raised == null || i.muted) null else b.coerceIn(0, i.max)
    }

    /** A boost is on record for [level]: the unit is still where this left it, above the driver's own. Start-up volume then waits. */
    fun boostOnRecord(level: Int): Boolean {
        val b = base; val a = applied
        if (b != null && a != null) return a == level && a != b
        val (kb, ka) = runCatching { memory?.read() }.getOrNull() ?: return false
        return ka == level && ka != kb
    }

    companion object {
        const val STEP_MS = 1_500L
        const val HYSTERESIS_KMH = 8.0
        private const val SCALE = 15.0

        /** The band entry speeds in km/h: Low reaches 2 bands, High 4. */
        private val LOW = doubleArrayOf(50.0, 90.0)
        private val HIGH = doubleArrayOf(50.0, 70.0, 90.0, 110.0)

        /** The band for [kmh], leaving the band [was] only [HYSTERESIS_KMH] below its entry speed. */
        fun bandFor(kmh: Double, s: SpeedVolume, was: Int): Int {
            val edges = if (s == SpeedVolume.High) HIGH else LOW
            val up = edges.count { kmh >= it }
            val stay = edges.take(was.coerceIn(0, edges.size)).count { kmh >= it - HYSTERESIS_KMH }
            return maxOf(up, stay)
        }

        /** [steps] of the 15-step scale in the unit's own levels: at least one level once there is any boost, on a coarse scale. */
        fun stepsToLevels(steps: Int, max: Int): Int =
            if (steps <= 0) 0 else maxOf(1, Math.round(steps * max / SCALE).toInt())

        /**
         * Start-up volume (Settings > Driving), applied once per cold start before Cockpit makes a sound: [setting] is a level of the
         * 30-step scale (or [DrivingChoices.LEAVE_IT]), scaled to the unit's [max]. It only ever lowers: a quieter level is kept.
         */
        fun startLevel(current: Int, setting: Int, max: Int): Int? {
            if (setting == DrivingChoices.LEAVE_IT || max <= 0) return null
            val want = Math.round(setting.coerceIn(0, DrivingChoices.MAX_LEVEL) * max / DrivingChoices.MAX_LEVEL.toDouble()).toInt()
            return want.takeIf { it < current }
        }
    }
}
