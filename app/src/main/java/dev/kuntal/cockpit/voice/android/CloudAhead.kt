package dev.kuntal.cockpit.voice.android

import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * One sentence's cloud audio fetched ahead ([CloudSpeech.prefetch]) while the sentence before it plays: the chunks are kept as they
 * arrive and played from [stream] when its turn comes, so the next sentence starts without waiting for the network.
 */
class CloudAhead(val text: String) {
    private val chunks = LinkedBlockingQueue<ByteArray>()

    /** Fetches with [open] until the audio ends or it is no longer [stillWanted]. Blocking: its own thread. */
    fun fetch(stillWanted: () -> Boolean, open: () -> HttpURLConnection) {
        try {
            val c = open()
            if (c.responseCode == HttpURLConnection.HTTP_OK) {
                c.inputStream.use { copy(it, stillWanted) }
                chunks.put(END)
            } else {
                c.disconnect()
                chunks.put(FAIL)
            }
        } catch (_: IOException) {
            chunks.put(FAIL)
        }
    }

    private fun copy(input: InputStream, stillWanted: () -> Boolean) {
        val buf = ByteArray(CHUNK)
        var n = input.read(buf)
        while (n >= 0 && stillWanted()) {
            if (n > 0) chunks.put(buf.copyOf(n))
            n = input.read(buf)
        }
    }

    /** The audio as a stream: blocks for the next chunk, ends with the audio, fails when the fetch failed or nothing comes in time. */
    fun stream(): InputStream = object : InputStream() {
        private var cur = ByteArray(0)
        private var pos = 0

        override fun read(): Int {
            val b = ByteArray(1)
            return if (read(b, 0, 1) < 0) -1 else b[0].toInt() and BYTE
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (pos >= cur.size) {
                val next = chunks.poll(WAIT_MS, TimeUnit.MILLISECONDS) ?: throw IOException("ahead: timeout")
                if (next === END) return -1
                if (next === FAIL) throw IOException("ahead: failed")
                cur = next
                pos = 0
            }
            val n = minOf(len, cur.size - pos)
            System.arraycopy(cur, pos, b, off, n)
            pos += n
            return n
        }
    }

    private companion object {
        const val CHUNK = 4_096
        const val BYTE = 0xFF
        const val WAIT_MS = 4_000L
        val END = ByteArray(0)
        val FAIL = ByteArray(0)
    }
}
