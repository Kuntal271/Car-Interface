package dev.kuntal.cockpit.ui.components

/**
 * The tach needle's one sweep to full scale and back when Drive first opens (night review L19), as a car's dial does at the key.
 * Once per process, only while the car stands still or the drive is simulated; the numbers and the lit arc keep the real rpm.
 */
internal object NeedleSweep {
    const val UP_MS = 650L
    const val DOWN_MS = 850L
    const val TOTAL_MS = UP_MS + DOWN_MS
    private var used = false

    /** True the first time it is asked while [allowed]; never again in this process. */
    @Synchronized fun claim(allowed: Boolean): Boolean = (allowed && !used).also { if (it) used = true }

    /** Screenshots: no sweep in this process ([MainActivity][dev.kuntal.cockpit.MainActivity] says so, as ui/ may not ask the debug hooks). */
    @Synchronized fun skip() { used = true }

    /** How far up the dial the sweeping needle is [ms] after it starts: 0 to 1 eased out, then eased back to 0. */
    fun at(ms: Long): Float = when {
        ms <= 0L || ms >= TOTAL_MS -> 0f
        ms < UP_MS -> ease(ms / UP_MS.toFloat())
        else -> 1f - ease((ms - UP_MS) / DOWN_MS.toFloat())
    }

    private fun ease(x: Float) = 1f - (1f - x) * (1f - x)

    @Synchronized internal fun forget() { used = false }          // tests
}
