package dev.kuntal.cockpit.sound.synth

import dev.kuntal.cockpit.data.EngineStyle

/** One reading for the synth. Any value may be missing (null), and none is trusted: NaN, infinite or negative counts as missing. */
data class EngineInput(
    val rpm: Double?,
    val throttlePct: Double? = null,
    val loadPct: Double? = null,
    val boostKpa: Double? = null,        // gauge: negative = vacuum
    val speedKmh: Double? = null,
)

/**
 * A synthetic engine note, generated live: 16-bit mono PCM at [sampleRate], block by block (see [render]). Pure Kotlin, no
 * allocation per block, so it runs on the player's audio thread and in plain JVM tests alike.
 *
 * Readings arrive a few times a second ([update]); between them every parameter glides per sample (rpm, load, boost, the fade,
 * the volume), so a 1500 rpm jump in one OBD reply is a quick sweep, never a click. Missing rpm (or a stopped engine) fades
 * the sound out; [style] Off, or a style change, fades out first and then switches. Events come from the readings themselves:
 * a throttle that snaps shut on boost fires the blow-off valve, a lift at high rpm while the revs fall arms the overrun pops.
 */
class EngineSynth(val sampleRate: Int = SAMPLE_RATE, seed: Int = 1) {
    /** The style asked for; the sound fades out and back in when it changes. */
    @Volatile var style: EngineStyle = EngineStyle.Off

    /** 0..100, as in Settings; perceived-linear (squared), glided. */
    @Volatile var volume: Int = 100

    private val rng = Rng(seed)
    private val core = EngineCore(sampleRate, rng)
    private val turbo = Turbo(sampleRate, rng)
    private val overrun = Overrun(sampleRate, rng)

    private var active = EngineStyle.Off
    private var spec: StyleSpec? = null

    // targets (set at reading rate) and their per-sample glides
    private var running = false
    private var rpmT = 0f
    private var rpm = 0f
    private var driveT = 0f
    private var drive = 0f
    private var spoolT = 0f
    private var spool = 0f
    private var gain = 0f
    private var vol = 0f
    private val rpmPole = Dsp.pole(RPM_GLIDE_S, sampleRate)
    private val drivePole = Dsp.pole(DRIVE_GLIDE_S, sampleRate)
    private val spoolPole = Dsp.pole(SPOOL_GLIDE_S, sampleRate)
    private val volPole = Dsp.pole(VOLUME_GLIDE_S, sampleRate)
    private val fadeIn = 1f / (FADE_IN_S * sampleRate)
    private val fadeOut = 1f / (FADE_OUT_S * sampleRate)

    // event detection, on the synth's own sample clock
    private var clock = 0L
    private var lastRpm: Float? = null
    private var lastSpeed: Double? = null
    private var lastOn = Long.MIN_VALUE / 2
    private var lastHard = Long.MIN_VALUE / 2
    private var popsArmed = false
    private var bovDone = true

    /** Silent and idle: nothing is playing and nothing is fading. The player may close its track. */
    val silent: Boolean get() = gain <= 0f && (!running || style == EngineStyle.Off)

    // diagnostics (tests, the listening samples)
    val firingHz: Float get() = core.firingHz
    val whistleHz: Float get() = turbo.whistleHz
    val whistleLevel: Float get() = turbo.whistleGain
    val blowOffs: Int get() = turbo.blowOffs
    val pops: Int get() = overrun.pops
    var recoveries = 0
        private set

    /** A new reading (or null: no data). Cheap; call it whenever one arrives. */
    fun update(input: EngineInput?) {
        val r = input?.rpm?.takeIf { it.isFinite() && it >= MIN_RUNNING_RPM }?.coerceAtMost(MAX_RPM)?.toFloat()
        if (r == null || input == null) { running = false; lastRpm = null; return }
        val throttle = pct(input.throttlePct) ?: pct(input.loadPct) ?: DEFAULT_THROTTLE
        val load = pct(input.loadPct) ?: throttle
        val boost = input.boostKpa?.takeIf { it.isFinite() }?.coerceIn(MIN_BOOST, MAX_BOOST) ?: 0.0
        val speed = input.speedKmh?.takeIf { it.isFinite() && it >= 0.0 }
        if (!running && gain <= 0f) { rpm = r; drive = driveOf(throttle, load) }        // starting from silence: no glide up from 0
        running = true
        rpmT = r
        driveT = driveOf(throttle, load)
        spoolT = boost.coerceAtLeast(0.0).toFloat()
        events(r, throttle, speed)
        lastRpm = r; lastSpeed = speed
    }

    private fun events(r: Float, throttle: Double, speed: Double?) {
        val s = spec ?: return
        if (throttle > ON_THROTTLE) { lastOn = clock; popsArmed = false }
        if (throttle > HARD_THROTTLE) { lastHard = clock; bovDone = false }
        blowOff(throttle, s)
        overrun(r, throttle, speed, s)
    }

    /** The throttle snapped shut (from over half) within 0.6 s while there was boost: once per such lift. */
    private fun blowOff(throttle: Double, s: StyleSpec) {
        val snapped = !bovDone && throttle < SHUT_THROTTLE && clock - lastHard < seconds(BOV_WINDOW_S)
        val onBoost = spool > BOV_MIN_KPA && s.blowOff > 0f
        if (snapped && onBoost) { turbo.blowOff(spool / BOV_FULL_KPA); bovDone = true }
    }

    /** Closed throttle at high revs, soon after a lift, with the revs (or the speed) falling: crackle for a second or two. */
    private fun overrun(r: Float, throttle: Double, speed: Double?, s: StyleSpec) {
        val prevRpm = lastRpm
        val prevSpeed = lastSpeed
        val revsFalling = prevRpm != null && r < prevRpm
        val slowing = speed != null && prevSpeed != null && speed < prevSpeed
        val falling = revsFalling || slowing
        val lifted = throttle <= LIFT_THROTTLE && clock - lastOn < seconds(LIFT_WINDOW_S)
        when {
            throttle > CANCEL_THROTTLE || r < s.popMinRpm - POP_CANCEL_BELOW -> overrun.stop()
            !popsArmed && lifted && r >= s.popMinRpm && falling -> { overrun.arm(s); popsArmed = true }
        }
    }

    /**
     * Fills [frames] samples of [out] from [offset]. Always within -32767..32767 and never NaN: a non-finite value (which the
     * input guards should make impossible) resets the voices and is counted in [recoveries].
     */
    fun render(out: ShortArray, offset: Int = 0, frames: Int = out.size - offset) {
        var i = 0
        while (i < frames) {
            val n = minOf(CONTROL_BLOCK, frames - i)
            block(out, offset + i, n)
            i += n
        }
        clock += frames
    }

    private fun block(out: ShortArray, at: Int, n: Int) {
        switchStyle()
        val s = spec
        if (s == null) { out.fill(0, at, at + n); return }
        val gainT = if (running && style == active) 1f else 0f
        val volT = (volume.coerceIn(0, VOLUME_MAX) / VOLUME_MAX.toFloat()).let { it * it }
        core.control(rpm, drive)
        turbo.control(spool, drive, s)
        for (k in 0 until n) {
            rpm += (rpmT - rpm) * rpmPole
            drive += (driveT - drive) * drivePole
            spool += (spoolT - spool) * spoolPole
            vol += (volT - vol) * volPole
            gain = if (gainT > gain) (gain + fadeIn).coerceAtMost(gainT) else (gain - fadeOut).coerceAtLeast(gainT)
            out[at + k] = if (gain <= 0f) 0 else sample(s)
        }
    }

    private fun sample(s: StyleSpec): Short {
        val harsh = drive * s.harsh
        val loud = (LOUD_FLOOR + (1f - LOUD_FLOOR) * drive) * (RPM_LOUD_FLOOR + (1f - RPM_LOUD_FLOOR) * (rpm / LOUD_RPM).coerceAtMost(1f))
        val x = core.next(rpm, harsh, drive) * loud * TONE_MIX + turbo.next(s) + overrun.next(s)
        val y = Dsp.softClip(x * (1f + harsh * DRIVE_GAIN)) * gain * vol * HEADROOM
        if (!y.isFinite()) { recover(); return 0 }
        return (y * FULL_SCALE).toInt().coerceIn(-FULL_SCALE, FULL_SCALE).toShort()
    }

    /** A pending style change takes effect once the old one has faded out. */
    private fun switchStyle() {
        if (active == style || gain > 0f) return
        active = style
        spec = StyleSpec.of(active)
        spec?.let { core.setStyle(it) }
        turbo.reset(); overrun.reset()
    }

    private fun recover() {
        recoveries++
        rpm = rpmT; drive = driveT; spool = spoolT
        turbo.reset(); overrun.reset()
        spec?.let { core.setStyle(it) }
    }

    private fun seconds(s: Double): Long = (s * sampleRate).toLong()

    companion object {
        private fun pct(v: Double?): Double? = v?.takeIf { it.isFinite() && it >= 0.0 }?.coerceAtMost(PERCENT)

        private fun driveOf(throttle: Double, load: Double): Float = ((THROTTLE_SHARE * throttle + (1 - THROTTLE_SHARE) * load) / PERCENT).toFloat()

        const val SAMPLE_RATE = 48_000
        const val FULL_SCALE = 32_767
        const val MIN_RUNNING_RPM = 300.0          // below this the engine is cranking or stopped
        const val MAX_RPM = 9_000.0
        private const val VOLUME_MAX = 100
        private const val PERCENT = 100.0
        private const val DEFAULT_THROTTLE = 15.0
        private const val THROTTLE_SHARE = 0.65
        private const val MIN_BOOST = -100.0
        private const val MAX_BOOST = 250.0
        private const val CONTROL_BLOCK = 64
        private const val RPM_GLIDE_S = 0.08
        private const val DRIVE_GLIDE_S = 0.09
        private const val SPOOL_GLIDE_S = 0.35
        private const val VOLUME_GLIDE_S = 0.05
        private const val FADE_IN_S = 0.4f
        private const val FADE_OUT_S = 0.6f
        private const val LOUD_FLOOR = 0.5f
        private const val RPM_LOUD_FLOOR = 0.7f
        private const val LOUD_RPM = 6000f
        private const val DRIVE_GAIN = 0.8f
        private const val TONE_MIX = 0.7f
        private const val HEADROOM = 0.85f
        private const val ON_THROTTLE = 25.0
        private const val HARD_THROTTLE = 50.0
        private const val SHUT_THROTTLE = 15.0
        private const val LIFT_THROTTLE = 3.0
        private const val CANCEL_THROTTLE = 8.0
        private const val BOV_WINDOW_S = 0.6
        private const val BOV_MIN_KPA = 35f
        private const val BOV_FULL_KPA = 110f
        private const val LIFT_WINDOW_S = 1.5
        private const val POP_CANCEL_BELOW = 800.0
    }
}
