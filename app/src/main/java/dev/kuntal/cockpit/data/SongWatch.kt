package dev.kuntal.cockpit.data

/**
 * Follows a song that a music app had to open its own screen for, from the moment it was asked, and says when Cockpit may come back to
 * the front: once the song is really playing ([Step.ComeBack]). Pure: the clock and "is music playing" are given to [at], which the
 * caller calls a few times a second.
 *
 * [before]: music was already playing when the song was asked for, so hearing music says nothing about the new song: the app then gets
 * [SWITCH_MS] to change over.
 */
class SongWatch(private val before: Boolean) {
    enum class Step { Wait, ComeBack, GiveUp }

    private var onSince: Long? = null

    /** [ms] since the song was asked for. */
    fun at(ms: Long, sound: Boolean): Step {
        val on = if (sound) onSince ?: ms else null
        onSince = on
        val plays = on != null && if (before) ms >= SWITCH_MS else ms - on >= SETTLE_MS
        return when {
            plays -> Step.ComeBack
            ms >= GIVE_UP_MS -> Step.GiveUp            // nothing plays: the app stays in front, where the driver sees why
            else -> Step.Wait
        }
    }

    companion object {
        /** Music heard without a break for this long is the song, not a click or a notification. */
        const val SETTLE_MS = 1_000L
        /** With music already playing: how long the app gets to change to the new song. */
        const val SWITCH_MS = 5_000L
        const val GIVE_UP_MS = 20_000L
    }
}
