package dev.kuntal.cockpit.sound.synth

import dev.kuntal.cockpit.data.EngineStyle
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sin

/**
 * What makes one engine sound like itself. The waveform of one full engine cycle (two turns of the crank) is built from one
 * exhaust pulse per cylinder, each at its own place in the cycle ([offsets], as a fraction of the cycle) and with its own
 * strength ([amps]): an even four is evenly spaced and nearly equal, the V8's per-bank pattern is what makes the burble.
 * A pulse is a damped ring ([ring] and [ring2], in multiples of the firing frequency, dying at [decay] per firing interval)
 * over a smooth pressure bump ([body]). The soft and hard tables roll the harmonics off at different corners (in firing
 * harmonics): the synth crossfades between them with throttle and load. The defaults are the Sport 4.
 */
@Suppress("MagicNumber")      // a table of DSP coefficients: the numbers are the sound, each named by its parameter
internal class StyleSpec(
    val cylinders: Int = 4,
    val offsets: DoubleArray = doubleArrayOf(0.0, 0.25, 0.5, 0.75),
    val amps: DoubleArray = doubleArrayOf(1.0, 0.94, 0.98, 0.92),
    val decay: Double = 7.0,
    val ring: Double = 3.0,
    val ring2: Double = 9.5,
    val ring2Amount: Double = 0.5,
    val body: Double = 1.0,
    val bodyRate: Double = 70.0,
    val softCorner: Double = 25.0,
    val softSlope: Double = 1.0,
    val hardCorner: Double = 80.0,
    val hardSlope: Double = 0.8,
    val speedJitter: Float = 0.006f,        // per-cycle speed wobble (combustion variation), fraction
    val ampJitter: Float = 0.08f,           // per-firing strength wobble, fraction
    val noise: Float = 0.16f,               // intake / exhaust rush, relative to the tone
    val noiseMul: Float = 7f,               // its band centre, in multiples of the firing frequency
    val harsh: Float = 0.9f,                // how hard the waveshaper is driven at full load
    val whistle: Float = 0.25f,             // turbo whistle level (0 = no turbo)
    val blowOff: Float = 0.35f,             // blow-off valve level (0 = none)
    val pops: Float = 0.4f,                 // overrun pop level (0 = none)
    val popRate: Float = 9f,                // pops per second at the start of an overrun
    val popSeconds: Float = 1.4f,           // how long an overrun crackles
    val popTone: Float = 1800f,             // pop low-pass centre, Hz (low = boom, high = crack)
    val popMinRpm: Double = 3000.0,         // no pops below this
    val formantHz: Float = 420f,            // fixed exhaust-pipe resonance (does not move with rpm): the body at idle
    val formantGain: Float = 1.6f,
    val raspHz: Float = 1700f,              // fixed upper resonance, brought in with load: the rasp
    val raspGain: Float = 1.2f,
    val darkHz: Float = 1500f,              // the tone's low-pass at idle / no load (fixed in Hz, like a real exhaust's)
    val brightHz: Float = 6000f,            // ... and at full load
) {
    companion object {
        val SPORT4 = StyleSpec()        // the defaults above are the Sport 4

        // Cross-plane V8: the firings alternate between the banks unevenly (L R L L R L R R), so each bank's exhaust pulses
        // arrive bunched; strengths and a few per cent of timing per cylinder reproduce that lope.
        val V8 = StyleSpec(
            cylinders = 8,
            offsets = doubleArrayOf(0.0, 0.131, 0.246, 0.384, 0.494, 0.628, 0.742, 0.880),
            amps = doubleArrayOf(1.0, 0.74, 0.97, 0.83, 0.78, 1.0, 0.72, 0.9),
            decay = 5.0, ring = 1.8, ring2 = 5.0, ring2Amount = 0.3, body = 1.2, bodyRate = 35.0,
            softCorner = 12.0, softSlope = 1.2, hardCorner = 40.0, hardSlope = 1.0,
            speedJitter = 0.01f, ampJitter = 0.12f, noise = 0.1f, noiseMul = 3f, harsh = 0.6f,
            whistle = 0f, blowOff = 0f, pops = 0.7f, popRate = 6f, popSeconds = 2.0f, popTone = 700f, popMinRpm = 2500.0,
            formantHz = 190f, formantGain = 2.0f, raspHz = 650f, raspGain = 0.7f, darkHz = 700f, brightHz = 2600f,
        )

        val RALLY = StyleSpec(
            cylinders = 4, offsets = doubleArrayOf(0.0, 0.254, 0.5, 0.746), amps = doubleArrayOf(1.0, 0.88, 0.97, 0.86),
            decay = 6.0, ring = 2.5, ring2 = 8.0, ring2Amount = 0.45, body = 1.0, bodyRate = 60.0,
            softCorner = 20.0, softSlope = 1.0, hardCorner = 70.0, hardSlope = 0.8,
            speedJitter = 0.008f, ampJitter = 0.1f, noise = 0.22f, noiseMul = 6f, harsh = 1.0f,
            whistle = 1.0f, blowOff = 1.0f, pops = 1.0f, popRate = 12f, popSeconds = 2.2f, popTone = 1300f, popMinRpm = 3000.0,
            formantHz = 330f, formantGain = 1.6f, raspHz = 1250f, raspGain = 1.0f, darkHz = 1200f, brightHz = 5000f,
        )

        fun of(style: EngineStyle): StyleSpec? = when (style) {
            EngineStyle.Off -> null
            EngineStyle.Sport4 -> SPORT4
            EngineStyle.V8 -> V8
            EngineStyle.Rally -> RALLY
        }
    }
}

/**
 * One engine cycle as band-limited wavetables: [soft] and [hard] for each of [MIP_HARMONICS] (the highest cycle harmonic kept),
 * so that no harmonic passes ~18 kHz at any rpm the synth plays (no aliasing). Each table has a guard sample at the end for
 * interpolation. Built once per style (a few milliseconds: one forward FFT, six inverse).
 */
internal class EngineTables private constructor(val spec: StyleSpec, val soft: Array<FloatArray>, val hard: Array<FloatArray>) {
    companion object {
        const val SIZE = 4096
        /** Cycle harmonics kept per level; level m is usable while cycle Hz * MIP_HARMONICS[m] stays under [TOP_HZ]. */
        val MIP_HARMONICS = intArrayOf(640, 320, 160)
        const val TOP_HZ = 18_000.0

        private val cache = HashMap<StyleSpec, EngineTables>()

        @Synchronized fun of(spec: StyleSpec): EngineTables = cache.getOrPut(spec) { build(spec) }

        private fun build(spec: StyleSpec): EngineTables {
            val re = DoubleArray(SIZE) { cycleSample(spec, it.toDouble() / SIZE) }
            val im = DoubleArray(SIZE)
            Dsp.fft(re, im, inverse = false)
            val soft = levels(re, im, spec.cylinders, spec.softCorner, spec.softSlope)
            val hard = levels(re, im, spec.cylinders, spec.hardCorner, spec.hardSlope)
            return EngineTables(spec, soft, hard)
        }

        /** The time-domain cycle: every cylinder's pulse, wrapped round the cycle so the table loops seamlessly. */
        private fun cycleSample(spec: StyleSpec, phase: Double): Double {
            var sum = 0.0
            for (c in 0 until spec.cylinders) {
                var u = phase - spec.offsets[c]
                u -= floor(u)
                u *= spec.cylinders                         // firing intervals since this cylinder fired
                val ring = sin(Dsp.TWO_PI * spec.ring * u) + spec.ring2Amount * sin(Dsp.TWO_PI * spec.ring2 * u)
                val x = u * spec.bodyRate
                sum += spec.amps[c] * (exp(-spec.decay * u) * ring + spec.body * x * exp(1.0 - x))
            }
            return sum
        }

        private fun levels(re: DoubleArray, im: DoubleArray, cyl: Int, corner: Double, slope: Double): Array<FloatArray> {
            var norm = 0.0
            return Array(MIP_HARMONICS.size) { m ->
                val r = DoubleArray(SIZE); val i = DoubleArray(SIZE)
                for (h in 1..MIP_HARMONICS[m]) {
                    val g = 1.0 / (1.0 + (h.toDouble() / cyl / corner).pow(slope))
                    r[h] = re[h] * g; i[h] = im[h] * g; r[SIZE - h] = re[SIZE - h] * g; i[SIZE - h] = im[SIZE - h] * g
                }
                Dsp.fft(r, i, inverse = true)
                if (m == 0) norm = 1.0 / (r.maxOf { abs(it) }.takeIf { it > 0.0 } ?: 1.0)      // every level shares the full one's scale
                FloatArray(SIZE + 1) { (r[it % SIZE] * norm).toFloat() }
            }
        }
    }
}
