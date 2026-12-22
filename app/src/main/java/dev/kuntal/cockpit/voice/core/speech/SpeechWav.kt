package dev.kuntal.cockpit.voice.core.speech

/**
 * 16 kHz speech as a WAV file with 8-bit mu-law samples: half the size of plain PCM on the car's mobile data, and no measurable loss of
 * words (docs/SPEECH.md). The one format that needs no codec of the unit.
 */
object SpeechWav {
    const val RATE = 16_000

    fun of(samples: ShortArray, count: Int = samples.size): ByteArray {
        val out = ByteArray(HEADER + count)
        var at = 0
        fun text(s: String) { for (c in s) out[at++] = c.code.toByte() }
        fun number(v: Int, bytes: Int) { repeat(bytes) { out[at++] = (v shr (BITS * it)).toByte() } }
        text("RIFF"); number(HEADER - RIFF_HEAD + count, INT); text("WAVE")
        text("fmt "); number(FMT_SIZE, INT); number(FORMAT_MULAW, SHORT); number(1, SHORT); number(RATE, INT); number(RATE, INT)
        number(1, SHORT); number(BITS, SHORT); number(0, SHORT)
        text("fact"); number(INT, INT); number(count, INT)
        text("data"); number(count, INT)
        for (i in 0 until count) out[at++] = mulaw(samples[i].toInt())
        return out
    }

    /** G.711: a sign, the position of the highest bit (the segment), and the four bits below it, all inverted. */
    private fun mulaw(sample: Int): Byte {
        val sign = if (sample < 0) SIGN else 0
        val m = minOf(if (sample < 0) -sample else sample, CLIP) + BIAS
        val segment = LOWEST_SEGMENT_ZEROS - Integer.numberOfLeadingZeros(m)
        return (sign or (segment shl MANTISSA_BITS) or ((m shr (segment + SEGMENT_SHIFT)) and MANTISSA)).inv().toByte()
    }

    private const val HEADER = 58
    private const val RIFF_HEAD = 8
    private const val FMT_SIZE = 18
    private const val FORMAT_MULAW = 7
    private const val BITS = 8
    private const val INT = 4
    private const val SHORT = 2
    private const val SIGN = 0x80
    private const val CLIP = 32_635
    private const val BIAS = 132
    private const val LOWEST_SEGMENT_ZEROS = 24          // leading zeros of 132..255, the lowest segment
    private const val MANTISSA_BITS = 4
    private const val MANTISSA = 0x0F
    private const val SEGMENT_SHIFT = 3
}
