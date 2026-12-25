package dev.kuntal.cockpit.data

import dev.kuntal.cockpit.voice.core.PlayerStatus
import dev.kuntal.cockpit.voice.core.PlayingFacts

/**
 * Whether a song that was asked for really started (night round, M3 and M16). Pure, beside [PlayWatch]: the clock, the sound and what
 * the player says are given in.
 */
object SongCheck {
    /** With music already on, how long the player gets to change over. */
    const val SWITCH_MS = 8_000L

    /** Nothing sounded before: music heard is the song. A player that says it plays while nothing sounds yet is loading. */
    fun fromSilence(elapsedMs: Long, sounding: Boolean, now: PlayingFacts?): PlayWatch.Step =
        PlayWatch.at(elapsedMs, sounding, loading = now?.status == PlayerStatus.Known && now.playing)

    /**
     * Music sounded before, so sound proves nothing: the song started when the track changed, began again, or is the one asked for.
     * [PlayWatch.Step.Silent] only when the player shows the same track going on as [was], or reports an error; a player that cannot be
     * seen is never called silent.
     */
    fun overMusic(elapsedMs: Long, query: String, was: PlayingFacts?, now: PlayingFacts?): PlayWatch.Step = when {
        now?.failed != true && started(query, was, now) -> PlayWatch.Step.Heard
        elapsedMs < SWITCH_MS -> PlayWatch.Step.Wait
        now?.failed == true || seen(was) && seen(now) -> PlayWatch.Step.Silent
        else -> PlayWatch.Step.Heard
    }

    private fun seen(f: PlayingFacts?) = f != null && f.status == PlayerStatus.Known && f.hasTrack

    private fun started(query: String, was: PlayingFacts?, now: PlayingFacts?): Boolean {
        if (was == null || now == null || !now.playing) return false
        if (!seen(was) || !seen(now)) return false
        val changed = now.title != was.title || now.artist != was.artist
        // asked in its first seconds, a song begun again looks like one going on: the driver gets the benefit of the doubt
        val again = was.positionSec <= JUST_BEGUN_SEC || now.positionSec < was.positionSec - 1
        return changed || again || "${now.title} ${now.artist}".contains(query.trim(), ignoreCase = true)
    }

    private const val JUST_BEGUN_SEC = 3
}
