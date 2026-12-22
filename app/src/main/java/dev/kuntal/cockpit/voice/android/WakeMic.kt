package dev.kuntal.cockpit.voice.android

import dev.kuntal.cockpit.voice.android.speech.MicBaton
import dev.kuntal.cockpit.voice.android.speech.OpenMic
import dev.kuntal.cockpit.voice.android.speech.RecordMic
import dev.kuntal.cockpit.voice.core.SilencedMic

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import dev.kuntal.cockpit.voice.core.AudioRing
import dev.kuntal.cockpit.voice.core.WakeCheck
import dev.kuntal.cockpit.voice.core.WakeOption
import dev.kuntal.cockpit.voice.core.WakePhrase
import dev.kuntal.cockpit.voice.core.speech.WakeSpan
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import org.vosk.Recognizer
import kotlin.math.abs

/**
 * The pair of recognisers the loop uses: [quick] decodes only the wake phrases (cheap, runs on every buffer, but it forces ordinary speech
 * into "hey meg" far too often: 48 of 282 sentences in tests), [full] decodes free-form and only runs when [quick] fires, over the last
 * two seconds of audio, to confirm (0 of 282). Both are native objects kept between turns; [grammar] is what [quick] was built with, so
 * a loop for a different set of wake phrases builds a new one instead of reusing it.
 */
class WakeRecognizers(val quick: Recognizer, val full: Recognizer, val grammar: String) {
    fun reset() { quick.reset(); full.reset() }
    fun close() { quick.close(); full.close() }
}

/**
 * The wake phrases one loop listens for ([phrases], read once when it is armed). [changed] says the setting moved since; the loop then
 * ends with [onChanged] so a new one is armed with the new grammar, and a phrase turned on or off applies at once.
 */
class WakeArm(val phrases: List<WakeOption>, val changed: () -> Boolean, val onChanged: () -> Unit)

/**
 * The wake word's microphone loop, on its own thread. It replaces Vosk's SpeechService, which posted every 0.2 s result to the main
 * thread (a JSON parse and a regex there 5 times a second, in silence too) and whose stop() joined its thread on the main thread
 * (up to ~200 ms frozen on every wake). Here the check runs on this thread and only a hit is reported; [stop] never waits.
 *
 * [arm] holds the wake phrases turned on for this loop and notices when the setting moves. The callbacks run on the loop thread: [onHit]
 * once when one of them is heard, [onHealthy] once on the first good read, [onError]
 * with a status line when the mic fails, and [onExit] last with the recogniser, which is then free for the next loop to reuse.
 */
class WakeMic(
    private val arm: WakeArm,
    private val recognizers: () -> WakeRecognizers,
    private val onHit: () -> Unit,
    private val onHealthy: () -> Unit,
    private val onError: (String) -> Unit,
    private val onExit: (WakeRecognizers) -> Unit,
    private val check: MutableStateFlow<WakeCheck>,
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
        var r: WakeRecognizers? = null
        try {
            r = recognizers()
            val rec = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT, SAMPLE_RATE * 2)       // 1 s: what is said during the check and the hand-over waits in it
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

    private fun loop(rec: AudioRecord, r: WakeRecognizers) {
        val buf = ShortArray(BUFFER_SAMPLES)
        val stages = TwoStage(r, arm.phrases, check)
        val silence = SilencedMic()
        var healthy = false
        while (running) {
            val n = rec.read(buf, 0, buf.size)
            if (!running) return
            if (n > 0 && !healthy) { healthy = true; onHealthy() }
            // Silenced by Android: the wake word drops this loop and tries again later (WakeRetry), with the reason shown.
            val failed = if (n < 0) "error: microphone read failed ($n)" else SilencedMic.STATUS.takeIf { n > 0 && silence.silenced(level(buf, n), n) }
            if (failed != null) { onError(failed); return }
            if (arm.changed()) { running = false; arm.onChanged(); return }
            if (n > 0 && stages.feed(buf, n)) {
                if (handOver(rec, stages.said())) onHit()
                return
            }
        }
    }

    /**
     * The wake decision. The quick recogniser only knows the wake phrase, so it hears "Meg" in half of all talk; a hit from it is just
     * a candidate. 0.6 s later the full recogniser, which knows the whole language, re-decodes the last 3 s: only if it also hears
     * the phrase does Meg wake. On recorded car talk this took false wakes from 48 in 282 clips to none.
     */
    /**
     * She was called: the microphone goes on recording and is passed to what listens next ([MicBaton]), with the wake phrase itself, so
     * no word after it is lost. False when the loop was stopped meanwhile: then it is not passed on.
     */
    private fun handOver(rec: AudioRecord, said: ShortArray): Boolean = synchronized(lock) {
        if (!running) return false
        running = false
        record = null
        MicBaton.offer(OpenMic(RecordMic(rec), said))
        true
    }

    /** The loudest sample of this read, in [WakeCheck.LEVELS] steps (written only when it changes); returns the raw peak. */
    private fun level(buf: ShortArray, n: Int): Int {
        var peak = 0
        for (i in 0 until n) peak = maxOf(peak, abs(buf[i].toInt()))
        val lv = (peak * WakeCheck.LEVELS / FULL_SCALE).coerceAtMost(WakeCheck.LEVELS)
        if (check.value.level != lv) check.update { it.copy(level = lv) }
        return peak
    }

    private class TwoStage(private val r: WakeRecognizers, private val phrases: List<WakeOption>, private val check: MutableStateFlow<WakeCheck>) {
        private val ring = AudioRing(RING_SAMPLES)
        private var confirmIn = -1           // buffers still to read before the full check runs; -1 = no candidate
        private var buffers = 0L             // buffers read so far: the clock for [lastCandidate]
        private var lastCandidate = -1L      // when the grammar pass last proposed the phrase
        private var repeated = false         // this candidate came soon after another: the driver is saying it again
        private var saidFrom: Int? = null    // where in the ring the wake phrase began, when known
        private var proposed: WakeOption? = null   // the phrase the grammar pass last proposed

        fun feed(buf: ShortArray, n: Int): Boolean {
            ring.add(buf, n)
            buffers++
            return when {
                confirmIn > 0 -> { confirmIn--; false }
                confirmIn == 0 -> {
                    confirmIn = -1
                    confirmed().also { if (!it) r.quick.reset() }   // a false candidate: start clean, so its leftover partial cannot fire again
                }
                else -> {
                    val done = r.quick.acceptWaveForm(buf, n)
                    val json = if (done) r.quick.result else r.quick.partialResult
                    WakePhrase.proposedBy(json, phrases)?.let(::candidate)
                    if (done) WakeCheck.textOf(json).takeIf { it.isNotEmpty() }?.let { w -> check.update { it.copy(heard = w, woke = null, by = null) } }
                    false
                }
            }
        }

        /**
         * A proposal from the grammar pass. One that comes 0.8 to 4 s after the last is the driver saying "Hey Meg" again because she
         * did not answer: that wakes her even when the free-form pass mishears it (repeated wake clips: 9 of 12 caught before, 11 now;
         * 5 of 282 ordinary sentences also propose twice, and a voice wake answers only a command she understood). Only for a phrase
         * measured that way ([WakeOption.trustRepeat]): the grammar forces talk into a lone "meg" or "girl" far more often.
         */
        private fun candidate(by: WakeOption) {
            val since = buffers - lastCandidate
            proposed = by
            repeated = by.trustRepeat && lastCandidate >= 0 && since in REPEAT_MIN_BUFFERS..REPEAT_MAX_BUFFERS
            if (lastCandidate < 0 || since >= REPEAT_MIN_BUFFERS) lastCandidate = buffers
            confirmIn = CONFIRM_AFTER_BUFFERS
        }

        /**
         * The wake phrase and what was said since, not the talk before it. Where the phrase began is known when the free-form pass
         * heard it; a wake it did not hear (the phrase said twice, [candidate]) keeps the last 1.6 s: 0.8 s since the hit, 0.8 s for it.
         */
        fun said(): ShortArray = ring.snapshot().let { it.copyOfRange((saidFrom ?: (it.size - SAID_SAMPLES)).coerceIn(0, it.size), it.size) }

        /** The full recogniser's verdict on the last [RING_SAMPLES] of audio: did someone really say the wake phrase? */
        private fun confirmed(): Boolean {
            r.full.reset()
            val audio = ring.snapshot()
            r.full.acceptWaveForm(audio, audio.size)
            val json = r.full.finalResult
            val words = WakeCheck.textOf(json)
            saidFrom = WakeSpan.startMs(json, phrases)?.let { it * SAMPLES_PER_MS - MARGIN_SAMPLES }
            val by = WakePhrase.confirmedBy(words, phrases) ?: proposed?.takeIf { repeated }
            check.update { it.copy(heard = words.ifEmpty { "nothing clear" }, woke = by != null, by = by?.label) }
            return by != null
        }
    }

    companion object {
        const val SAMPLE_RATE = 16_000                         // what the small Vosk models are trained on
        private const val BUFFER_SAMPLES = SAMPLE_RATE / 5     // 0.2 s per read, as SpeechService used
        private const val RING_SAMPLES = SAMPLE_RATE * 3       // 3 s: the phrase and a little before it
        private const val SAID_SAMPLES = SAMPLE_RATE * 8 / 5   // 1.6 s
        private const val SAMPLES_PER_MS = SAMPLE_RATE / 1_000
        private const val MARGIN_SAMPLES = SAMPLE_RATE / 20    // 50 ms: the start is found that exactly
        private const val CONFIRM_AFTER_BUFFERS = 3            // 0.6 s more after the quick hit, so the name is not cut off
        private const val REPEAT_MIN_BUFFERS = 4L              // 0.8 s: the same "Hey Meg" proposed twice is not a repeat
        private const val REPEAT_MAX_BUFFERS = 20L             // 4 s
        private const val FULL_SCALE = 32_768                  // the loudest 16-bit sample
    }
}
