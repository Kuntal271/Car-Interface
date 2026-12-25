package dev.kuntal.cockpit.voice.android

import android.os.Handler
import android.os.SystemClock
import dev.kuntal.cockpit.data.PlayWatch
import dev.kuntal.cockpit.data.SongCheck
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.PlayingFacts
import dev.kuntal.cockpit.voice.core.SongReplies

/** A song sent to the player: what sounded and played just before, and whether YouTube Music's own screen had to open for it. */
class SongAsked(val query: String, val song: String, val overMusic: Boolean, val was: PlayingFacts?, val opened: Boolean, val atMs: Long)

/**
 * "Play Kesariya" is only called playing once it is (night round, M3 and M16). Asked for in silence and on its own, the turn waits with
 * "Finding Kesariya" on the screen: the song heard is the answer, and silence is said ([await]). Asked for over other music, or with
 * something else in the same sentence, her reply goes first and the song is looked at behind it ([follow]): only a song that did not
 * start is worth a word. A new command ends both. Main thread.
 */
class SongWait(private val main: Handler, private val sound: () -> Boolean, private val facts: () -> PlayingFacts?, private val turn: Turn) {
    /** What the wait needs from the turn it belongs to ([MegController]). */
    interface Turn {
        val now: Int
        /** The turn stays open with [says] on the screen, at most [WAIT_MS]. */
        fun waiting(heard: String, says: String)
        /** The song is heard: [shows] stands on the screen a moment and the turn ends without a word. */
        fun heard(heard: String, shows: String, lang: Lang)
        fun silent(heard: String, says: String, lang: Lang)
        /** Says [says] on its own; false when she is not free to now. */
        fun later(says: String, lang: Lang): Boolean
    }

    private var run = 0

    fun cancel() { run++ }

    /**
     * Looks whether [a] starts, when a song was sent to the player at all. True when the turn waits for it: asked for alone, by the
     * driver's own command ([alone]), and in silence. Her chat's own words are said as they are, with the look behind them.
     */
    fun takes(a: SongAsked?, alone: Boolean, heard: String, says: String, lang: Lang): Boolean {
        if (a == null) return false
        val waits = alone && !a.overMusic
        if (waits) { turn.waiting(heard, says); await(a, heard, lang) } else follow(a, lang)
        return waits
    }

    private fun await(a: SongAsked, heard: String, lang: Lang) {
        val t = turn.now
        val r = SongReplies(lang)
        look(++run, a) { step ->
            if (t == turn.now) {
                if (step == PlayWatch.Step.Heard) turn.heard(heard, r.playing(a.song), lang)
                else turn.silent(heard, r.notStarted(a.song, a.opened), lang)
            }
        }
    }

    /** The turn goes on; she comes back to [a] only when it did not start. */
    fun follow(a: SongAsked, lang: Lang) {
        val mine = ++run
        val r = SongReplies(lang)
        look(mine, a) { step ->
            if (step == PlayWatch.Step.Silent) tell(mine, if (a.overMusic) r.didNotStart(a.song) else r.notStarted(a.song, a.opened), lang, TELL_TRIES)
        }
    }

    private fun look(mine: Int, a: SongAsked, end: (PlayWatch.Step) -> Unit) {
        main.postDelayed({
            if (mine == run) {
                val ms = SystemClock.uptimeMillis() - a.atMs
                val step = if (a.overMusic) SongCheck.overMusic(ms, a.query, a.was, facts()) else SongCheck.fromSilence(ms, sound(), facts())
                if (step == PlayWatch.Step.Wait) look(mine, a, end) else end(step)
            }
        }, PlayWatch.TICK_MS)
    }

    /** Said as soon as she is free, for a while: later than that the driver has long seen it. */
    private fun tell(mine: Int, says: String, lang: Lang, tries: Int) {
        if (mine != run || tries == 0 || turn.later(says, lang)) return
        main.postDelayed({ tell(mine, says, lang, tries - 1) }, TELL_AGAIN_MS)
    }

    companion object {
        /** Longer than [await] ever takes: the deadline of the state shown meanwhile. */
        const val WAIT_MS = PlayWatch.LOADING_MS + 2_000L
        private const val TELL_AGAIN_MS = 1_000L
        private const val TELL_TRIES = 20
    }
}
