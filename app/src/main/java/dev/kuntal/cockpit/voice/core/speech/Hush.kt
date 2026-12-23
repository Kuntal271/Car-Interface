package dev.kuntal.cockpit.voice.core.speech

import kotlin.math.log10
import kotlin.math.sqrt

/**
 * Whether the driver has been silent since their last word, heard on the unit itself, so that nobody has to be asked. "Quiet" is
 * measured against their own voice a moment before: everything since at least [BELOW_DB] softer. Over a loud road it never is, and then the
 * recogniser is asked as before. In 76 made sentences that went on after a second's pause, at four noise levels, talk of a fifth of a
 * second was never taken for quiet (docs/SPEECH.md).
 */
object Hush {
    /** [samples] up to [count], 16 kHz; the last word ended [lastWordMs] into them. */
    fun since(lastWordMs: Int, samples: ShortArray, count: Int): Boolean {
        val frames = count / FRAME
        val end = lastWordMs / FRAME_MS
        val voice = (maxOf(0, end - VOICE_FRAMES) until minOf(end, frames)).map { level(samples, it) }.sorted()
        val after = lastWordMs.plus(TAIL_MS) / FRAME_MS + 1                          // the word dies away first
        if (voice.size < LEAST_VOICE || frames - after < LEAST_QUIET) return false
        val loud = voice[voice.size * LOUD_OF_TEN / TEN]
        return (after until frames).all { level(samples, it) <= loud - BELOW_DB }
    }

    private fun level(samples: ShortArray, frame: Int): Double {
        var sum = 0.0
        for (i in frame * FRAME until (frame + 1) * FRAME) sum += samples[i].toDouble() * samples[i]
        return DB * log10(maxOf(sqrt(sum / FRAME), 1.0))
    }

    const val BELOW_DB = 15
    private const val FRAME_MS = 40
    private const val FRAME = SpeechWav.RATE / 1_000 * FRAME_MS
    private const val VOICE_FRAMES = 75                    // the 3 s before the last word's end
    private const val LEAST_VOICE = 5
    private const val LEAST_QUIET = 3
    private const val TAIL_MS = 150
    private const val LOUD_OF_TEN = 9
    private const val TEN = 10
    private const val DB = 20
}
