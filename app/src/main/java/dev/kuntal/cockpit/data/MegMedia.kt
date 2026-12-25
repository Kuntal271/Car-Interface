package dev.kuntal.cockpit.data

import dev.kuntal.cockpit.voice.core.Loop
import dev.kuntal.cockpit.voice.core.MediaCtl
import dev.kuntal.cockpit.voice.core.MediaOp

/**
 * Meg's player commands carried out on the app's [MediaSource]. Each returns true only when the command reached a player: she
 * says "Paused." after a true and "couldn't reach the music player" after a false, so a false is what keeps her honest when no
 * player is there. Pure, so the whole chain from her words to the player's controls is a JVM test.
 */
object MegMedia {
    fun media(m: MediaSource?, op: MediaOp): Boolean {
        if (m == null || !m.reaches(play = op == MediaOp.Play)) return false
        when (op) { MediaOp.Play -> m.play(); MediaOp.Pause -> m.pause(); MediaOp.Next -> m.next(); MediaOp.Prev -> previous(m) }
        return true
    }

    /**
     * "Previous song" by voice: by the time it is said the song is nearly always past 3 s, where players restart the track instead
     * (as [MediaReducer.prev] does). Back to the start first, then previous; never two previous, which a player without the rule
     * would take as two songs back. The on-screen key keeps the player's own rule.
     */
    private fun previous(m: MediaSource) {
        val s = m.current()
        if (s != null && s.canSeek && s.positionSec > MediaReducer.RESTART_SEC) m.seekTo(0)
        m.prev()
    }

    /** The finer controls need a session (a media key cannot seek or shuffle): false without one, and false when the player refuses. */
    fun control(m: MediaSource?, ctl: MediaCtl): Boolean {
        val s = m?.current() ?: return false
        return when (ctl) {
            is MediaCtl.SeekBy -> m.seekBy(ctl.sec)
            MediaCtl.Restart -> s.canSeek && run { m.seekTo(0); true }
            is MediaCtl.Shuffle -> { m.setShuffle(ctl.on); true }
            is MediaCtl.Repeat -> { m.setRepeat(repeatOf(ctl.mode)); true }
            is MediaCtl.Like -> m.like(ctl.up)
        }
    }

    /**
     * "Play Arijit Singh" straight to the session of [pkg] (YouTube Music) when it is the player and offers search: nothing comes to
     * the front and the driver stays on the map. False otherwise; the caller then opens the app's own search screen.
     */
    fun playSearch(m: MediaSource?, query: String, pkg: String): Boolean = m?.current()?.pkg == pkg && m.playSearch(query)

    fun repeatOf(l: Loop): RepeatMode = when (l) { Loop.Off -> RepeatMode.Off; Loop.One -> RepeatMode.One; Loop.All -> RepeatMode.All }
}
