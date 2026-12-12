package dev.kuntal.cockpit.voice.android

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import dev.kuntal.cockpit.voice.core.WakePhrase
import org.vosk.Recognizer

/**
 * The wake word's microphone loop, on its own thread. It replaces Vosk's SpeechService, which posted every 0.2 s result to the main
 * thread (a JSON parse and a regex there 5 times a second, in silence too) and whose stop() joined its thread on the main thread
 * (up to ~200 ms frozen on every wake). Here the check runs on this thread and only a hit is reported; [stop] never waits.
 *
 * The callbacks run on the loop thread: [onHit] once when the wake phrase is heard, [onHealthy] once on the first good read, [onError]
 * with a status line when the mic fails, and [onExit] last with the recogniser, which is then free for the next loop to reuse.
 */
class WakeMic(
    private val recognizer: () -> Recognizer,
    private val onHit: () -> Unit,
    private val onHealthy: () -> Unit,
    private val onError: (String) -> Unit,
    private val onExit: (Recognizer) -> Unit,
) {
    @Volatile private var running = true
    private var record: AudioRecord? = null     // guarded by [lock]: stop() from the main thread, release() here
    private val lock = Any()

    fun start() = Thread(::run, "meg-wake-mic").start()

    /**
     * Any thread, returns at once. Stopping the AudioRecord makes a blocked read return, so the mic is free for the command recogniser
     * right away; the thread then releases everything itself.
     */
    fun stop() {
        running = false
        synchronized(lock) { record?.let { runCatching { it.stop() } } }
    }

    @SuppressLint("MissingPermission")          // WakeWord.start() checks RECORD_AUDIO before any loop starts
    private fun run() {
        var r: Recognizer? = null
        try {
            r = recognizer()
            val rec = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT, BUFFER_SAMPLES * 2)
            synchronized(lock) { record = rec }
            if (rec.state != AudioRecord.STATE_INITIALIZED) { onError("mic busy: failed to open the microphone"); return }
            rec.startRecording()
            // Checked after startRecording: a stop() that came before it would otherwise leave the mic open for a whole read.
            if (!running) return
            if (rec.recordingState != AudioRecord.RECORDSTATE_RECORDING) { onError("mic busy: the microphone may be in use"); return }
            loop(rec, r)
        } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
            // Last stop on a bare thread: anything uncaught here would crash the whole launcher, not just the wake word.
            if (running) onError("error: ${e.message}")
        } finally {
            synchronized(lock) { record?.let { runCatching { it.stop() }; it.release() }; record = null }
            r?.let(onExit)
        }
    }

    private fun loop(rec: AudioRecord, r: Recognizer) {
        val buf = ShortArray(BUFFER_SAMPLES)
        var healthy = false
        while (running) {
            val n = rec.read(buf, 0, buf.size)
            if (!running) return
            if (n < 0) { onError("error: microphone read failed ($n)"); return }
            if (n == 0) continue
            if (!healthy) { healthy = true; onHealthy() }
            val json = if (r.acceptWaveForm(buf, n)) r.result else r.partialResult
            if (WakePhrase.inResult(json)) { running = false; onHit(); return }
        }
    }

    companion object {
        const val SAMPLE_RATE = 16_000                         // what the small Vosk models are trained on
        private const val BUFFER_SAMPLES = SAMPLE_RATE / 5     // 0.2 s per read, as SpeechService used
    }
}
