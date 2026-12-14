package dev.kuntal.cockpit.sound.synth

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.tan

/** xorshift32 noise: no allocation, no locking (java.util.Random synchronises and boxes nothing, but is three times slower). */
internal class Rng(seed: Int) {
    private var s = if (seed == 0) SEED_FALLBACK else seed

    fun nextInt(): Int {
        var x = s
        x = x xor (x shl SHIFT_A); x = x xor (x ushr SHIFT_B); x = x xor (x shl SHIFT_C)
        s = x
        return x
    }

    /** Uniform in -1..1. */
    fun bipolar(): Float = nextInt() * INV_INT

    /** Uniform in 0..1. */
    fun unit(): Float = (nextInt() ushr UNIT_SHIFT) * INV_24

    private companion object {
        const val SEED_FALLBACK = 0x2545F491
        const val SHIFT_A = 13                  // Marsaglia's xorshift32 triple
        const val SHIFT_B = 17
        const val SHIFT_C = 5
        const val UNIT_SHIFT = 8                // keep the top 24 bits: exact in a Float
        const val INV_INT = 1f / Int.MAX_VALUE
        const val INV_24 = 1f / (1 shl 24)
    }
}

/**
 * State-variable filter in the zero-delay ("TPT") form: unconditionally stable at any tuning, so a cutoff that moves every
 * control block can never make it blow up. Gives low-pass and band-pass from one step.
 */
internal class Svf {
    private var ic1 = 0f
    private var ic2 = 0f
    private var a1 = 1f
    private var a2 = 0f
    private var a3 = 0f
    var bp = 0f
        private set
    var lp = 0f
        private set

    /** [damping] = 1/Q (2 = very broad, 0.2 = ringing). */
    fun tune(hz: Float, sampleRate: Int, damping: Float) {
        val fc = hz.coerceIn(MIN_HZ, sampleRate * MAX_FRACTION)
        val g = tan(PI * fc / sampleRate).toFloat()
        a1 = 1f / (1f + g * (g + damping)); a2 = g * a1; a3 = g * a2
    }

    fun step(x: Float) {
        val v3 = x - ic2
        val v1 = a1 * ic1 + a2 * v3
        val v2 = ic2 + a2 * ic1 + a3 * v3
        ic1 = 2f * v1 - ic1; ic2 = 2f * v2 - ic2
        bp = v1; lp = v2
    }

    fun reset() { ic1 = 0f; ic2 = 0f; bp = 0f; lp = 0f }

    private companion object {
        const val MIN_HZ = 20f
        const val MAX_FRACTION = 0.45f
    }
}

internal object Dsp {
    const val TWO_PI = 2.0 * PI

    /** Per-sample one-pole coefficient for a time constant of [seconds]. */
    fun pole(seconds: Double, sampleRate: Int): Float = (1.0 - exp(-1.0 / (seconds * sampleRate))).toFloat()

    /** Per-sample multiplier that decays to 1/e in [seconds]. */
    fun decay(seconds: Double, sampleRate: Int): Float = exp(-1.0 / (seconds * sampleRate)).toFloat()

    /**
     * Soft clip: the (3,2) Padé form of tanh, exact at 0 and reaching +-1 at +-3; the input is clamped there, so the output is
     * always within -1..1 and never NaN for a finite input.
     */
    fun softClip(x: Float): Float {
        val c = x.coerceIn(-CLIP_IN, CLIP_IN)
        val c2 = c * c
        return c * (PADE_A + c2) / (PADE_A + PADE_B * c2)
    }

    private const val CLIP_IN = 3f
    private const val PADE_A = 27f
    private const val PADE_B = 9f

    /** In-place radix-2 complex FFT ([re].size a power of two). The inverse is scaled by 1/n. Only used to build tables. */
    fun fft(re: DoubleArray, im: DoubleArray, inverse: Boolean) {
        val n = re.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }
            j = j xor bit
            if (i < j) { val tr = re[i]; re[i] = re[j]; re[j] = tr; val ti = im[i]; im[i] = im[j]; im[j] = ti }
        }
        var len = 2
        while (len <= n) {
            val ang = TWO_PI / len * if (inverse) 1 else -1
            val wr = cos(ang); val wi = sin(ang)
            val half = len / 2
            for (start in 0 until n step len) {
                var cr = 1.0; var ci = 0.0
                for (k in 0 until half) {
                    val a = start + k; val b = a + half
                    val vr = re[b] * cr - im[b] * ci; val vi = re[b] * ci + im[b] * cr
                    re[b] = re[a] - vr; im[b] = im[a] - vi; re[a] += vr; im[a] += vi
                    val nr = cr * wr - ci * wi; ci = cr * wi + ci * wr; cr = nr
                }
            }
            len = len shl 1
        }
        if (inverse) for (i in 0 until n) { re[i] /= n; im[i] /= n }
    }
}
