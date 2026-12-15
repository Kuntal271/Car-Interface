package dev.kuntal.cockpit.voice.android

import android.os.Handler
import dev.kuntal.cockpit.voice.core.Effect
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.MapMiss
import dev.kuntal.cockpit.voice.core.Outcome
import dev.kuntal.cockpit.voice.core.Planner
import dev.kuntal.cockpit.voice.core.Replies
import dev.kuntal.cockpit.voice.core.TaskSpecs

/**
 * A route the cockpit's own map is looking up, and what she says about it. She used to say "Starting navigation to Airport" and
 * correct herself a moment later when the map, offline, could not look it up (team maps' finding). Now she waits for the map's
 * answer: a short holding line past [HOLD_MS], and with no answer by [WAIT_MS] the trip counts as taken (the map is still
 * routing). When the map did not take it, Google Maps does, and she says what really happened ([says]). Main thread.
 */
class MapWait(private val main: Handler, private val effects: MegEffects, private val online: () -> Boolean, private val turn: Turn) {
    /** What the wait needs from the turn it belongs to ([MegController]). */
    interface Turn {
        /** The turn counter now: an answer after the turn moved on is said on its own ([later]). */
        val now: Int
        fun holding(heard: String, says: String, lang: Lang)
        /** The map took the trip: the turn's own reply is said. */
        fun found(p: Pending)
        fun missed(heard: String, says: String, lang: Lang)
        /** Said once she is free: the answer came after her turn ended. */
        fun later(says: String)
    }

    /** The turn's reply, held until the map answers about [place]. */
    class Pending(val t: Int, val place: String, val out: Outcome.Done, val heard: String, val lang: Lang, val talk: MegChat.Talk?)

    private var pending: Pending? = null

    fun await(p: Pending) {
        pending = p
        main.postDelayed({
            if (pending === p && p.t == turn.now) turn.holding(p.heard, Replies(p.lang).lookingUp(Planner.titleCase(p.place)), p.lang)
        }, HOLD_MS)
        main.postDelayed({ if (pending === p && p.t == turn.now) answered(p.place, found = true, searched = true) }, WAIT_MS)
    }

    /** The map's answer about [place]: found or not, and whether it searched at all (no position: nothing was looked up). */
    fun answered(place: String, found: Boolean, searched: Boolean) {
        val p = pending?.takeIf { it.t == turn.now && it.place == place }
        if (p == null) {
            if (!found) turn.later(says(place, Lang.En, searched))
            return
        }
        cancel()
        if (found) turn.found(p) else turn.missed(p.heard, says(place, p.lang, searched), p.lang)
    }

    fun cancel() { pending = null; effects.lookingUp = null }

    /**
     * Google Maps takes the trip to [destination], and what she says is true: "I couldn't find" only after a real search, "Google
     * Maps is taking you" only when it really opened.
     */
    fun says(destination: String, lang: Lang, searched: Boolean = true): String {
        val r = Replies(lang)
        val google = Effect.OpenUrl(TaskSpecs.mapsDirections(destination), TaskSpecs.GOOGLE_MAPS, fallback = TaskSpecs.googleNavigation(destination))
        val failed = effects.run(google, r)
        val why = when { !online() -> MapMiss.Offline; !searched -> MapMiss.NoPosition; else -> MapMiss.NotFound }
        return MapMiss.says(r, why, Planner.titleCase(destination), failed)
    }

    companion object {
        const val HOLD_MS = 1_500L
        const val WAIT_MS = 8_000L
    }
}
