package dev.kuntal.cockpit.source

import dev.kuntal.cockpit.data.GeoFix
import dev.kuntal.cockpit.data.GuidedDrive
import dev.kuntal.cockpit.data.MapMath
import dev.kuntal.cockpit.data.Route

/**
 * What one guided trip was, for [dev.kuntal.cockpit.data.Navigator.finished]: when it started, what the router said, the time stood
 * still, and anything on the way that spoils the comparison ([dev.kuntal.cockpit.data.DriveTimes.counts] judges it). [clock] is
 * monotonic (driving time), [wall] the time of day (the start).
 */
internal class TripLog(private val clock: () -> Long, private val wall: () -> Long) {
    private var startedAt: Long? = null
    private var startMs = 0L
    private var routerS = 0.0
    private var farM = 0.0
    private var changed = false
    private var simulated = false
    private var lastFixAt = 0L
    private var stoodMs = 0L

    /** A route came back: the first starts the trip; a later one was asked for [offM] metres off the old. A stop on it changes the trip. */
    fun routed(r: Route, offM: Double) {
        if (r.stops.isNotEmpty()) changed = true
        if (startedAt != null) { farM = maxOf(farM, offM); return }
        startedAt = clock()
        lastFixAt = clock()
        startMs = wall()
        routerS = r.durationS
    }

    /** The trip goes on after a restart: its start is lost. */
    fun resumed() { changed = true }

    /** A fix while guiding: the time since the last one is added while the car stands still; a mock location is no road. */
    fun fix(f: GeoFix) {
        if (startedAt == null) return
        if (f.mock) simulated = true
        val now = clock()
        val speed = f.speedMps                            // no speed: nothing known about standing still
        if (speed != null && speed <= MapMath.MOVING_MPS) stoodMs += (now - lastFixAt).coerceAtLeast(0)
        lastFixAt = now
    }

    /** The destination was reached: the trip, or null when no route ever started it. Then the log is empty again. */
    fun arrived(): GuidedDrive? {
        val at = startedAt ?: return null
        return GuidedDrive(startMs, routerS, (clock() - at) / MS_PER_S, stoodMs / MS_PER_S, farM, simulated, changed).also { clear() }
    }

    /** A new destination, or the drive ended without arriving: nothing to tell. */
    fun clear() {
        startedAt = null
        farM = 0.0
        changed = false
        simulated = false
        stoodMs = 0L
    }

    private companion object { const val MS_PER_S = 1000.0 }
}
