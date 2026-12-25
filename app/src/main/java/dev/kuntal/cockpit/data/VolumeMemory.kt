package dev.kuntal.cockpit.data

/**
 * The level an unmute brings back (night M9). A slider dragged from 14 to 0, or the knob turned down, passes 10, 5, 1 on the way,
 * and every one of them used to be kept: unmute then came back at 1. Changes less than [RUN_MS] apart are one run, and the level
 * the run began from is kept; a level that stood for [RUN_MS], or that was there when the mute came, is the new one to bring back.
 * Pure: the time is given in.
 */
class VolumeMemory(start: Int) {
    private var level = start
    private var since = Long.MIN_VALUE / 2          // the starting level has stood as long as anyone knows
    private var back: Int? = start.takeIf { it > 0 }

    /** The level is now [to] (a slider step, a key, the knob, Cockpit's own change). */
    fun changed(to: Int, nowMs: Long) {
        if (to == level) return
        if (nowMs - since >= RUN_MS && level > 0) back = level        // the level this run starts from had stood
        level = to; since = nowMs
    }

    /** A mute is coming: the level standing now is what comes back. */
    fun muting() { if (level > 0) back = level }

    /** What an unmute (or a "louder" while muted) starts from: the level that stood before, null when there never was one. */
    fun restore(nowMs: Long): Int? = level.takeIf { it > 0 && nowMs - since >= RUN_MS } ?: back

    companion object { const val RUN_MS = 3_000L }
}
