package dev.kuntal.cockpit.voice.core

/**
 * When "Hey Meg" stops listening on a phone put away after the drive: the open microphone and the recogniser ran all night. She rests
 * once nothing has used the unit for [REST_AFTER_MS]: screen off, not charging, no trip, route or car link. Pure: the clock and
 * "is it in use" are given.
 */
class WakeRest {
    private var idleSince: Long? = null

    /** Whether she rests at [now]; [inUse]: any one sign that she may be called. */
    fun rests(now: Long, inUse: Boolean): Boolean {
        if (inUse) { idleSince = null; return false }
        val since = idleSince ?: now.also { idleSince = it }
        return now - since >= REST_AFTER_MS
    }

    /** The driver called her: the time starts again. */
    fun used() { idleSince = null }

    companion object {
        const val REST_AFTER_MS = 10 * 60_000L
    }
}
