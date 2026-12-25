package dev.kuntal.cockpit.voice.android

import android.os.SystemClock
import dev.kuntal.cockpit.voice.core.Effect
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.Planner
import dev.kuntal.cockpit.voice.core.Replies
import dev.kuntal.cockpit.voice.core.TaskSpecs

/**
 * A song she is asked for: the driver ends up on Cockpit's own Media screen (or stays on Maps and music, which has the player too)
 * while it plays behind. Quietly when YouTube Music is the player and takes the search; else its screen opens, and Cockpit comes back
 * over it once the song plays ([SongStart]). Main thread.
 */
internal class MegSongs(
    private val start: SongStart,
    private val launcher: TaskLauncher,
    private val host: () -> MegHost?,
    /** Google Maps is guiding: a song asked for over it leads back to it. */
    private val mapsGuides: () -> Boolean,
    /** Brings Cockpit over the app in front (MegEffects). */
    private val front: (String?) -> Boolean,
) {
    /** The song last sent to the player, until the turn takes it to see whether it starts ([SongWait]). */
    var asked: SongAsked? = null

    fun play(e: Effect.PlayFromSearch, r: Replies): Did {
        val h = host()
        val on = start.sounding()
        val was = h?.playingFacts()
        fun sent(opened: Boolean) = SongAsked(e.query, Planner.titleCase(e.query), on, was, opened, SystemClock.uptimeMillis())
        asked = null
        if (h?.playSearch(e.query, e.pkg) == true) {
            h.songs?.add(e.query)
            asked = sent(opened = false)
            if (h.inFront) showMusic(h)
            return Did.Done
        }
        val toMaps = mapsGuides() && h?.inFront != true
        val out = start.play(e.query, e.pkg) { if (!toMaps || !launcher.showApp(TaskSpecs.GOOGLE_MAPS)) showMusic(host()) }
        if (out == Handoff.Done) h?.songs?.add(e.query)
        if (out == Handoff.Done) asked = sent(opened = true)
        // Only the web search opened: nothing plays yet, so she says so.
        return handed(out, "YouTube Music", r, tap = r.searchOpened(Planner.titleCase(e.query)))
    }

    /** The driver asked for another app, or for the music to stop: Cockpit does not come back over it. */
    fun cancel() = start.cancel()

    private fun showMusic(h: MegHost?) {
        if (h?.onSplit == true) front(null) else openScreen(h, "media", Replies(Lang.En), front)
    }
}
