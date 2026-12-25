package dev.kuntal.cockpit.voice.core

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/**
 * What Settings > Meg is told about the "Hey Meg" listener ([check]; each status also goes to [onStatus]), and how long until a failed
 * one is tried again. A microphone that failed or was silenced stays said until a sound is heard: opening it again proves nothing, and
 * the page would swing between "Listening" and the reason at every retry. [set] from any thread, the rest from one.
 */
class WakeStatus(private val onStatus: (String) -> Unit) {
    val check = MutableStateFlow(WakeCheck())
    /** Failures since the wake word last heard anything. */
    private var failures = 0
    private var micFailure: String? = null

    fun set(status: String) {
        onStatus(status)
        check.update { it.copy(status = status, level = if (status == LISTENING) it.level else 0) }
    }

    /** The microphone was opened. */
    fun opened() = set(micFailure ?: LISTENING)

    /** The first real sound: the microphone works. */
    fun heard() {
        failures = 0
        if (micFailure != null) { micFailure = null; set(LISTENING) }
    }

    /** The microphone failed, or Android silenced it: [why], as shown. */
    fun micFailed(why: String) { micFailure = why; set(why) }

    /** How long to wait before the next try ([WakeRetry]). */
    fun retryMs(): Long = WakeRetry.delayMs(failures++)

    /** The driver asked to try again: the waits start over. */
    fun startOver() { failures = 0 }

    private companion object { const val LISTENING = "listening" }
}
