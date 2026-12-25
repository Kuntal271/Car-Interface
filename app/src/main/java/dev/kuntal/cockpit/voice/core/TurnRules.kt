package dev.kuntal.cockpit.voice.core

import dev.kuntal.cockpit.data.CallPhase
import java.util.concurrent.Executor

/**
 * The small rules around a Meg turn that voice/android follows, kept pure so they are JVM tests: when the wake word tries again,
 * when a phone call keeps her asleep, what happens to speech asked for before the voice is ready, and how work leaves the main thread.
 */
object WakeRetry {
    private val DELAYS_MS = longArrayOf(2_000, 5_000, 15_000, 60_000)

    /** How long to wait before retry number [attempt] (0-based) after the wake word lost the mic or failed to load: then every minute. */
    fun delayMs(attempt: Int): Long = DELAYS_MS[attempt.coerceIn(0, DELAYS_MS.lastIndex)]
}

/**
 * Whether a phone call is ringing or going on, from AudioManager.getMode() and TelephonyManager.getCallState() (their values are
 * mirrored here). Calls go through the paired phone over Bluetooth, so the unit may have no telephony at all: the audio mode is what
 * the hands-free profile sets. Holding PICKUP during a call (or saying "Hey Meg" into it) must not open Meg's mic.
 */
object CallGate {
    private const val MODE_RINGTONE = 1                   // AudioManager.MODE_RINGTONE
    private const val MODE_COMMUNICATION_REDIRECT = 6     // AudioManager.MODE_COMMUNICATION_REDIRECT (Android 13); 2..5 are in-call modes
    private const val CALL_STATE_RINGING = 1              // TelephonyManager.CALL_STATE_RINGING
    private const val CALL_STATE_OFFHOOK = 2              // TelephonyManager.CALL_STATE_OFFHOOK

    fun inCall(audioMode: Int, callState: Int): Boolean =
        phase(audioMode, callState) != CallPhase.None

    /** A second call ringing in over one going on is still that call: "Active" wins. */
    fun phase(audioMode: Int, callState: Int): CallPhase = when {
        callState == CALL_STATE_OFFHOOK || audioMode in MODE_RINGTONE + 1..MODE_COMMUNICATION_REDIRECT -> CallPhase.Active
        callState == CALL_STATE_RINGING || audioMode == MODE_RINGTONE -> CallPhase.Ringing
        else -> CallPhase.None
    }
}

/**
 * Holds what Meg was asked to say before the text-to-speech engine finished starting. Only the latest utterance waits (an older one
 * is finished at once, its turn is over); when the engine fails to start, the waiting one is finished unspoken so the turn still ends.
 * [finish] completes an utterance without speaking it. Not thread-safe: call from one thread.
 */
class SpeakQueue<U>(private val finish: (U) -> Unit) {
    private enum class State { Starting, Ready, Failed }
    private var state = State.Starting
    private var waiting: U? = null

    /** [u] is spoken now with [speak], kept until the engine is ready, or finished unspoken when the engine failed. */
    fun request(u: U, speak: (U) -> Unit) = when (state) {
        State.Ready -> speak(u)
        State.Failed -> finish(u)
        State.Starting -> { waiting?.let(finish); waiting = u }
    }

    /** The engine finished starting: [ok] speaks what waits, otherwise finishes it. */
    fun started(ok: Boolean, speak: (U) -> Unit) {
        state = if (ok) State.Ready else State.Failed
        val u = waiting ?: return
        waiting = null
        if (ok) speak(u) else finish(u)
    }

    /** A stop while the engine starts: what waits is finished, not spoken later. */
    fun drop() { waiting?.let { waiting = null; finish(it) } }

    /** A new engine is starting (after a shutdown). */
    fun restart() { state = State.Starting }

    val isStarting: Boolean get() = state == State.Starting
}

/**
 * Runs [work] on [background] and hands its result to the main thread through [post], but only if [stillWanted] is true by then
 * (checked on the main thread): a cancel or barge-in during a slow phone-book read must not bring the old turn back.
 */
class OffMain(private val background: Executor, private val post: (Runnable) -> Unit) {
    fun <T> run(work: () -> T, stillWanted: () -> Boolean, deliver: (Result<T>) -> Unit) {
        background.execute {
            val r = runCatching(work)
            post(Runnable { if (stillWanted()) deliver(r) })
        }
    }
}

/**
 * Watches for a phone call while a turn is open: Android 11 has no callback for the audio mode, and the hands-free call may come
 * with no telephony state at all, so it polls [inCall] every [PERIOD_MS]. A call that starts while she listens, thinks or talks ends
 * the turn ([onCall]) — she must not keep the mic or talk over the caller. [schedule] posts a check after a delay (the main Handler).
 * Not thread-safe: call from the thread [schedule] runs on.
 */
class CallWatch(
    private val inCall: () -> Boolean,
    private val schedule: (Runnable, Long) -> Unit,
    private val onCall: () -> Unit,
) {
    private var generation = 0

    /** Starts watching (again): an earlier watch stops. */
    fun start() { tick(++generation) }

    fun stop() { generation++ }

    private fun tick(g: Int) {
        schedule(Runnable { check(g) }, PERIOD_MS)
    }

    private fun check(g: Int) {
        if (g != generation) return
        if (inCall()) { generation++; onCall() } else tick(g)
    }

    companion object { const val PERIOD_MS = 500L }
}

/**
 * How long each state Meg's layer shows may last before the turn gives up on it: a recogniser that never answers, an answer that
 * never comes back, a voice that never says it has finished. Without this one silent callback left the layer up and "Hey Meg" deaf
 * until the app restarted. Long enough never to cut off a real turn.
 */
object TurnDeadline {
    const val LISTEN_MS = 12_000L               // the recogniser ends an utterance itself after 1.5 s of silence; each new word restarts it
    const val LISTEN_CAP_MS = 30_000L           // a dictated message, however long, ends here
    const val WORK_MS = 20_000L                 // planning, the brain (up to 9 s) and its second round (up to 6 s)
    // The cloud voice may take 8 s to give up (4 s to connect, 4 s for the first audio), then the phone's voice says it all; at a
    // cold start the phone's engine itself may take 8 s to start.
    private const val SPEAK_BASE_MS = 16_000L
    private const val SPEAK_PER_CHAR_MS = 90L   // a slow Hindi voice reads about 12 characters a second

    fun ms(ui: MegUi): Long? = when (ui) {
        is MegUi.Listening -> LISTEN_MS
        is MegUi.Working -> WORK_MS
        is MegUi.Speaking -> speak(ui.says)
        is MegUi.Asking -> speak(ui.says)
        MegUi.Idle -> null
    }

    /** Counted on what the voice reads: "12.6 V" and "₹3200" are many more words spoken than written. */
    private fun speak(says: String) = SPEAK_BASE_MS + SPEAK_PER_CHAR_MS * SpokenForm.of(says).length
}

/**
 * Notices that Android has silenced the wake mic (another app took it, the privacy switch is off): the recording goes on but every
 * sample is exactly zero, and Settings said "listening" while nothing was heard. A real microphone is never perfectly zero, even in
 * a parked car, so this much digital silence in a row means silenced.
 */
class SilencedMic(private val limit: Int = SAMPLE_RATE * SILENT_SECONDS) {
    private var zeros = 0
    private var heard = false

    /** True once, at the first read with any sound in it: only then does the microphone really work (a silenced one reads zeros too). */
    fun firstSound(peak: Int): Boolean = (peak > 0 && !heard).also { if (it) heard = true }

    /** After a read of [n] samples whose loudest was [peak]: true once the run of exact zeros is long enough. */
    fun silenced(peak: Int, n: Int): Boolean {
        zeros = if (peak == 0) zeros + n else 0
        return zeros >= limit
    }

    companion object {
        const val SAMPLE_RATE = 16_000
        const val SILENT_SECONDS = 2
        const val STATUS = "mic silenced: another app or the privacy switch has the microphone"
    }
}
