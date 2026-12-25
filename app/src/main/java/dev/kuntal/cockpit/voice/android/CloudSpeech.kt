package dev.kuntal.cockpit.voice.android

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import dev.kuntal.cockpit.voice.core.CloudAnswer
import dev.kuntal.cockpit.voice.core.CloudVoice
import dev.kuntal.cockpit.voice.core.Mood
import org.json.JSONObject
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Meg's cloud voice: a speech model on OpenRouter, streamed as 24 kHz PCM and played as it arrives (first audio in about half a
 * second, measured). One reply at a time; [stop] cuts it at once. Network and playback run on their own thread; the callbacks come from it.
 */
class CloudSpeech(
    private val attrs: AudioAttributes,
    private val base: String = "https://openrouter.ai/api/v1",
    private val firstSoundMs: Long = FIRST_SOUND_MS,
) {
    private val generation = AtomicInteger()
    @Volatile private var track: AudioTrack? = null

    /**
     * Speaks [say] with its voice. [onFail] when no audio came at all (no network, a rejected key,
     * no sound within [firstSoundMs]), so the caller can say it with the phone's voice instead; otherwise [onDone] once it has been
     * heard, or stopped.
     */
    fun speak(key: String, say: Say, onDone: () -> Unit, onFail: (String) -> Unit) {
        // Fetched ahead while the sentence before it played ([prefetch]): it plays from what has already arrived.
        // Only the audio it plays is used up: the next sentence's, fetched while this one was cut and is said again, is kept.
        val a = ahead?.takeIf { it.say == say }
        if (a != null) ahead = null
        playing?.wanted = false
        playing = a                                          // still being fetched, perhaps: it goes on while it plays
        val r = Reply(generation.incrementAndGet(), a, onDone, onFail)
        timer.schedule(r::late, firstSoundMs, TimeUnit.MILLISECONDS)
        Thread({ run(r, key, say) }, "meg-cloud-voice").start()
    }

    /**
     * One [speak]. Its first sound and the end of the wait for it come on two threads: whoever [settle]s it first decides whether
     * the cloud voice says it or the phone's does, never both.
     */
    private inner class Reply(val g: Int, val ahead: CloudAhead?, val onDone: () -> Unit, val onFail: (String) -> Unit) {
        private val settled = AtomicBoolean()
        /** Its own thread only: it has begun to sound. */
        var heard = false
            private set
        /** True for the first to ask. */
        fun settle(): Boolean = settled.compareAndSet(false, true)

        /** The first sound is here: [t] plays, or false when it is too late and the phone's voice has it. */
        fun begins(t: AudioTrack): Boolean {
            heard = settle()
            if (heard) t.play()
            return heard
        }

        /**
         * Nothing was heard in time. The timeouts of the connection do not cover this wait: they count for each address and each
         * read, and the name look-up has none, so in a dead zone she was silent for 8 s or until the turn's deadline.
         */
        fun late() {
            if (!settle() || !generation.compareAndSet(g, g + 1)) return          // heard, or stopped meanwhile
            ahead?.wanted = false
            onFail("Timeout")
        }
    }

    /** Its thread ends by itself once she is quiet. */
    private val timer = ScheduledThreadPoolExecutor(1) { r -> Thread(r, "meg-cloud-wait").apply { isDaemon = true } }.apply {
        setKeepAliveTime(TIMER_IDLE_S, TimeUnit.SECONDS)
        allowCoreThreadTimeOut(true)
    }

    /**
     * Starts fetching [say]'s audio now, to be played by the [speak] of the same text that follows (the next sentence of a
     * streamed reply, while this one plays). One at a time; a [speak] of other text or a [stop] drops it.
     */
    fun prefetch(key: String, say: Say) {
        val a = CloudAhead(say)
        ahead?.wanted = false
        ahead = a
        Thread({ a.fetch { request(key, say) } }, "meg-cloud-ahead").start()
    }

    /**
     * Any thread: the reply being spoken stops now; its [speak] callbacks do not come. [cut]: a turn prompt cuts in (AudioArbiter's
     * cut) and the sentence is said again from its start afterwards, so the next sentence's audio fetched ahead is kept.
     */
    fun stop(cut: Boolean = false) {
        generation.incrementAndGet()
        playing?.wanted = false
        playing = null
        if (!cut) { ahead?.wanted = false; ahead = null }
        track?.let { runCatching { it.pause(); it.flush() } }
    }

    @Volatile private var ahead: CloudAhead? = null              // fetched for the next sentence
    @Volatile private var playing: CloudAhead? = null            // fetched ahead, and being said now

    /** 1 normally; lower while another app speaks over her (Google Maps' voice). Applies to the sentence playing and the next. */
    @Volatile var volume = 1f
        set(v) { field = v; track?.let { runCatching { it.setVolume(v) } } }

    private fun run(r: Reply, key: String, say: Say) {
        val result = try {
            if (r.ahead != null) sound(r, r.ahead.stream()) else play(r, request(key, say))
        } catch (e: CloudRefusal) {
            e.reason
        } catch (e: IOException) {
            e.javaClass.simpleName
        } catch (@Suppress("TooGenericExceptionCaught") e: RuntimeException) {
            // Last stop on a bare thread: AudioTrack throws UnsupportedOperationException when the audio device is busy, and an
            // uncaught throw here would take down the whole launcher, not just this reply.
            e.javaClass.simpleName
        }
        if (r.g != generation.get()) return
        if (result == null) r.onDone() else if (r.heard || r.settle()) r.onFail(result)       // else given up on this moment ([Reply.late])
    }

    /** Plays the answer as it arrives: null once it was heard (or stopped after it began), else why nothing was heard. */
    private fun play(r: Reply, c: HttpURLConnection): String? {
        refusal(c)?.let { return it }
        return c.inputStream.use { sound(r, it) }
    }

    /** Plays [input] as it arrives: null once it was heard (or stopped after it began), else why nothing was heard. */
    private fun sound(r: Reply, input: InputStream): String? {
        val t = open().also { track = it }
        try {
            val frames = pump(r, input, t)
            if (frames == 0L) return "no audio"
            drain(t, frames, r.g)
            return null
        } finally {
            runCatching { t.stop() }
            t.release()
            if (track === t) track = null
        }
    }

    /** Copies the stream into [t] until it ends or is stopped; starts playing at the first sound. Returns the frames written. */
    private fun pump(r: Reply, input: InputStream, t: AudioTrack): Long {
        val buf = ByteArray(CHUNK)
        var carry = -1                                       // an odd byte left from the last read: PCM samples are 2 bytes
        var frames = 0L
        var n = input.read(buf)
        while (n >= 0 && r.g == generation.get()) {
            val (bytes, len, odd) = whole(buf, n, carry)
            carry = odd
            if (len > 0) {
                if (frames == 0L && !r.begins(t)) return 0
                t.write(bytes, 0, len)
                frames += len / 2
            }
            // The network stalled after she started talking: what was heard stays heard. Failing here made the phone's voice say
            // the whole sentence again from the top.
            n = try { input.read(buf) } catch (e: IOException) { if (frames > 0) -1 else throw e }
        }
        return frames
    }

    /** Waits until what was written has been played (MODE_STREAM keeps playing what is queued after the last write). */
    private fun drain(t: AudioTrack, frames: Long, g: Int) {
        val deadline = System.nanoTime() + (frames * NANOS_PER_S / RATE) + DRAIN_SLACK_NS
        while (g == generation.get() && t.playbackHeadPosition < frames && System.nanoTime() < deadline) Thread.sleep(POLL_MS)
    }

    private fun request(key: String, say: Say): HttpURLConnection {
        val url = URL("$base/audio/speech")
        return (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = CONNECT_MS; readTimeout = READ_MS
            doOutput = true
            setRequestProperty("Authorization", "Bearer $key")
            setRequestProperty("Content-Type", "application/json")
            outputStream.use { it.write(body(say).toByteArray()) }
        }
    }

    private fun open(): AudioTrack {
        val min = AudioTrack.getMinBufferSize(RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        return AudioTrack.Builder()
            .setAudioAttributes(attrs)
            .setAudioFormat(
                AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build(),
            )
            .setTransferMode(AudioTrack.MODE_STREAM)
            .setBufferSizeInBytes(maxOf(min, CHUNK * BUFFER_CHUNKS))
            .build().also { runCatching { it.setVolume(volume) } }
    }

    /** One sentence for the cloud voice: the words, the voice, and how it is meant. */
    data class Say(val text: String, val voice: CloudVoice, val mood: Mood)

    companion object {
        /** The request for [say]. "pcm" is 24 kHz, 16 bit, mono from every model offered ([RATE]). */
        internal fun body(say: Say): String = JSONObject().put("model", say.voice.model).put("voice", say.voice.id).put("input", say.text)
            .put("response_format", "pcm").putOpt("instructions", say.voice.direction(say.mood)).toString()

        /** Null when [c] answers with audio, else why not ([CloudAnswer.reason]), and it is closed. Blocking. */
        internal fun refusal(c: HttpURLConnection): String? {
            val status = c.responseCode
            if (status == HttpURLConnection.HTTP_OK) return null
            val body = runCatching { c.errorStream?.reader()?.use { r -> CharArray(CloudAnswer.BODY_CHARS).let { String(it, 0, maxOf(r.read(it), 0)) } } }
            c.disconnect()
            return CloudAnswer.reason(status, body.getOrNull().orEmpty())
        }

        /** Joins an odd byte kept from the last read: returns the bytes to play, how many, and the new odd byte (or -1). */
        private fun whole(buf: ByteArray, n: Int, carry: Int): Triple<ByteArray, Int, Int> {
            val data = if (carry < 0) buf.copyOf(n) else byteArrayOf(carry.toByte()) + buf.copyOf(n)
            val even = data.size - data.size % 2
            return Triple(data, even, if (even < data.size) data.last().toInt() and BYTE else -1)
        }

        private const val RATE = 24_000
        private const val CHUNK = 4_096
        private const val BUFFER_CHUNKS = 4
        private const val BYTE = 0xFF
        /** Longer than a slow but working link takes (about half a second is usual): giving up rests her voice for a minute. */
        private const val FIRST_SOUND_MS = 3_000L
        private const val TIMER_IDLE_S = 10L
        private const val CONNECT_MS = 4_000
        private const val READ_MS = 4_000                     // a stall in the middle of the audio
        private const val NANOS_PER_S = 1_000_000_000L
        private const val DRAIN_SLACK_NS = 500_000_000L
        private const val POLL_MS = 20L
    }
}
