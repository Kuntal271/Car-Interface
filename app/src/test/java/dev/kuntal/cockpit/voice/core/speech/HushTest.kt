package dev.kuntal.cockpit.voice.core.speech

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class HushTest {
    private val rnd = java.util.Random(4)
    private fun part(ms: Int, loud: Double) = ShortArray(ms * 16) { (loud * sin(2 * PI * 180 * it / 16_000) + rnd.nextGaussian() * 20).toInt().toShort() }
    private fun since(lastWordMs: Int, vararg parts: ShortArray) = parts.reduce { a, b -> a + b }.let { Hush.since(lastWordMs, it, it.size) }

    @Test fun silenceAfterTheLastWord() = assertTrue(since(1_000, part(1_000, 6_000.0), part(600, 0.0)))

    @Test fun aSteadyRoadUnderTheVoiceIsStillQuiet() = assertTrue(since(1_000, part(1_000, 6_000.0), part(600, 700.0)))

    @Test fun goingOnTalkingIsHeardWithinAFifthOfASecond() {
        assertFalse(since(1_000, part(1_000, 6_000.0), part(800, 0.0), part(200, 6_000.0)))
        assertFalse("softer than before", since(1_000, part(1_000, 6_000.0), part(800, 0.0), part(200, 2_000.0)))
    }

    /** Over loud music it cannot tell, and says no: the recogniser is asked, as before. */
    @Test fun loudNoiseIsNeverQuiet() = assertFalse(since(1_000, part(1_000, 6_000.0), part(600, 2_500.0)))

    @Test fun tooLittleToTell() {
        assertFalse(since(1_000, part(1_000, 6_000.0), part(200, 0.0)))
        assertFalse(since(100, part(100, 6_000.0), part(600, 0.0)))
        assertFalse(Hush.since(0, ShortArray(0), 0))
        assertFalse("a last word said to end after the sound does", since(5_000, part(1_000, 6_000.0)))
    }
}
