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
import java.util.concurrent.atomic.AtomicInteger

/**
 * Meg's cloud voice: a speech model on OpenRouter, streamed as 24 kHz PCM and played as it arrives (first audio in about half a
 * second, measured). One reply at a time; [stop] cuts it at once. Network and playback run on their own thread; the callbacks come from it.
 */
class CloudSpeech(private val attrs: AudioAttributes, private val base: String = "https://openrouter.ai/api/v1") {
    private val generation = AtomicInteger()
    @Volatile private var track: AudioTrack? = null

    /**
     * Speaks [say] with its voice. [onFail] when no audio came at all (no network, a rejected key,
     * a slow answer), so the caller can say it with the phone's voice instead; otherwise [onDone] once it has been heard, or stopped.
     */
    fun speak(key: String, say: Say, onDone: () -> Unit, onFail: (String) -> Unit) {
        val g = generation.incrementAndGet()
        // Fetched ahead while the sentence before it played ([prefetch]): it plays from what has already arrived.
        // Only the audio it plays is used up: the next sentence's, fetched while this one was cut and is said again, is kept.
        val a = ahead?.takeIf { it.say == say }
        if (a != null) ahead = null
        playing?.wanted = false
        playing = a                                          // still being fetched, perhaps: it goes on while it plays
        Thread({ run(g, key, say, a, onDone, onFail) }, "meg-cloud-voice").start()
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

    private fun run(g: Int, key: String, say: Say, a: CloudAhead?, onDone: () -> Unit, onFail: (String) -> Unit) {
        val result = try {
            if (a != null) sound(g, a.stream()) else play(g, request(key, say))
        } catch (e: CloudRefusal) {
            e.reason
        } catch (e: IOException) {
            e.javaClass.simpleName
        } catch (@Suppress("TooGenericExceptionCaught") e: RuntimeException) {
            // Last stop on a bare thread: AudioTrack throws UnsupportedOperationException when the audio device is busy, and an
            // uncaught throw here would take down the whole launcher, not just this reply.
            e.javaClass.simpleName
        }
        if (g != generation.get()) return
        if (result == null) onDone() else onFail(result)
    }

    /** Plays the answer as it arrives: null once it was heard (or stopped after it began), else why nothing was heard. */
    private fun play(g: Int, c: HttpURLConnection): String? {
        refusal(c)?.let { return it }
        return c.inputStream.use { sound(g, it) }
    }

    /** Plays [input] as it arrives: null once it was heard (or stopped after it began), else why nothing was heard. */
    private fun sound(g: Int, input: InputStream): String? {
        val t = open().also { track = it }
        try {
            val frames = pump(g, input, t)
            if (frames == 0L) return "no audio"
            drain(t, frames, g)
            return null
        } finally {
            runCatching { t.stop() }
            t.release()
            if (track === t) track = null
        }
    }

    /** Copies the stream into [t] until it ends or is stopped; starts playing at the first sound. Returns the frames written. */
    private fun pump(g: Int, input: InputStream, t: AudioTrack): Long {
        val buf = ByteArray(CHUNK)
        var carry = -1                                       // an odd byte left from the last read: PCM samples are 2 bytes
        var frames = 0L
        var n = input.read(buf)
        while (n >= 0 && g == generation.get()) {
            val (bytes, len, odd) = whole(buf, n, carry)
            carry = odd
            if (len > 0) {
                if (frames == 0L) t.play()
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
        private const val CONNECT_MS = 4_000
        private const val READ_MS = 4_000                     // no audio within this: the phone's voice says it instead
        private const val NANOS_PER_S = 1_000_000_000L
        private const val DRAIN_SLACK_NS = 500_000_000L
        private const val POLL_MS = 20L
    }
}
