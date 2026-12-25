package dev.kuntal.cockpit.voice.android

import android.os.Handler
import dev.kuntal.cockpit.voice.core.Effect
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.MapMiss
import dev.kuntal.cockpit.voice.core.Outcome
import dev.kuntal.cockpit.voice.core.Planner
import dev.kuntal.cockpit.voice.core.Replies
import dev.kuntal.cockpit.voice.core.StopReplies
import dev.kuntal.cockpit.voice.core.TaskSpecs

/**
 * A route the cockpit's own map is looking up, and what she says about it. She used to say "Starting navigation to Airport" and
 * correct herself a moment later when the map, offline, could not look it up (team maps' finding). Now she waits for the map's
 * answer, which comes once there is a route: a short holding line past [HOLD_MS], and with no answer by [WAIT_MS] she says she is
 * still looking it up and tells the answer when it comes. When the map did not take it, Google Maps does, and she says what really
 * happened ([says]). Main thread.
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
        fun later(says: String, lang: Lang)
        /** The driver's language, for a place no turn waits for any more. */
        val driverLang: Lang
    }

    /** The turn's reply, held until the map answers about [place]. */
    class Pending(
        val t: Int, val place: String, val out: Outcome.Done, val heard: String, val lang: Lang, val talk: MegChat.Talk?,
        /** What else of the same request worked ("Night colours on."): said first, however the wait ends (night M6). */
        val also: String = "",
    )

    private var pending: Pending? = null
    /** The turn waits for the map's answer now. */
    val waiting: Boolean get() = pending != null

    fun await(p: Pending) {
        pending = p
        late = null
        dropped = null
        main.postDelayed({
            if (pending === p && p.t == turn.now) turn.holding(p.heard, Replies(p.lang).lookingUp(Planner.titleCase(p.place)), p.lang)
        }, HOLD_MS)
        main.postDelayed({ if (pending === p && p.t == turn.now) stillLooking(p) }, WAIT_MS)
    }

    /** A route still not there after [WAIT_MS]: she says so, truly, and tells the answer when it comes ([answered]). */
    private var late: Pending? = null

    private fun stillLooking(p: Pending) {
        cancel()
        late = p
        turn.missed(p.heard, p.also.then(Replies(p.lang).stillLookingUp(Planner.titleCase(p.place))), p.lang)
    }

    /**
     * A new turn begins while the map still looks: the look-up goes on without one, and she tells its answer when it comes ([late]).
     * Left pending, it was dropped without a word when the new turn closed ([abandon]).
     */
    fun letGo() { pending?.let { late = it }; cancel() }

    /** The answer to a place she is still looking up after her turn; false when [place] is not one. */
    private fun lateAnswer(place: String, found: Boolean, searched: Boolean): Boolean {
        val l = late?.takeIf { it.place == place } ?: return false
        late = null
        val r = Replies(l.lang)
        val says = if (found) stopSays(l) ?: effects.shown(place, r) ?: r.routeReady(Planner.titleCase(place)) else says(place, l.lang, searched)
        turn.later(says, l.lang)
        return true
    }

    /** The map's answer about [place]: found or not, and whether it searched at all (no position: nothing was looked up). */
    fun answered(place: String, found: Boolean, searched: Boolean) {
        if (place == dropped) { dropped = null; return }                // closed while looking: no Google Maps over what is in front
        if (lateAnswer(place, found, searched)) return
        val p = pending?.takeIf { it.t == turn.now && it.place == place }
        if (p == null) {
            if (!found) turn.driverLang.let { turn.later(says(place, it, searched), it) }
            return
        }
        cancel()
        // a stop on the way: what the map really did with it (team maps' stopNote), its name and minutes or the plain truth
        val shown = if (found) stopSays(p) ?: effects.shown(place, Replies(p.lang)) else null
        when {
            // talk = null: a chat-started turn would say the model's own words ("Taking you to the airport!") instead of the notice
            shown != null -> turn.found(Pending(p.t, p.place, p.out.copy(says = shown), p.heard, p.lang, talk = null, also = p.also))
            found -> turn.found(p)
            else -> turn.missed(p.heard, p.also.then(says(place, p.lang, searched)), p.lang)
        }
    }

    fun cancel() { pending = null; effects.lookingUp = null }

    /** For a trip with stops, the map's note about the last one asked for, in her words; null otherwise. */
    private fun stopSays(p: Pending): String? {
        if (p.out.nav?.stops.isNullOrEmpty()) return null
        return effects.hostNow?.navigator?.stopNote?.let { StopReplies(p.lang).say(it) }
    }

    /** A place whose look-up was closed ([abandon]); its answer, if one still comes, is dropped. */
    private var dropped: String? = null

    /**
     * The turn was closed (BACK, HOME, a tap) while the map looked the place up: the look-up ends, a route being guided does not
     * ([MegNavigator.abandon]), and a late answer neither starts a route nor hands the trip to Google Maps. After "still looking it
     * up", or once a new turn began ([letGo]), nothing is pending, so that answer still comes ([late]). [all]: the driver said "cancel",
     * which means that one too.
     */
    fun abandon(all: Boolean = false) {
        val p = pending ?: late.takeIf { all }
        if (p != null) { dropped = p.place; effects.hostNow?.navigator?.abandon() }
        if (all) late = null
        cancel()
    }

    /**
     * Google Maps takes the trip to [destination], and what she says is true: "I couldn't find" only after a real search, "Google
     * Maps is taking you" only when it really opened.
     */
    fun says(destination: String, lang: Lang, searched: Boolean = true): String {
        val r = Replies(lang)
        val google = Effect.OpenUrl(TaskSpecs.mapsDirections(destination), TaskSpecs.GOOGLE_MAPS, fallback = TaskSpecs.googleNavigation(destination))
        val failed = effects.run(google, r)
        // Google Maps has the trip: a route our own map still guides to somewhere else ends, or two would speak for two places. Not when
        // Maps could not be opened: the driver would be left with none.
        if (failed == null) effects.hostNow?.navigator?.takeIf { it.active == true }?.stop()
        val why = effects.hostNow?.navigator?.miss(destination)
            ?: when { !online() -> MapMiss.Offline; !searched -> MapMiss.NoPosition; else -> MapMiss.NotFound }
        return MapMiss.says(r, why, Planner.titleCase(destination), failed)
    }

    companion object {
        const val HOLD_MS = 1_500L
        const val WAIT_MS = 8_000L
    }
}

/** What the effects just carried out leave to wait for: a place the map looks up, a play, a song. */
internal class Awaited(val place: String?, val playing: Boolean, val song: SongAsked?)

/**
 * Taken once, right after the effects ran, whether the request ended in a reply or a question: a mark left behind made the next
 * command wait for this one's route or song. An earlier route's late answer is said after this reply ([MegTurnLife.lingerThenClose]),
 * not in its place; a new route or "stop navigation" among [done] ends it: "Starting navigation" after "Navigation stopped" is false.
 */
internal fun MegEffects.awaited(done: List<Effect>, life: MegTurnLife): Awaited = Awaited(lookingUp, startingMusic, songs.asked).also {
    lookingUp = null; startingMusic = false; songs.asked = null
    if (it.place != null || Effect.EndNavigation in done) life.mapNotice = null
}
