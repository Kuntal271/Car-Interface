package dev.kuntal.cockpit.voice.android

import android.os.SystemClock
import dev.kuntal.cockpit.voice.core.CockpitAct
import dev.kuntal.cockpit.voice.core.Effect
import dev.kuntal.cockpit.voice.core.FuelReplies
import dev.kuntal.cockpit.voice.core.Replies
import dev.kuntal.cockpit.voice.core.UndoPhrases

/**
 * The fill-up Meg just logged, for [WINDOW_MS]: "undo that" or "nahi, galat" takes that one out again, by its id, and nothing else. Later
 * the words mean nothing to her, and "delete the last fill-up" asks first as ever.
 */
class FuelUndo(private val now: () -> Long = SystemClock::elapsedRealtime) {
    private var fill: Pair<Long, Long>? = null

    /** Logs [e] and remembers it; null when it was kept, else why not. */
    fun log(h: MegHost, e: Effect.LogFuel, r: Replies): String? {
        if (!h.clockSet()) return r.clockNotSet()
        val why = FuelReplies(r.lang).after(h.logFuel(e.litres, e.rupees, e.odoKm, e.jumpOk), e.odoKm, r)
        fill = if (why == null) h.lastRecord?.invoke(true)?.let { it to now() } else null
        return why
    }

    /** The fill to take out, when [text] asks for it in time; asked for once. */
    fun asked(text: String): Effect? {
        val (id, at) = fill ?: return null
        if (now() - at > WINDOW_MS || !UndoPhrases.said(text)) return null
        fill = null
        return Effect.Cockpit(CockpitAct.DeleteRecord(fill = true, id = id))
    }

    companion object { const val WINDOW_MS = 30_000L }
}
