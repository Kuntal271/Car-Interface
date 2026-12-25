package dev.kuntal.cockpit.data

import kotlin.math.abs
import kotlin.math.exp

/**
 * Frame-rate independent exponential smoothing. One call per frame with that frame's dt;
 * two half steps equal one full step, so 30 fps and 60 fps look the same.
 */
object Smoother {
    /** How close counts as there, in the value's own unit: right for bars and shares of 1. Revs, in thousands, want a larger one. */
    const val SETTLE = 1e-3f

    fun step(current: Float, target: Float, dtSec: Float, tauSec: Float, settle: Float = SETTLE): Float = when {
        // A NaN anywhere spread into the value and stayed there for good (NaN + anything is NaN), so a bad reading holds the value,
        // a value that already went bad jumps to the next good reading, and a bad frame time (NaN, zero, backwards) moves nothing.
        target.isNaN() -> current
        !current.isFinite() -> target
        !(dtSec > 0f) -> current
        !(tauSec > 0f) || tauSec.isInfinite() -> target            // no usable time constant: no smoothing, rather than running away
        else -> {
            val raw = current + (target - current) * (1f - exp(-dtSec / tauSec))
            // Near 10 000 000 floats are 1 apart: a fraction of the last gap rounds back to the value itself, which then never
            // reached its goal and the glide loop drew frames forever. Move at least to the neighbouring float instead.
            val next = if (raw == current) Math.nextAfter(current, target.toDouble()) else raw
            // the gap between two huge opposite values overflows to infinity: that step lands on the goal
            if (!next.isFinite() || abs(target - next) < settle) target else next
        }
    }

    /**
     * Whether [value] may rest where it is for [goal]. A NaN goal can never be reached (NaN equals nothing), so it counts as settled
     * instead of drawing frames for ever; a [value] that is NaN itself is never settled, so the next good reading wakes it.
     */
    fun settled(value: Float, goal: Float, settle: Float = SETTLE): Boolean = goal.isNaN() || goal == value || abs(goal - value) <= settle

    /** The step a first frame after idling takes (one 60 Hz frame), so a value starts moving on the very first frame. */
    const val NOMINAL_FRAME_NS = 16_666_667L
    private const val NS_PER_SEC = 1e9f

    /**
     * The glide loop behind the UI's smoothed values: ONE long-lived loop that reads the latest [goal] on every frame, so samples
     * arriving faster than frames never restart it (restarting on every sample froze the value whenever frames were slower than
     * samples). While the value sits on its goal it waits in [awaitMove] and schedules no frames. [frame] returns the frame time
     * in ns. When [light] is true it steps on every second frame only; the step uses the real elapsed time, so the speed is kept.
     * [settle]: a goal this close is not worth a frame. The revs of an idling engine wander by a few at every reading.
     */
    suspend fun glide(
        goal: () -> Float, value: () -> Float, set: (Float) -> Unit, tauSec: Float,
        frame: suspend () -> Long, awaitMove: suspend () -> Unit, light: () -> Boolean = { false },
        settle: Float = SETTLE,
    ) {
        var last = 0L
        var fresh = true                     // the first frame after idling has no previous frame to measure from
        var skip = false
        while (true) {
            if (settled(value(), goal(), settle)) { awaitMove(); fresh = true }
            val now = frame()
            if (fresh) { last = now - NOMINAL_FRAME_NS; fresh = false }
            if (light()) { skip = !skip; if (skip) continue }
            set(step(value(), goal(), (now - last) / NS_PER_SEC, tauSec, settle))
            last = now
        }
    }
}
