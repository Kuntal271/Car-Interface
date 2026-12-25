package dev.kuntal.cockpit.data

/**
 * Typing while driving (night round M12): every search field goes read-only above [KMH], by the speed the map shows (the adapter's
 * or the GPS's, never the simulator's). An unknown speed does not lock: the phone demo and Lite without a fix keep working.
 */
object TypingLock {
    const val KMH = 10.0                 // a crawl in traffic still allows it, driving does not (the map's own rule, 2.8 m/s)
    const val SAY = "Pull over to type, or ask Meg"

    fun locked(read: SpeedRead): Boolean = (SpeedPick.onMap(read) ?: 0.0) > KMH
}
