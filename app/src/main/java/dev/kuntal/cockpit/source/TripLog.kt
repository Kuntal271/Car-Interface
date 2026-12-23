package dev.kuntal.cockpit.source

import dev.kuntal.cockpit.data.GeoFix
import dev.kuntal.cockpit.data.GuidedTrip
import dev.kuntal.cockpit.data.MapMath
import dev.kuntal.cockpit.data.Route

/**
 * What one guided trip was, for [dev.kuntal.cockpit.data.Navigator.finished]: when it started, what the router said, and whether
 * anything on the way spoils the comparison. [clock] is monotonic (driving time), [wall] the time of day (the start).
 */
internal class TripLog(private val clock: () -> Long, private val wall: () -> Long) {
    private var startedAt: Long? = null
    private var startMs = 0L
    private var routerS = 0.0
    private var rerouted = false
    private var simulated = false
    private var stillSince: Long? = null
    private var stoodLong = false

    /** A route came back: the first one starts the trip; any later one (off the route, a stop, a retry) marks it rerouted. */
    fun routed(r: Route) {
        if (startedAt != null) { rerouted = true; return }
        startedAt = clock()
        startMs = wall()
        routerS = r.durationS
    }

    /** The trip goes on after a restart: its start is lost, so it is marked like a reroute. */
    fun resumed() { rerouted = true }

    /** A fix while guiding: standing still long, or a mock location. */
    fun fix(f: GeoFix) {
        if (startedAt == null) return
        if (f.mock) simulated = true
        val speed = f.speedMps ?: return                  // no speed: nothing known about standing still
        val now = clock()
        if (speed > MapMath.MOVING_MPS) { stillSince = null; return }
        val since = stillSince ?: now.also { stillSince = it }
        if (now - since >= STOOD_LONG_MS) stoodLong = true
    }

    /** The destination was reached: the trip, or null when no route ever started it. Then the log is empty again. */
    fun arrived(): GuidedTrip? {
        val at = startedAt ?: return null
        return GuidedTrip(routerS, (clock() - at) / MS_PER_S, startMs, rerouted, stoodLong, simulated).also { clear() }
    }

    /** A new destination, or the drive ended without arriving: nothing to tell. */
    fun clear() {
        startedAt = null
        rerouted = false
        simulated = false
        stillSince = null
        stoodLong = false
    }

    companion object {
        /** Standing this long at once is a stop (a petrol pump, a meal), not traffic. */
        const val STOOD_LONG_MS = 5 * 60_000L
        private const val MS_PER_S = 1000.0
    }
}
