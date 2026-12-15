package dev.kuntal.cockpit.voice.android

import android.content.Context
import android.media.AudioManager
import android.os.Handler
import android.telephony.TelephonyManager
import dev.kuntal.cockpit.voice.core.CallGate

/** A call ringing or in progress, from the audio mode the hands-free profile sets and (when the unit has telephony) the call state. */
class PhoneCalls(ctx: Context) : () -> Boolean {
    // Looked up once: CallWatch asks every 500 ms of a turn, and getSystemService is a map lookup plus a cast each time.
    private val audio = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val telephony = ctx.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager

    override fun invoke(): Boolean {
        val mode = audio?.mode ?: 0
        @Suppress("DEPRECATION")                     // deprecated on Android 12 for targetSdk 31+; this app targets 30 (Android 11 unit)
        val state = runCatching { telephony?.callState }.getOrNull() ?: 0
        return CallGate.inCall(mode, state)
    }
}

/** One pending timeout on the main thread: setting a new one drops the old. Main thread. */
class Deadline(private val main: Handler) {
    private var pending: Runnable? = null

    fun set(ms: Long, action: () -> Unit) {
        cancel()
        val r = Runnable { pending = null; action() }
        pending = r
        main.postDelayed(r, ms)
    }

    fun cancel() { pending?.let(main::removeCallbacks); pending = null }
}

/**
 * Keeps "Hey Meg" listening while she is idle, except during a phone call: its mic would compete with the call's audio on a
 * hands-free unit. A slow look at the phone while idle takes the mic away when a call starts and gives it back when it ends; a
 * turn has its own, faster CallWatch. Main thread.
 */
class WakeArming(
    private val main: Handler,
    private val wake: WakeEar,
    private val inCall: () -> Boolean,
    private val idle: () -> Boolean,
) {
    private var watch: Runnable? = null
    private var onCall = false

    /** Listens for "Hey Meg" now, or once the call in progress ends. */
    fun arm(now: Boolean = false) {
        stop()
        onCall = inCall()
        if (onCall) wake.pause() else wake.start(now)
        val check = object : Runnable {
            override fun run() {
                if (!idle() && !onCall) { watch = null; return }        // a turn started: its own watch takes over
                val calling = inCall()
                if (calling && !onCall) wake.pause() else if (!calling && onCall && idle()) wake.start()
                onCall = calling
                main.postDelayed(this, POLL_MS)
            }
        }
        watch = check
        main.postDelayed(check, POLL_MS)
    }

    fun stop() { watch?.let(main::removeCallbacks); watch = null }

    companion object {
        const val POLL_MS = 2_000L
    }
}
