package dev.kuntal.cockpit.sound.synth

import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The engine itself: the style's cycle wavetable played at rpm/120 Hz (one cycle = two turns), so the firing frequency is
 * rpm/60 x cylinders/2. Each cycle runs a touch faster or slower and each firing a touch stronger or weaker than the last
 * (combustion is never identical twice), and an intake / exhaust rush (band-passed noise) pulses with the firings.
 */
internal class EngineCore(private val sampleRate: Int, private val rng: Rng) {
    private var tables: EngineTables? = null
    private var spec: StyleSpec? = null
    private var phase = 0.0
    private var firing = 0
    private var ampTarget = 1f
    private var amp = 1f
    private var speedTarget = 1f
    private var speed = 1f
    private var pulse = 0f
    private var pulseDecay = 0f
    private val rush = Svf()
    private val formant = Svf()
    private val rasp = Svf()
    private val tone = Svf()
    private var hpState = 0f
    private val hpPole = Dsp.pole(1.0 / (Dsp.TWO_PI * HIGH_PASS_HZ), sampleRate)
    private var mipA = 0
    private var mipB = 0
    private var mipW = 0f
    private val ampPole = Dsp.pole(AMP_SMOOTH_S, sampleRate)
    private val speedPole = Dsp.pole(SPEED_SMOOTH_S, sampleRate)
    private val cycleScale = 1.0 / (SECONDS_PER_MINUTE * 2 * sampleRate)

    var firingHz = 0f
        private set

    fun setStyle(s: StyleSpec) {
        spec = s; tables = EngineTables.of(s); phase = 0.0; firing = 0
        rush.reset(); formant.reset(); rasp.reset(); tone.reset(); hpState = 0f
        formant.tune(s.formantHz, sampleRate, FORMANT_DAMPING); rasp.tune(s.raspHz, sampleRate, FORMANT_DAMPING)
    }

    /** Once per control block: picks the band-limited table level for this rpm and retunes the filters for [drive] (0..1). */
    fun control(rpm: Float, drive: Float) {
        val s = spec ?: return
        val cycleHz = rpm / (SECONDS_PER_MINUTE * 2)
        firingHz = cycleHz * s.cylinders
        pickLevels(cycleHz)
        tone.tune(s.darkHz + (s.brightHz - s.darkHz) * drive, sampleRate, TONE_DAMPING)
        rush.tune(RUSH_BASE_HZ + firingHz * s.noiseMul, sampleRate, RUSH_DAMPING)
        pulseDecay = Dsp.decay(PULSE_FRACTION / firingHz.coerceAtLeast(1f).toDouble(), sampleRate)
    }

    /**
     * The richest table level whose top harmonic stays under [EngineTables.TOP_HZ] at [cycleHz], crossfading into the next one
     * over the last 22 % of its range so the change is never a step.
     */
    private fun pickLevels(cycleHz: Float) {
        val mips = EngineTables.MIP_HARMONICS
        val m = mips.indices.firstOrNull { cycleHz <= EngineTables.TOP_HZ / mips[it] } ?: mips.lastIndex
        val limit = (EngineTables.TOP_HZ / mips[m]).toFloat()
        val fadeFrom = limit * MIP_FADE
        mipA = m
        if (cycleHz > fadeFrom && m < mips.lastIndex) { mipB = m + 1; mipW = ((cycleHz - fadeFrom) / (limit - fadeFrom)).coerceIn(0f, 1f) }
        else { mipB = m; mipW = 0f }
    }

    /** One sample of tone + rush at [rpm], [harsh] 0..1 picking soft..hard, [drive] 0..1 for the rush level. */
    fun next(rpm: Float, harsh: Float, drive: Float): Float {
        val s = spec ?: return 0f
        val t = tables ?: return 0f
        speed += (speedTarget - speed) * speedPole
        phase += rpm * cycleScale * speed
        if (phase >= 1.0) {
            phase -= 1.0
            if (phase >= 1.0) phase = 0.0
            val idle = (1f - rpm / IDLE_LOPE_RPM).coerceIn(0f, 1f)          // a lumpier idle, smoother at speed
            speedTarget = 1f + s.speedJitter * (1f + IDLE_LOPE * idle) * rng.bipolar()
        }
        val f = (phase * s.cylinders).toInt()
        if (f != firing) { firing = f; ampTarget = 1f + s.ampJitter * rng.bipolar(); pulse = 1f }
        amp += (ampTarget - amp) * ampPole
        pulse *= pulseDecay

        val pos = (phase * EngineTables.SIZE).toFloat()
        val i = pos.toInt().coerceIn(0, EngineTables.SIZE - 1)
        val fr = pos - i
        var x = lookup(t.soft[mipA], t.hard[mipA], i, fr, harsh)
        if (mipW > 0f) x += (lookup(t.soft[mipB], t.hard[mipB], i, fr, harsh) - x) * mipW

        x *= amp
        // the pipes: the firing harmonics are a near-flat comb; two fixed resonances and a low-pass that opens with load give
        // the colour, then a speaker-friendly high-pass (door speakers do nothing useful below ~60 Hz)
        formant.step(x); rasp.step(x)
        tone.step(x + formant.bp * s.formantGain + rasp.bp * s.raspGain * (RASP_FLOOR + (1f - RASP_FLOOR) * harsh))
        val piped = tone.lp
        hpState += (piped - hpState) * hpPole
        rush.step(rng.bipolar())
        val rushLevel = s.noise * (RUSH_FLOOR + (1f - RUSH_FLOOR) * drive) * (PULSE_FLOOR + (1f - PULSE_FLOOR) * pulse)
        return piped - hpState + rush.bp * rushLevel * RUSH_GAIN
    }

    private fun lookup(soft: FloatArray, hard: FloatArray, i: Int, fr: Float, harsh: Float): Float {
        val a = soft[i] + (soft[i + 1] - soft[i]) * fr
        val b = hard[i] + (hard[i + 1] - hard[i]) * fr
        return a + (b - a) * harsh
    }

    private companion object {
        const val SECONDS_PER_MINUTE = 60f
        const val AMP_SMOOTH_S = 0.0015
        const val SPEED_SMOOTH_S = 0.004
        const val MIP_FADE = 0.78f
        const val RUSH_DAMPING = 1.1f
        const val RUSH_BASE_HZ = 400f
        const val RUSH_GAIN = 2.2f          // a band-pass passes a fraction of white noise's power: bring it back to the tone's scale
        const val RUSH_FLOOR = 0.25f
        const val PULSE_FLOOR = 0.4f
        const val PULSE_FRACTION = 0.35f    // the rush dies to 1/e in this share of a firing interval
        const val IDLE_LOPE_RPM = 2500f
        const val IDLE_LOPE = 2f
        const val HIGH_PASS_HZ = 60.0
        const val FORMANT_DAMPING = 0.7f
        const val RASP_FLOOR = 0.3f
        const val TONE_DAMPING = 1.2f
    }
}

/**
 * The turbo: a whistle whose pitch and level follow the (smoothed) boost and that is silent at or below zero boost, and the
 * blow-off valve: a burst of band-passed noise whose band sweeps down as it dies.
 */
internal class Turbo(private val sampleRate: Int, private val rng: Rng) {
    private var whistlePhase = 0f
    private var whistleInc = 0f
    private var whistleLevel = 0f
    private val bov = Svf()
    private var bovPeak = 0f
    private var bovHold = 0f
    private var bovEnv = 0f
    private val bovDecay = Dsp.decay(BOV_DECAY_S, sampleRate)
    private val bovAttack = Dsp.pole(BOV_ATTACK_S, sampleRate)

    var whistleHz = 0f
        private set
    var blowOffs = 0
        private set
    val whistleGain: Float get() = whistleLevel

    fun blowOff(strength: Float) {
        bovPeak = strength.coerceIn(0f, 1f); bovHold = bovPeak; blowOffs++
    }

    fun reset() { bovHold = 0f; bovEnv = 0f; bov.reset(); whistleLevel = 0f }

    fun control(spoolKpa: Float, drive: Float, spec: StyleSpec) {
        val boost = spoolKpa.coerceAtLeast(0f)
        whistleHz = (WHISTLE_BASE_HZ + WHISTLE_HZ_PER_KPA * boost).coerceAtMost(WHISTLE_MAX_HZ)
        whistleInc = whistleHz / sampleRate
        val f = (boost / WHISTLE_FULL_KPA).coerceIn(0f, 1f)
        whistleLevel = if (boost <= 0f) 0f else spec.whistle * f * f * (WHISTLE_FLOOR + (1f - WHISTLE_FLOOR) * drive) * WHISTLE_GAIN
        if (bovHold > 0f || bovEnv > SILENT) {
            val left = if (bovPeak > 0f) bovHold / bovPeak else 0f
            bov.tune(BOV_LOW_HZ + (BOV_HIGH_HZ - BOV_LOW_HZ) * left, sampleRate, BOV_DAMPING)
        }
    }

    fun next(spec: StyleSpec): Float {
        var out = 0f
        if (whistleLevel > 0f) {
            whistlePhase += whistleInc
            if (whistlePhase >= 1f) whistlePhase -= 1f
            val x = whistlePhase * SINE_SIZE
            val i = x.toInt() and SINE_MASK
            val s = SINE[i] + (SINE[i + 1] - SINE[i]) * (x - x.toInt())
            out += whistleLevel * (s + WHISTLE_AIR * rng.bipolar() * s)          // a little air on the tone, not a pure sine
        }
        if (bovHold > 0f || bovEnv > SILENT) {
            bovHold *= bovDecay
            if (bovHold < SILENT) bovHold = 0f
            bovEnv += (bovHold - bovEnv) * bovAttack
            bov.step(rng.bipolar())
            out += bov.bp * bovEnv * spec.blowOff * BOV_GAIN
        }
        return out
    }

    private companion object {
        const val WHISTLE_BASE_HZ = 2600f
        const val WHISTLE_HZ_PER_KPA = 45f
        const val WHISTLE_MAX_HZ = 9500f
        const val WHISTLE_FULL_KPA = 100f
        const val WHISTLE_FLOOR = 0.45f
        const val WHISTLE_GAIN = 0.11f
        const val WHISTLE_AIR = 0.25f
        const val BOV_DECAY_S = 0.22
        const val BOV_ATTACK_S = 0.004
        const val BOV_LOW_HZ = 900f
        const val BOV_HIGH_HZ = 3800f
        const val BOV_DAMPING = 0.9f
        const val BOV_GAIN = 1.6f
        const val SILENT = 1e-4f
        const val SINE_SIZE = 1024
        const val SINE_MASK = SINE_SIZE - 1
        val SINE = FloatArray(SINE_SIZE + 1) { sin(Dsp.TWO_PI * it / SINE_SIZE).toFloat() }
    }
}

/**
 * Overrun pops and crackles: armed for a second or two when the throttle snaps shut at high rpm. While armed, pops come at
 * random (thinning out towards the end): a few big low-passed bangs, many small crackles. Each pop is noise through a
 * low-pass tuned per pop, with a fast attack and a short decay.
 */
internal class Overrun(private val sampleRate: Int, private val rng: Rng) {
    private var left = 0
    private var total = 1
    private var rate = 0f
    private var level = 0f
    private var hold = 0f
    private var env = 0f
    private var decay = 0f
    private var comp = 1f
    private val tone = Svf()
    private val attack = Dsp.pole(ATTACK_S, sampleRate)

    var pops = 0
        private set
    val armed: Boolean get() = left > 0

    fun arm(spec: StyleSpec) {
        if (spec.pops <= 0f) return
        total = (spec.popSeconds * (LENGTH_MIN + LENGTH_SPREAD * rng.unit()) * sampleRate).toInt().coerceAtLeast(1)
        left = total; rate = spec.popRate / sampleRate; level = spec.pops
    }

    fun stop() { left = 0 }

    fun reset() { left = 0; hold = 0f; env = 0f; tone.reset() }

    fun next(spec: StyleSpec): Float {
        if (left > 0) {
            left--
            val thin = left.toFloat() / total
            if (rng.unit() < rate * (THIN_FLOOR + thin)) fire(spec)
        }
        if (hold <= 0f && env < SILENT) return 0f
        hold *= decay
        if (hold < SILENT) hold = 0f
        env += (hold - env) * attack
        tone.step(rng.bipolar())
        return tone.lp * env * comp
    }

    private fun fire(spec: StyleSpec) {
        val big = rng.unit() < BIG_SHARE
        val strength = if (big) BIG_MIN + (1f - BIG_MIN) * rng.unit() else CRACKLE_MIN + CRACKLE_SPREAD * rng.unit()
        hold = level * strength * POP_GAIN
        val hz = spec.popTone * (if (big) 1f else CRACKLE_TONE) * (TONE_MIN + TONE_SPREAD * rng.unit())
        tone.tune(hz, sampleRate, POP_DAMPING)
        comp = sqrt(sampleRate / (2f * hz)).coerceAtMost(COMP_MAX)            // a low-pass keeps hz/(sr/2) of white noise's power
        decay = Dsp.decay(if (big) BIG_DECAY_S else CRACKLE_DECAY_S, sampleRate)
        pops++
    }

    private companion object {
        const val ATTACK_S = 0.0006
        const val LENGTH_MIN = 0.7f
        const val LENGTH_SPREAD = 0.6f
        const val THIN_FLOOR = 0.15f
        const val BIG_SHARE = 0.3f
        const val BIG_MIN = 0.55f
        const val CRACKLE_MIN = 0.12f
        const val CRACKLE_SPREAD = 0.25f
        const val CRACKLE_TONE = 2.2f
        const val TONE_MIN = 0.7f
        const val TONE_SPREAD = 0.6f
        const val POP_GAIN = 0.8f
        const val POP_DAMPING = 1.0f
        const val COMP_MAX = 6f
        const val BIG_DECAY_S = 0.018
        const val CRACKLE_DECAY_S = 0.006
        const val SILENT = 1e-4f
    }
}
