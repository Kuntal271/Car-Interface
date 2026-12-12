package dev.kuntal.cockpit.voice.core

/**
 * The last [capacity] samples of the microphone, oldest first on [snapshot]. The wake word's second check re-decodes this window with
 * the full recogniser, so it needs the audio that came before the quick check fired. One fixed array: nothing is allocated per buffer.
 */
class AudioRing(private val capacity: Int) {
    private val data = ShortArray(capacity)
    private var next = 0          // where the next sample goes
    private var size = 0

    fun add(buf: ShortArray, n: Int) {
        for (i in 0 until n) { data[next] = buf[i]; next = (next + 1) % capacity }
        size = minOf(capacity, size + n)
    }

    /** A copy, oldest sample first. */
    fun snapshot(): ShortArray {
        val out = ShortArray(size)
        val start = (next - size + capacity) % capacity
        for (i in 0 until size) out[i] = data[(start + i) % capacity]
        return out
    }

    fun clear() { size = 0; next = 0 }
}
