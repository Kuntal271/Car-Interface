package dev.kuntal.cockpit.voice.android

/**
 * The timers that bring Cockpit back over another app: the split screen after a route handed to Google Maps (6 s), and Media once a
 * song YouTube Music opened plays (up to 20 s). Anything the driver opens since, by voice or by touch, ends them, so Cockpit never
 * covers the app just asked for. One generation for both: a new timer ends the older one. Main thread.
 */
object ComeBack {
    @Volatile private var run = 0

    /** Starts a timer: the answer stays true until [cancel] or the next [start]. */
    fun start(): () -> Boolean {
        val mine = ++run
        return { mine == run }
    }

    /** The driver opened or asked for something else: no timer brings Cockpit back over it. */
    fun cancel() { run++ }
}
