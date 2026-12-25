package dev.kuntal.cockpit.voice.android

import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** The cloud voice has no audio to give, and the [reason] as Settings > Meg explains it (VoiceStatus.why). */
class CloudRefusal(val reason: String) : IOException(reason)

/**
 * One sentence's cloud audio fetched ahead ([CloudSpeech.prefetch]) while the sentence before it plays: the chunks are kept as they
 * arrive and played from [stream] when its turn comes, so the next sentence starts without waiting for the network.
 */
class CloudAhead(val say: CloudSpeech.Say) {
    @Volatile private var failure: String? = null
    private val chunks = LinkedBlockingQueue<ByteArray>()
    /** False once nobody will play it: the download stops. It is wanted while it waits and while it plays, not only until it starts. */
    @Volatile var wanted = true

    /** Fetches with [open] until the audio ends or it is no longer [wanted]. Blocking: its own thread. */
    fun fetch(open: () -> HttpURLConnection) {
        try {
            val c = open()
            val why = CloudSpeech.refusal(c)
            if (why == null) c.inputStream.use(::copy)
            end(why ?: DROPPED.takeIf { !wanted })                    // half a sentence is never passed off as the whole of it
        } catch (e: IOException) {
            end(e.javaClass.simpleName)
        }
    }

    /** [why] is set before the end is seen, so [stream] can say why it failed. */
    private fun end(why: String?) { failure = why; chunks.put(if (why == null) END else FAIL) }

    private fun copy(input: InputStream) {
        val buf = ByteArray(CHUNK)
        var n = input.read(buf)
        while (n >= 0 && wanted) {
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
                val next = chunks.poll(WAIT_MS, TimeUnit.MILLISECONDS) ?: throw CloudRefusal("Timeout")
                if (next === END) return -1
                if (next === FAIL) throw CloudRefusal(failure ?: "IOException")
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
        const val DROPPED = "dropped"
        val END = ByteArray(0)
        val FAIL = ByteArray(0)
    }
}
