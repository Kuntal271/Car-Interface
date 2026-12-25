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
import dev.kuntal.cockpit.voice.core.WakeContest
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
 * three seconds of audio, to confirm (0 of 282). What it turns down goes to [contest] ([WakeContest]; null when no enabled phrase is
 * decided that way). All are native objects kept between turns; [grammar] is what [quick] was built with, so
 * a loop for a different set of wake phrases builds a new one instead of reusing it.
 */
class WakeRecognizers(val quick: Recognizer, val full: Recognizer, val contest: Recognizer?, val grammar: String) {
    fun reset() { quick.reset(); full.reset(); contest?.reset() }
    fun close() { quick.close(); full.close(); contest?.close() }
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
 * once when one of them is heard, [onHealthy] once on the first read with a sound in it, [onError]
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
        while (running) {
            val n = rec.read(buf, 0, buf.size)
            if (!running) return
            val peak = if (n > 0) level(buf, n) else 0
            if (silence.firstSound(peak)) onHealthy()
            // Silenced by Android: the wake word drops this loop and tries again later (WakeRetry), with the reason shown.
            val failed = if (n < 0) "error: microphone read failed ($n)" else SilencedMic.STATUS.takeIf { n > 0 && silence.silenced(peak, n) }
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
        private var saidFrom: Int? = null    // where in the ring the wake phrase began, when known

        fun feed(buf: ShortArray, n: Int): Boolean {
            ring.add(buf, n)
            return when {
                confirmIn > 0 -> { confirmIn--; false }
                confirmIn == 0 -> {
                    confirmIn = -1
                    confirmed().also { if (!it) r.quick.reset() }   // a false candidate: start clean, so its leftover partial cannot fire again
                }
                else -> {
                    val done = r.quick.acceptWaveForm(buf, n)
                    val json = if (done) r.quick.result else r.quick.partialResult
                    if (WakePhrase.proposedBy(json, phrases) != null) confirmIn = CONFIRM_AFTER_BUFFERS
                    if (done) WakeCheck.textOf(json).takeIf { it.isNotEmpty() }?.let { w -> check.update { it.copy(heard = w, woke = null, by = null) } }
                    false
                }
            }
        }

        /** What the phrase and the words after it sounded like: from its start, which whichever check confirmed it knows. */
        fun said(): ShortArray = ring.snapshot().let { heard ->
            val from = saidFrom ?: (heard.size - SAID_SAMPLES)
            heard.copyOfRange(from.coerceIn(maxOf(0, heard.size - SAID_MOST), heard.size), heard.size)
        }

        /**
         * Did someone really say the wake phrase, in the last [RING_SAMPLES] of audio? Yes when the free-form recogniser wrote it out,
         * or when it wins against common words ([WakeContest]).
         */
        private fun confirmed(): Boolean {
            val audio = ring.snapshot()
            val free = decode(r.full, audio)
            val words = WakeCheck.textOf(free)
            var by = WakePhrase.confirmedBy(words, phrases)
            var heardIn = free
            if (by == null && r.contest != null) {
                heardIn = decode(r.contest, audio)
                by = WakeContest.wonBy(heardIn, phrases)
            }
            saidFrom = WakeSpan.startMs(heardIn, phrases)?.let { it * SAMPLES_PER_MS - MARGIN_SAMPLES }
            check.update { it.copy(heard = words.ifEmpty { "nothing clear" }, woke = by != null, by = by?.label) }
            return by != null
        }

        private fun decode(r: Recognizer, audio: ShortArray): String {
            r.reset()
            r.acceptWaveForm(audio, audio.size)
            return r.finalResult
        }
    }

    companion object {
        const val SAMPLE_RATE = 16_000                         // what the small Vosk models are trained on
        private const val BUFFER_SAMPLES = SAMPLE_RATE / 5     // 0.2 s per read, as SpeechService used
        private const val RING_SAMPLES = SAMPLE_RATE * 3       // 3 s: the phrase and a little before it
        private const val SAID_SAMPLES = SAMPLE_RATE * 8 / 5   // 1.6 s
        private const val SAID_MOST = SAMPLE_RATE * 2          // 2 s: no wake phrase just heard began longer ago
        private const val SAMPLES_PER_MS = SAMPLE_RATE / 1_000
        private const val MARGIN_SAMPLES = SAMPLE_RATE / 20    // 50 ms: the start is found that exactly
        private const val CONFIRM_AFTER_BUFFERS = 3            // 0.6 s more after the quick hit, so the name is not cut off
        private const val FULL_SCALE = 32_768                  // the loudest 16-bit sample
    }
}
