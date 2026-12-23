package dev.kuntal.cockpit.voice.core.speech

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class SpeechWavTest {
    /** The G.711 decoder, from the standard: what the service does with each byte. */
    private fun decode(b: Byte): Int {
        val u = b.toInt().inv() and 0xFF
        val v = (((u and 0x0F) shl 3) + 0x84 shl ((u shr 4) and 7)) - 0x84
        return if (u and 0x80 != 0) -v else v
    }

    @Test fun samplesSurviveWithinTheCodecsStep() {
        val x = ShortArray(65_536) { (it - 32_768).toShort() }
        val wav = SpeechWav.of(x)
        x.forEachIndexed { i, s ->
            val back = decode(wav[58 + i])
            assertTrue("$s came back as $back", abs(back - s) <= maxOf(8, abs(s.toInt()) / 16) + if (abs(s.toInt()) > 32_635) 700 else 0)
        }
    }

    @Test fun theHeaderSaysWhatIsInside() {
        val w = SpeechWav.of(ShortArray(100), 80)
        fun int(at: Int) = (0..3).sumOf { (w[at + it].toInt() and 0xFF) shl (8 * it) }
        assertEquals("RIFF", String(w, 0, 4)); assertEquals("WAVEfmt ", String(w, 8, 8)); assertEquals("data", String(w, 50, 4))
        assertEquals(w.size - 8, int(4))
        assertEquals(7, w[20].toInt())
        assertEquals(16_000, int(24))
        assertEquals(80, int(54))
        assertEquals(58 + 80, w.size)
    }
}
