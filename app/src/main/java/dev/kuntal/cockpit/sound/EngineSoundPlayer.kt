package dev.kuntal.cockpit.sound

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Process
import android.os.SystemClock
import android.util.Log
import dev.kuntal.cockpit.data.EngineSoundLevel
import dev.kuntal.cockpit.data.EngineStyle
import dev.kuntal.cockpit.data.Link
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.data.VehicleUiState
import dev.kuntal.cockpit.sound.synth.EngineInput
import dev.kuntal.cockpit.sound.synth.EngineSynth
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Plays [EngineSynth] through the car speakers (Sound > Engine sound). An AudioTrack on its own thread, opened only while the
 * engine runs (rpm from a live or simulated link) and a style is chosen; it fades in and out and closes itself once silent.
 *
 * It asks for no audio focus: music keeps playing and the engine mixes over it on the media stream, so the unit's media volume
 * applies to it. Android lowers other apps under Meg and the turn prompts, not this one, which is the same app: it lowers itself
 * while a voice holds the audio ([voices]) and is silent in a call ([inCall]; Android mutes it only for calls of its own phone
 * service, not for a head unit's own Bluetooth phone). Both are asked on the playback thread. The vehicle state is followed only
 * while a style is chosen, so with the default (Off) this costs nothing: no subscription, no thread, no track.
 */
class EngineSoundPlayer(
    private val voices: () -> Boolean = { false },
    private val inCall: () -> Boolean = { false },
) : AutoCloseable {
    @Volatile private var input: EngineInput? = null
    @Volatile private var style = EngineStyle.Off
    @Volatile private var volume = EngineSoundLevel.DEFAULT
    @Volatile private var closed = false
    @Volatile private var failedAtMs = Long.MIN_VALUE / 2
    private val lock = Any()
    private var thread: Thread? = null          // guarded by lock

    /** Follows the owner's settings and the vehicle state until cancelled (the ViewModel's scope). */
    @OptIn(ExperimentalCoroutinesApi::class)
    suspend fun run(settings: StateFlow<Settings>, states: Flow<VehicleUiState>) {
        try {
            coroutineScope {
                launch { settings.collect { style = it.engineStyle; volume = it.engineVolume; kick() } }
                settings.map { it.engineStyle != EngineStyle.Off }.distinctUntilChanged()
                    .flatMapLatest { on -> if (on) states else flowOf(VehicleUiState(link = Link.Off)) }
                    .collect { input = inputOf(it); kick() }
            }
        } finally {
            input = null                        // the thread fades out and ends
        }
    }

    /** The app is going away: the thread fades out (0.6 s), releases the track and ends. Does not block the caller. */
    override fun close() {
        closed = true
        input = null
    }

    private fun wanted(): Boolean = !closed && style != EngineStyle.Off && input != null

    private fun kick() {
        if (!wanted() || SystemClock.elapsedRealtime() - failedAtMs < RETRY_MS) return
        synchronized(lock) {
            if (thread == null) thread = Thread(::loop, "engine-sound").apply { isDaemon = true; start() }
        }
    }

    private fun loop() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
        val track = open()
        if (track == null) { failedAtMs = SystemClock.elapsedRealtime(); release(); return }
        try {
            stream(track)
        } catch (e: IllegalStateException) {
            Log.w(TAG, "engine sound stopped", e); failedAtMs = SystemClock.elapsedRealtime()
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        } finally {
            try { track.pause(); track.flush(); track.stop() } catch (_: IllegalStateException) { }
            track.release()
            release()
        }
    }

    private fun stream(track: AudioTrack) {
        val synth = EngineSynth(SAMPLE_RATE)
        val buf = ShortArray(BLOCK)
        var fed: EngineInput? = null
        var first = true
        val t0 = SystemClock.elapsedRealtime()
        var frames = 0L
        val gain = Gain()
        gain.apply(track, t0)
        track.play()
        while (true) {
            val want = wanted()
            synth.style = style; synth.volume = volume
            val now = if (want) input else null
            if (first || now !== fed) { synth.update(now); fed = now; first = false }       // once per reading: events count readings
            if (!want && synth.silent && done()) return
            gain.apply(track, SystemClock.elapsedRealtime())
            synth.render(buf)
            val n = track.write(buf, 0, buf.size)
            if (n < 0) { Log.w(TAG, "AudioTrack.write: $n"); failedAtMs = SystemClock.elapsedRealtime(); return }
            frames += buf.size
            // A track that does not block (some HALs, test shadows) must not make this a busy loop: stay at most ~250 ms ahead.
            val ahead = frames * MS_PER_S / SAMPLE_RATE - (SystemClock.elapsedRealtime() - t0)
            if (ahead > MAX_AHEAD_MS) Thread.sleep(ahead - KEEP_AHEAD_MS)
        }
    }

    /**
     * The track's level under Cockpit's voices and in a call. The thread and the synth go on underneath: ending them for a call
     * would open a new track at every reading of it. The call is looked up at most once a second, not at every block.
     */
    private inner class Gain {
        private var set = 1f
        private var call = false
        private var askedAtMs = Long.MIN_VALUE / 2

        fun apply(track: AudioTrack, nowMs: Long) {
            if (nowMs - askedAtMs >= CALL_CHECK_MS) { askedAtMs = nowMs; call = inCall() }
            val want = if (call) 0f else if (voices()) DUCKED else 1f
            if (want != set) { track.setVolume(want); set = want }
        }
    }

    /** Under the lock, so a start asked for at this moment either sees this thread still running or starts a new one. */
    private fun done(): Boolean = synchronized(lock) { if (wanted()) false else { thread = null; true } }

    private fun release() = synchronized(lock) { if (thread === Thread.currentThread()) thread = null }

    private fun open(): AudioTrack? = try {
        val min = AudioTrack.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
            )
            .setAudioFormat(
                AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(SAMPLE_RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build(),
            )
            .setTransferMode(AudioTrack.MODE_STREAM)
            .setBufferSizeInBytes(maxOf(min * 2, BLOCK * BYTES_PER_FRAME * BUFFER_BLOCKS))
            .build()
            .takeIf { it.state == AudioTrack.STATE_INITIALIZED }
            ?: run { Log.w(TAG, "AudioTrack did not initialise"); null }
    } catch (e: UnsupportedOperationException) {
        Log.w(TAG, "no engine sound: $e"); null
    } catch (e: IllegalArgumentException) {
        Log.w(TAG, "no engine sound: $e"); null
    }

    companion object {
        private const val TAG = "EngineSound"
        private const val SAMPLE_RATE = EngineSynth.SAMPLE_RATE
        private const val BLOCK = 960                 // 20 ms
        private const val BUFFER_BLOCKS = 4
        private const val BYTES_PER_FRAME = 2
        private const val MS_PER_S = 1000
        private const val MAX_AHEAD_MS = 250
        private const val KEEP_AHEAD_MS = 150
        private const val DUCKED = 0.35f              // as Meg under another app's voice
        private const val CALL_CHECK_MS = 1_000L
        private const val RETRY_MS = 10_000L          // a unit without a usable output: try again later, not at every reading

        /** Live or simulated readings with a running engine; anything else (Lost, Connecting, Off, no rpm) is "no data". */
        fun inputOf(s: VehicleUiState): EngineInput? {
            val v = s.sample?.takeIf { s.link == Link.Connected || s.link == Link.Simulated } ?: return null
            val rpm = v.rpm?.takeIf { it.isFinite() && it >= EngineSynth.MIN_RUNNING_RPM } ?: return null
            return EngineInput(rpm, v.throttlePct, v.loadPct, v.boostKpa, v.speedKmh)
        }
    }
}
