package dev.kuntal.cockpit.data

import dev.kuntal.cockpit.voice.core.PlayerStatus
import dev.kuntal.cockpit.voice.core.PlayingFacts

/**
 * What the player is playing, for Meg ("what's playing", "what's next", her chat model), from the app's [MediaSource]: the
 * player app by name, the position and length, the next row of the player's queue. Without a track it says why (no access, a
 * build without the listener, nothing playing), so she never guesses. Reads [MediaSource.current], which brings the position up to
 * now even when no screen is watching (the cockpit behind YouTube Music).
 */
object MediaFacts {
    fun of(m: MediaSource?): PlayingFacts {
        if (m == null) return PlayingFacts(PlayerStatus.NoPlayer)
        val s = m.current()
        val t = s?.track
        return when {
            s != null && t != null -> PlayingFacts(
                status = if (s.demo) PlayerStatus.Demo else PlayerStatus.Known,
                title = t.title, artist = t.artist, album = t.album, app = s.app, playing = s.playing,
                positionSec = s.positionSec, durationSec = t.durationSec,
                next = s.queue.getOrNull(s.index + 1)?.title?.takeIf { it.isNotBlank() },
                nextArtist = s.queue.getOrNull(s.index + 1)?.artist?.takeIf { it.isNotBlank() },
                ad = s.ad, failed = s.error != null,
            )
            m.sessionsUnavailable -> PlayingFacts(PlayerStatus.Unavailable)
            m.needsAccess -> PlayingFacts(PlayerStatus.NoAccess)
            else -> PlayingFacts(PlayerStatus.NoPlayer)
        }
    }
}
