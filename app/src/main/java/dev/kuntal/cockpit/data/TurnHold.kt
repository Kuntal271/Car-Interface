package dev.kuntal.cockpit.data

/**
 * Whether what Cockpit would say on its own waits for a turn (qa-drive 35, 36, 52). A turn is only near while the car moves at
 * [MOVING_KMH] or more by the best speed there is (the adapter's or the GPS's): standing at the pump or in a jam a few metres from
 * a turn, nobody is turning. With no speed known, and in any case, a line waits at most [MAX_HOLD_MS]: a safety line overdue behind
 * a queue of lights is said, and nothing is held for ever. Pure, on a clock given in; one per caller, asked while it has a line waiting.
 */
class TurnHold {
    private var since = Long.MIN_VALUE
    private var askedAt = Long.MIN_VALUE

    /** True: hold the line now. [nearTurn]: a turn is within reach by distance; [kmh]: the best speed, null when none is known. */
    fun holds(nowMs: Long, nearTurn: Boolean, kmh: Double?): Boolean {
        // asked again after a pause: a new line is waiting, its own 60 s start now
        if (askedAt == Long.MIN_VALUE || nowMs - askedAt !in 0..NEW_LINE_MS) since = nowMs
        askedAt = nowMs
        val moving = kmh == null || kmh >= MOVING_KMH
        val hold = nearTurn && moving && nowMs - since < MAX_HOLD_MS
        if (!hold) since = nowMs                    // let through: whatever waits next starts its own wait
        return hold
    }

    companion object {
        const val MOVING_KMH = 5.0
        const val MAX_HOLD_MS = 60_000L
        /** Longer than any caller's pause between two asks (Meg's reminders look every 15 s). */
        const val NEW_LINE_MS = 30_000L
    }
}
