package dev.kuntal.cockpit.data

import kotlin.math.floor

/** The moon's phase for a drawing of it: right to within a few hours, which is finer than an eye can tell. */
object Moon {
    /** How far round the month is at [epochMs]: 0 a new moon, 0.25 the first quarter (its right half lit), 0.5 full, 0.75 the last. */
    fun phase(epochMs: Long): Float {
        val months = (epochMs - NEW_MOON_MS) / MONTH_MS
        return (months - floor(months)).toFloat()
    }

    /** The clock of a unit that lost its battery starts in the past: its moon would be a made-up one. */
    fun known(epochMs: Long): Boolean = epochMs > CLOCK_SET_MS

    /** New moon of 6 January 2000, 18:14 UTC, and the mean month from one new moon to the next (29.530588853 days). */
    private const val NEW_MOON_MS = 947_182_440_000.0
    private const val MONTH_MS = 2_551_442_876.9
    private const val CLOCK_SET_MS = 1_735_689_600_000L            // 1 January 2025
}
