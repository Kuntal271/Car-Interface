package dev.kuntal.cockpit.data

import dev.kuntal.cockpit.vehicle.VehicleSample
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.getAndUpdate

data class TripState(
    val distanceKm: Double = 0.0,
    val avgKmh: Double = 0.0,
    val topKmh: Double = 0.0,
    val zeroTo100Best: Double? = null,
    val peakBoostKpa: Double? = null,
    val elapsedSec: Long = 0,
)

/**
 * Trip counters from the speed samples alone: distance by integration, top speed, average over elapsed time,
 * and the best 0-100 km/h run. A run is only timed from a true standstill (rolling starts do not count).
 */
class TripTracker {
    private var lastT: Long? = null
    private var lastKmh = 0.0
    private var distanceKm = 0.0
    private var firstT: Long? = null
    private var elapsedMs = 0L
    private var topKmh = 0.0
    private var best: Double? = null
    private var runStartMs: Long? = null
    private var peakBoost: Double? = null
    private var unchecked = false             // lastKmh is a first reading nothing has been checked against yet

    private companion object {
        const val MAX_KMH_PER_SEC = 60.0      // about 1.7 g: harder than any braking or launch, so a bigger step is a bad reading
        const val MAX_PLAUSIBLE_KMH = 400.0   // no road car; the OBD parser already stops at 250, this keeps the counters safe whatever feeds them
        const val MAX_GAP_MS = 5_000L         // longer than this the adapter was gone (or the app was paused)
        const val MIN_ZERO_TO_100_S = 3.0     // no road car does it faster
        const val MAX_RUN_MS = 30_000L        // and none takes longer: past this it was a crawl, not a run
        const val MS_PER_SEC = 1_000L
    }

    fun accept(s: VehicleSample) {
        s.boostKpa?.takeIf { it.isFinite() }?.let { b -> if (peakBoost.let { p -> p == null || b > p }) peakBoost = b }      // a NaN first would stick
        val v = s.speedKmh ?: return
        if (!v.isFinite() || v < 0.0 || v > MAX_PLAUSIBLE_KMH) return             // a damaged reading is not a speed (the first sample after a gap has no rate check to catch it)
        val t = s.tsMs
        if (firstT == null) firstT = t
        var prev = lastT
        if (prev != null) {
            val dt = t - prev
            if (dt == 0L) return                                                  // duplicate sample
            if (dt < 0 || dt > MAX_GAP_MS) { prev = null; runStartMs = null }     // data was gone or the clock stepped back: nothing to integrate, a run in flight is void
            else if (Math.abs(v - lastKmh) / (dt / 1000.0) > MAX_KMH_PER_SEC) {   // no car does that: one of the two readings is damaged
                // If the earlier one was never checked (first after a gap), it is the suspect: start again from this one. Otherwise drop this.
                if (unchecked) { lastT = t; lastKmh = v; runStartMs = null }
                return
            }
        }
        if (prev != null) {
            val dt = t - prev
            distanceKm += (v + lastKmh) / 2.0 * dt / 3_600_000.0
            elapsedMs += dt
        }
        // A reading counts for the top once the next one passes the rate check against it: the first reading after a gap has nothing to
        // be checked against, and a damaged one stuck as the top (and every good reading after it was dropped as a "glitch").
        if (prev != null) topKmh = maxOf(topKmh, v, lastKmh)
        unchecked = prev == null

        // 0-100: arm at standstill, time until the first sample at or above 100 (crossing interpolated).
        if (v < 1.0) runStartMs = t
        else if (runStartMs != null) {
            if (t - runStartMs!! > MAX_RUN_MS) runStartMs = null                         // a crawl that later joins the highway is no run
            else if (v >= 100.0) {
                val crossT = if (prev != null && v > lastKmh) prev + ((100.0 - lastKmh) / (v - lastKmh) * (t - prev)).toLong() else t
                val dur = (crossT - runStartMs!!) / 1000.0
                if (dur >= MIN_ZERO_TO_100_S && (best == null || dur < best!!)) best = dur
                runStartMs = null
            }
        }
        lastT = t; lastKmh = v
    }

    fun snapshot() = TripState(
        distanceKm = distanceKm,
        avgKmh = if (elapsedMs > 0) distanceKm / (elapsedMs / 3_600_000.0) else 0.0,
        topKmh = topKmh,                      // an unchecked reading is not the top until the next one agrees
        zeroTo100Best = best,
        peakBoostKpa = peakBoost,
        elapsedSec = elapsedMs / 1000,
    )

    /**
     * Trip A as it was when the process was killed ([TripCheckpoint]): its distance, time, top speed, 0-100 and peak boost go on
     * from there. Nothing is integrated across the time the app was gone (no reading to integrate from), so nothing is counted twice.
     */
    fun restore(t: TripState) {
        reset()
        distanceKm = t.distanceKm.takeIf { it.isFinite() && it >= 0 } ?: 0.0
        elapsedMs = t.elapsedSec.coerceAtLeast(0) * MS_PER_SEC
        topKmh = t.topKmh.takeIf { it.isFinite() && it in 0.0..MAX_PLAUSIBLE_KMH } ?: 0.0
        best = t.zeroTo100Best?.takeIf { it.isFinite() && it >= MIN_ZERO_TO_100_S }
        peakBoost = t.peakBoostKpa?.takeIf { it.isFinite() }
    }

    fun reset() {
        lastT = null; lastKmh = 0.0; distanceKm = 0.0; firstT = null; elapsedMs = 0; topKmh = 0.0; best = null; runStartMs = null; peakBoost = null
        unchecked = false
    }
}

/** "Reset Trip A" from the UI: the tracker lives inside the data source, so the request is a flag the repository honours on the next sample. */
object TripResets { val a = ResetFlag() }

/** The request: set by the UI, taken once by the repository, which can also wait for one ([asked]) instead of looking four times a second. */
class ResetFlag {
    private val on = MutableStateFlow(false)
    fun get(): Boolean = on.value
    fun set(v: Boolean) { on.value = v }
    fun getAndSet(v: Boolean): Boolean = on.getAndUpdate { v }

    /** Returns once a reset is asked for (at once when one already is); it is still to be taken with [getAndSet]. */
    suspend fun asked() { on.first { it } }
}
