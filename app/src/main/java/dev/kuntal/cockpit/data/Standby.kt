package dev.kuntal.cockpit.data

import kotlin.math.abs

/**
 * Standby (the clock screen after idling): when to enter it. Never while the car moves, never when the owner turned it off.
 * Waking is any touch. [driftPx] moves the clock a few pixels each minute so a static image never burns into the panel.
 */
object Standby {
    val CHOICES = listOf(0, 5, 10, 30)            // minutes; 0 = off
    const val MOVING_KMH = 3.0

    fun label(min: Int) = if (min == 0) "Off" else "$min min"

    fun shouldSleep(idleMs: Long, timeoutMin: Int, speedKmh: Double?): Boolean =
        timeoutMin > 0 && idleMs >= timeoutMin * 60_000L && (speedKmh == null || speedKmh < MOVING_KMH)

    /** Night hours (20:00 to 05:59): the standby clock dims so a parked car's screen does not glare. */
    fun isNight(hour: Int): Boolean = hour >= NIGHT_FROM || hour < NIGHT_UNTIL
    private const val NIGHT_FROM = 20
    private const val NIGHT_UNTIL = 6

    /** Small walk of the clock around its home position, a function of the minute only. Range -6..+6 px. */
    fun driftPx(minuteOfDay: Int): Pair<Int, Int> {
        val steps = intArrayOf(0, 4, 6, 4, 0, -4, -6, -4)
        val i = abs(minuteOfDay) % steps.size
        return steps[i] to steps[(i + 2) % steps.size]
    }
}

/**
 * Whether Cockpit keeps the screen on (night findings S2, S3, S5): the phone's own timeout went dark in a mount while the map guided.
 * On while a route runs (ours or Google's turn card), while Meg is up, while the car moves (a real speed: the adapter's or the GPS's,
 * never the simulator's, or the demo would keep a phone on a desk lit for ever) and for [AFTER_MOVING_MS] after it last moved (a red
 * light, a jam). Off on Standby, and when parked and idle: the phone's timeout decides then. Pure.
 */
object KeepAwake {
    const val AFTER_MOVING_MS = 5 * 60_000L

    fun wanted(onStandby: Boolean, routed: Boolean, megUp: Boolean, kmh: Double?, simulated: Boolean, msSinceMoved: Long?): Boolean {
        if (onStandby) return false
        if (routed || megUp) return true
        if (simulated) return false
        return (kmh ?: 0.0) >= Standby.MOVING_KMH || (msSinceMoved != null && msSinceMoved < AFTER_MOVING_MS)
    }

    /** A real speed of a moving car (the simulator's does not count). */
    fun moving(kmh: Double?, simulated: Boolean): Boolean = !simulated && (kmh ?: 0.0) >= Standby.MOVING_KMH
}

/** The boot splash timeline (design: boot.html, about 3.6 s). Every value is a 0..1 function of time; the screen only draws it. */
object BootAnim {
    const val TOTAL_MS = 3_600L
    fun clamp(x: Float) = if (x < 0f) 0f else if (x > 1f) 1f else x
    private fun span(t: Long, a: Long, b: Long) = clamp((t - a).toFloat() / (b - a))
    fun oval(t: Long) = span(t, 0, 800)
    fun ring(t: Long) = span(t, 500, 1_700)
    fun script(t: Long) = span(t, 1_100, 1_900)
    fun welcome(t: Long) = span(t, 1_800, 2_500)
    fun loadBar(t: Long) = span(t, 800, TOTAL_MS)
    fun done(t: Long) = t >= TOTAL_MS

    /**
     * A drawn look's start-up picture: the closed thing arrives with the oval, stays solid while the open one comes in over it, and
     * fades only once the open one is whole (the last 40 % of the opening), so one of the two is always solid: both used to be
     * half see-through at once, a pale double picture (night review L1).
     */
    fun closed(t: Long) = oval(t) * (1f - clamp((script(t) - OPEN_SOLID) / (1f - OPEN_SOLID)))
    fun opened(t: Long) = clamp(script(t) / OPEN_SOLID)
    private const val OPEN_SOLID = .6f
}
