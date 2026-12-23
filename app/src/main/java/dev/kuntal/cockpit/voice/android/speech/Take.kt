package dev.kuntal.cockpit.voice.android.speech

import dev.kuntal.cockpit.voice.core.speech.Hush
import dev.kuntal.cockpit.voice.core.speech.SpeechWav

/**
 * The audio of one listen, in memory, gone with it. The microphone's thread adds, the asking thread waits for enough of it. Never
 * written to a file.
 */
class Take(before: ShortArray, private val limitMs: Int) {
    private var data = before.copyOf(maxOf(before.size, SpeechWav.RATE * FIRST_SECONDS))
    private var size = before.size
    private var ended = false

    /** False once it is full or ended: the microphone may stop. */
    @Synchronized fun add(buf: ShortArray, n: Int): Boolean {
        if (ended || ms(size) >= limitMs) return false
        if (size + n > data.size) data = data.copyOf(maxOf(data.size * 2, size + n))
        buf.copyInto(data, size, 0, n)
        size += n
        (this as Object).notifyAll()
        return true
    }

    /** No more will come. */
    @Synchronized fun end() { ended = true; (this as Object).notifyAll() }

    /** Waits until there are [untilMs] of audio, or no more will come. Everything so far, as a WAV file, and its length in ms. */
    @Synchronized fun await(untilMs: Int): Pair<ByteArray, Int> {
        waitFor(untilMs)
        return SpeechWav.of(data, size) to ms(size)
    }

    /** Whether nothing was said since [lastWordMs], as far as the sound itself can tell. */
    @Synchronized fun quietSince(lastWordMs: Int): Boolean = Hush.since(lastWordMs, data, size)

    /** Waits like [await], for the length alone. */
    @Synchronized fun waitFor(untilMs: Int) { while (!ended && ms(size) < minOf(untilMs, limitMs)) (this as Object).wait(WAIT_MS) }

    private fun ms(samples: Int) = (samples.toLong() * MS / SpeechWav.RATE).toInt()

    private companion object {
        const val FIRST_SECONDS = 8
        const val MS = 1_000L
        const val WAIT_MS = 1_000L
    }
}
