package dev.kuntal.cockpit.data

import kotlin.math.abs
import kotlin.math.exp

/**
 * Frame-rate independent exponential smoothing. One call per frame with that frame's dt;
 * two half steps equal one full step, so 30 fps and 60 fps look the same.
 */
object Smoother {
    private const val SNAP = 1e-3f

    fun step(current: Float, target: Float, dtSec: Float, tauSec: Float): Float {
        if (dtSec <= 0f) return current
        val next = current + (target - current) * (1f - exp(-dtSec / tauSec))
        return if (abs(target - next) < SNAP) target else next
    }

    /** The step a first frame after idling takes (one 60 Hz frame), so a value starts moving on the very first frame. */
    const val NOMINAL_FRAME_NS = 16_666_667L
    private const val NS_PER_SEC = 1e9f

    /**
     * The glide loop behind the UI's smoothed values: ONE long-lived loop that reads the latest [goal] on every frame, so samples
     * arriving faster than frames never restart it (restarting on every sample froze the value whenever frames were slower than
     * samples). While the value sits on its goal it waits in [awaitMove] and schedules no frames. [frame] returns the frame time
     * in ns. When [light] is true it steps on every second frame only; the step uses the real elapsed time, so the speed is kept.
     */
    suspend fun glide(
        goal: () -> Float, value: () -> Float, set: (Float) -> Unit, tauSec: Float,
        frame: suspend () -> Long, awaitMove: suspend () -> Unit, light: () -> Boolean = { false },
    ) {
        var last = 0L
        var fresh = true                     // the first frame after idling has no previous frame to measure from
        var skip = false
        while (true) {
            if (value() == goal()) { awaitMove(); fresh = true }
            val now = frame()
            if (fresh) { last = now - NOMINAL_FRAME_NS; fresh = false }
            if (light()) { skip = !skip; if (skip) continue }
            set(step(value(), goal(), (now - last) / NS_PER_SEC, tauSec))
            last = now
        }
    }
}
