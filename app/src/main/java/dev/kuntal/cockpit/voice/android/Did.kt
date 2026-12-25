package dev.kuntal.cockpit.voice.android

import android.content.Context
import dev.kuntal.cockpit.voice.core.Effect
import dev.kuntal.cockpit.voice.core.Replies
import dev.kuntal.cockpit.voice.core.TaskSpecs

/**
 * What came of one effect (night M6). "Night colours on." and "YouTube Music didn't open" were both just a line, so what had worked
 * was handled as the problem: it hid the rest of the request, and her chat was told it had gone wrong.
 */
sealed interface Did {
    /** Done, and the planned reply says so. */
    data object Done : Did
    /** Done, and only the effect knows what to say of it ("Night colours on."); the planned reply has no words for it. */
    data class Saying(val says: String) : Did
    /** Done as far as it goes, and the planned reply would be wrong: the driver has a tap to make, or something to wait for. */
    data class Instead(val says: String) : Did
    /** Not done, and why. */
    data class Failed(val says: String) : Did

    companion object {
        /** From an effect whose only line is why it could not be done. */
        fun orWhy(why: String?): Did = if (why == null) Done else Failed(why)
    }
}

/** The line of it, however it went; null when the planned reply says it all. */
val Did.line: String? get() = when (this) {
    Did.Done -> null
    is Did.Saying -> says
    is Did.Instead -> says
    is Did.Failed -> says
}

/** All the effects of one request, carried out: what is said about them. */
class Carried(private val results: List<Pair<Effect, Did>>) {
    /** What worked and has its own words. */
    val also: String = results.mapNotNull { (it.second as? Did.Saying)?.says }.joinToString(" ")
    val failed: String? = results.firstNotNullOfOrNull { (it.second as? Did.Failed)?.says }
    /** Said in place of the planned reply though nothing failed ("Tap Call"). */
    val instead: String? = results.firstNotNullOfOrNull { (it.second as? Did.Instead)?.says }
    /** A call was really handed over, so it can be watched for. */
    val calling: Boolean = results.any { (e, did) -> e is Effect.Call && did == Did.Done }
    /** Everything went as planned, as far as is known now. */
    val clean: Boolean get() = failed == null && instead == null
    /** In place of the planned reply; null when that is true. */
    val problem: String? get() = listOfNotNull(instead, failed).joinToString(" ").ifEmpty { null }
}

/** [this], then [more]: two sentences of one reply, either of which may be empty. */
internal fun String.then(more: String): String = listOf(this, more).filter { it.isNotBlank() }.joinToString(" ")

/** Carries out [all], each one even after another failed; those in [kept] were already, off the main thread ([keep]). */
internal fun MegEffects.carry(all: List<Effect>, r: Replies, kept: Map<Effect, Did>) = Carried(all.map { it to (kept[it] ?: act(it, r)) })

/** Carries out one effect; the line it has, whether it worked or not (null: the planned reply stands). */
internal fun MegEffects.run(e: Effect, r: Replies): String? = act(e, r).line

/**
 * What came of a hand-off to [app]: when it went through ([done] runs then), else why not. [tap]: what she says when it still needs a
 * tap; without one, a tap counts as done.
 */
internal fun handed(h: Handoff, app: String, r: Replies, tap: String? = null, done: () -> Unit = {}): Did = when (h) {
    Handoff.Done -> { done(); Did.Done }
    Handoff.NeedsTap -> if (tap != null) Did.Instead(tap) else { done(); Did.Done }
    Handoff.NoApp -> Did.Failed(r.failed(app))
    Handoff.Blocked -> Did.Failed(r.blocked(app))
    Handoff.NoPhone -> Did.Failed(r.noPhone())
}

/** The line of [handed], for a call from Home's tiles: null when it went through. */
internal fun said(h: Handoff, app: String, r: Replies, tap: String? = null): String? = handed(h, app, r, tap).line

/** What she says of a call handed to the phone; null when it was placed. An emergency number with no dialer: dial it on the phone. */
private fun called(ctx: Context, number: String, h: Handoff, r: Replies): Did =
    if (h != Handoff.NeedsTap && emergency(ctx, TaskSpecs.tel(number))) Did.Failed(r.dialYourself(number)) else handed(h, "the phone", r, tap = r.dialerReady())

/**
 * Without the call permission, Cockpit in front asks for it over itself and rings [number] once allowed ([CallDesk.ask]): the dialer it
 * used to open covered the screen and wanted a tap for every call. Null: nothing to ask, it is placed or refused as before.
 */
private fun askedToCall(ctx: Context, host: MegHost?, number: String, r: Replies): Did? {
    val allowed = ctx.checkSelfPermission(android.Manifest.permission.CALL_PHONE) == android.content.pm.PackageManager.PERMISSION_GRANTED
    if (allowed || host?.inFront != true || emergency(ctx, TaskSpecs.tel(number))) return null
    return if (CallDesk.ask?.invoke(number) == true) Did.Instead(r.callAsked()) else null
}

/**
 * [number] rung for her, or Android's question for it first. Asked for while Google Maps guides in front, the phone's call screen must
 * not stay over the next turn ([MapUnderCall]). Only its own notification counts: a route handed to it may be long over, unseen, and
 * Google Maps would then open over End and Mute for nothing.
 */
internal fun TaskLauncher.ring(ctx: Context, host: MegHost?, number: String, r: Replies): Did {
    val did = askedToCall(ctx, host, number, r) ?: called(ctx, number, call(TaskSpecs.tel(number)), r)
    val overMaps = host?.inFront != true && googleGuides(host)
    if (did == Did.Done && overMaps) CallDesk.map.asked()
    return did
}
