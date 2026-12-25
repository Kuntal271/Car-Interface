package dev.kuntal.cockpit.source

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Runs [fire] [afterMs] after the last [arm], unless [cancel]led first. Lives in [scope]: it stops with whatever owns that. Its wait
 * does not count the time the unit was asleep; [check] does, by [clock] (which goes on through a sleep), for whoever wakes first.
 */
internal class Watchdog(
    private val scope: CoroutineScope,
    private val afterMs: Long,
    private val clock: () -> Long,
    private val fire: () -> Unit,
) {
    private var job: Job? = null
    private var armedAt = 0L

    fun arm() {
        job?.cancel()
        armedAt = clock()
        job = scope.launch { delay(afterMs); job = null; fire() }
    }

    fun cancel() { job?.cancel(); job = null }

    val armed: Boolean get() = job?.isActive == true

    /** Fires now if [afterMs] went by since the last [arm] but the unit slept through some of it, so it has not fired yet. */
    fun check() { if (armed && clock() - armedAt > afterMs) { cancel(); fire() } }
}
