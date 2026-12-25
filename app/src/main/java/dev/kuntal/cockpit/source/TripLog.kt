package dev.kuntal.cockpit.source

import dev.kuntal.cockpit.data.GeoFix
import dev.kuntal.cockpit.data.GuidedDrive
import dev.kuntal.cockpit.data.MapMath
import dev.kuntal.cockpit.data.Route

/**
 * What one guided trip was, for [dev.kuntal.cockpit.data.Navigator.finished]: when it started, what the router said, the longest single
 * stand, and anything on the way that spoils the comparison ([dev.kuntal.cockpit.data.DriveTimes.counts] judges it). [clock] is
 * monotonic (driving time), [wall] the time of day (the start).
 */
internal class TripLog(private val clock: () -> Long, private val wall: () -> Long) {
    private var startedAt: Long? = null
    private var startMs = 0L
    private var routerS = 0.0
    private var farM = 0.0
    private var changed = false
    private var again = false                             // taken up after a restart
    private var simulated = false
    private var lastFixAt = 0L
    private var standMs = 0L                              // the stand going on now
    private var longestMs = 0L                            // the longest single stand so far

    /** When the trip under way began, by the time of day; after a restart, when it went on. Null with none. */
    val startedMs: Long? get() = startMs.takeIf { startedAt != null }

    /**
     * A route came back: the first starts the trip; a later one was asked for [offM] metres off the old. A stop on it changes the trip.
     * True for the first of a trip the driver just asked for, not for one that goes on after a restart.
     */
    fun routed(r: Route, offM: Double): Boolean {
        if (r.stops.isNotEmpty()) changed = true
        if (startedAt != null) { farM = maxOf(farM, offM); return false }
        startedAt = clock()
        lastFixAt = clock()
        startMs = wall()
        routerS = r.durationS
        return !again
    }

    /** The trip goes on after a restart: its start is lost. */
    fun resumed() { changed = true; again = true }

    /**
     * A fix while guiding: while the car stands still the stand grows by the time since the last fix; moving ends it. The longest single
     * stand is kept (a tea stop), not the sum: twelve one-minute red lights are traffic, the very delay to learn. A mock fix is no road.
     */
    fun fix(f: GeoFix) {
        if (startedAt == null) return
        if (f.mock) simulated = true
        val now = clock()
        val speed = f.speedMps                            // no speed: nothing known about standing still
        if (speed != null && speed <= MapMath.MOVING_MPS) {
            standMs += (now - lastFixAt).coerceAtLeast(0)
            longestMs = maxOf(longestMs, standMs)
        } else if (speed != null) standMs = 0L
        lastFixAt = now
    }

    /** The destination was reached: the trip, or null when no route ever started it. Then the log is empty again. */
    fun arrived(): GuidedDrive? {
        val at = startedAt ?: return null
        return GuidedDrive(startMs, routerS, (clock() - at) / MS_PER_S, longestMs / MS_PER_S, farM, simulated, changed).also { clear() }
    }

    /** A new destination, or the drive ended without arriving: nothing to tell. */
    fun clear() {
        startedAt = null
        farM = 0.0
        changed = false
        again = false
        simulated = false
        standMs = 0L
        longestMs = 0L
    }

    private companion object { const val MS_PER_S = 1000.0 }
}
