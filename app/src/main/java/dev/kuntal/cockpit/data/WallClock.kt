package dev.kuntal.cockpit.data

/**
 * Whether a wall-clock time can be trusted for a record that is kept for months (a fill-up, a service). A head unit without a
 * battery-backed clock starts in 1970 until it gets the time from GPS or the network; a record made then would make the oil change
 * "56 years overdue". Pure: the time comes in as an argument.
 */
object WallClock {
    /** 1 Jan 2024 00:00 UTC: no unit running this app has a real date before it. */
    const val EARLIEST_MS = 1_704_067_200_000L

    /** [earliest]: a later floor where the caller knows one, such as this build's own age (a unit may start at its firmware's date). */
    fun plausible(nowMs: Long, earliest: Long = EARLIEST_MS): Boolean = nowMs >= earliest
}
