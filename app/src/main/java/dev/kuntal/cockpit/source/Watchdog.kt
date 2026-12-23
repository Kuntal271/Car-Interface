package dev.kuntal.cockpit.source

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Runs [fire] [afterMs] after the last [arm], unless [cancel]led first. Lives in [scope]: it stops with whatever owns that. */
internal class Watchdog(private val scope: CoroutineScope, private val afterMs: Long, private val fire: () -> Unit) {
    private var job: Job? = null

    fun arm() {
        job?.cancel()
        job = scope.launch { delay(afterMs); job = null; fire() }
    }

    fun cancel() { job?.cancel(); job = null }

    val armed: Boolean get() = job?.isActive == true
}
