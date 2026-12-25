package dev.kuntal.cockpit.data

import dev.kuntal.cockpit.vehicle.MonotonicClock
import dev.kuntal.cockpit.vehicle.VehicleSample
import dev.kuntal.cockpit.vehicle.VehicleSource
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import java.io.IOException

/**
 * The speed from the unit's GPS as a [VehicleSource]: Cockpit Lite's only live reading (ADR-0017). Trip A, the trip history and the
 * drive score work from the speed alone, so they run on it as they do on an adapter's.
 *
 * Once a second: the GPS's own speed, or a sample without one while the fix is old (a tunnel, a car park), so the screen shows a dash
 * and never the last speed as if it were live. No fix for [LOST_MS] ends it, as an adapter that went away: a trip still open ends too.
 */
class GpsSpeed(
    /** Starts the GPS; false when location is not allowed or is switched off (asked again by the repository, as any lost link). */
    private val start: () -> Boolean,
    private val stop: () -> Unit,
    /** The last fix's speed in m/s and its age in ms; null before the first fix with a speed. */
    private val speed: () -> Pair<Double, Long>?,
    private val now: () -> Long = MonotonicClock,
) : VehicleSource {
    override fun samples(): Flow<VehicleSample> = flow {
        if (!start()) throw IOException("location is off or not allowed")
        try {
            // Nothing before the first new fix: "looking", not a dash. The one the system remembers from this morning is not it, and
            // giving up on it would switch a cold GPS off every few seconds, before it ever finds the sky.
            var found = false
            var lastTs = Long.MIN_VALUE
            while (true) {
                speed()?.let { (mps, age) ->
                    found = found || age <= OLD_MS
                    if (found && age > LOST_MS) throw IOException("no GPS fix")
                    if (found) {
                        lastTs = stamp(lastTs, age)
                        emit(VehicleSample(tsMs = lastTs, speedKmh = if (age > OLD_MS) null else kmh(mps)))
                    }
                }
                delay(EVERY_MS)
            }
        } finally {
            stop()
        }
    }

    /**
     * The sample's time: when its fix was taken, not when it was read (night C23). A fix that came late then spreads its change of
     * speed over the seconds it really took, instead of landing in one: a late fix after 60, 60 read as a hard stop. The same fix
     * read again keeps its exact stamp ([SAME_FIX_MS]), which the trip and the habits skip; an old fix (a dash) is stamped now. Never
     * backwards.
     */
    private fun stamp(lastTs: Long, age: Long): Long {
        val at = if (age > OLD_MS) now() else now() - age
        return if (at - lastTs in -SAME_FIX_MS..SAME_FIX_MS) lastTs else maxOf(lastTs, at)
    }

    /** A standing car's GPS wanders at a walking pace: under [STILL_KMH] it stands, or a night in the garage would drive Trip A. */
    private fun kmh(mps: Double): Double = (mps * KMH_PER_MPS).let { if (it < STILL_KMH) 0.0 else it }

    companion object {
        const val EVERY_MS = 1_000L
        const val OLD_MS = 3_500L
        const val LOST_MS = 3 * 60_000L
        const val STILL_KMH = 3.0
        private const val SAME_FIX_MS = 50L
        private const val KMH_PER_MPS = 3.6
    }
}

/** What stands in the way of a GPS speed, for the Speed card in Cockpit Lite. */
enum class GpsWait { NotAllowed, Approximate, SwitchedOff, Searching }
