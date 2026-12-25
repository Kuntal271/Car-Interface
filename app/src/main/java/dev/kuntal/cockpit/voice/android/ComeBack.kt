package dev.kuntal.cockpit.voice.android

import android.os.SystemClock

/**
 * The timers that bring Cockpit back over another app: the split screen after a route handed to Google Maps (6 s), and Media once a
 * song YouTube Music opened plays (up to 20 s). Anything the driver opens since, by voice or by touch, ends them, so Cockpit never
 * covers the app just asked for. One generation for both: a new timer ends the older one. Main thread.
 */
object ComeBack {
    @Volatile private var run = 0
    @Volatile private var openedAt: Long? = null

    /** Starts a timer: the answer stays true until [cancel] or the next [start]. */
    fun start(): () -> Boolean {
        val mine = ++run
        return { mine == run }
    }

    /** Whether nothing was opened since now. Unlike [start] it ends no timer already going. */
    fun since(): () -> Boolean {
        val now = run
        return { now == run }
    }

    /** The driver opened or asked for something else: no timer brings Cockpit back over it. */
    fun cancel() { run++; openedAt = SystemClock.uptimeMillis() }

    /** Something was opened a moment ago: it may not be on the screen yet, though it will be. */
    val opening: Boolean get() = openedAt?.let { SystemClock.uptimeMillis() - it in 0 until OPENING_MS } == true

    private const val OPENING_MS = 5_000L
}
