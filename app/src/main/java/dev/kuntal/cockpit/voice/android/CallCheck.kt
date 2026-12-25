package dev.kuntal.cockpit.voice.android

import android.os.Handler
import android.os.SystemClock
import dev.kuntal.cockpit.voice.core.Lang

/**
 * A call handed to the phone: if no call has started a few seconds later (no phone linked, no account), she says so once she is free
 * ([never]), rather than leaving "Calling Mom" as the last word on a call that never rang. A call seen at any time before that (one that
 * rang and was hung up within the eight seconds) went through: she looks every half second, not once at the end. Main thread.
 */
internal class CallCheck(private val main: Handler, private val inCall: () -> Boolean, private val never: (Lang) -> Unit) {
    /** [lang]: the call was asked for in it, and she says so in it. */
    fun watch(lang: Lang) {
        val until = SystemClock.uptimeMillis() + CHECK_MS
        val look = object : Runnable {
            override fun run() {
                when {
                    inCall() -> Unit
                    SystemClock.uptimeMillis() < until -> main.postDelayed(this, SEEN_POLL_MS)
                    else -> never(lang)
                }
            }
        }
        main.postDelayed(look, SEEN_POLL_MS)
    }

    companion object {
        const val CHECK_MS = 8_000L
        private const val SEEN_POLL_MS = 500L
    }
}
