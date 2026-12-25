package dev.kuntal.cockpit.source

import dev.kuntal.cockpit.data.GeoFix
import dev.kuntal.cockpit.data.LatLon
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Where the car is, for a place search asked for while the GPS rests: with an adapter nothing holds it on a long stretch, and the last
 * fix is then from where the car last stood, 40 km back. [hold] wakes the GPS and lets it rest; [clock] is the fixes' own. Main thread.
 */
internal class FreshFix(private val fixes: StateFlow<GeoFix?>, private val clock: () -> Long, private val hold: (Boolean) -> Unit) {
    /** Waits under way: the GPS is held while any is (a newer search starts before the one it replaces has let go). */
    private var waiting = 0

    /**
     * What is [known] at once, unless the last fix is known to be old: then the GPS is woken and the first new fix taken, or, with none
     * within [WAIT_MS], what is known by then. Nothing known (location off or never had): no wait, no fix could come.
     */
    suspend fun near(known: () -> LatLon?): LatLon? {
        val now = known()
        if (now == null || fixes.value?.let(::old) != true) return now
        if (waiting++ == 0) hold(true)
        val got = try {
            withTimeoutOrNull(WAIT_MS) { fixes.first { it != null && it.at.valid && !old(it) } }
        } finally {
            if (--waiting == 0) hold(false)
        }
        return got?.at ?: known()
    }

    private fun old(f: GeoFix) = f.atMs != null && clock() - f.atMs > MAX_AGE_MS

    companion object {
        /** A fix older than this (the GPS stopped with the map) is no place to search around or start a route from. */
        const val MAX_AGE_MS = 60_000L
        /** How long a search waits for it: Meg answers within 8 s, the search and the route included. */
        const val WAIT_MS = 3_000L
    }
}

/** When this fix was taken: its own time, or [now] for one without (or one that says it is from later). */
internal fun GeoFix.takenAt(now: Long): Long = atMs?.coerceAtMost(now) ?: now
