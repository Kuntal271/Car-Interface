package dev.kuntal.cockpit.data

/** What the phone is doing: nothing, ringing for the driver to answer, or a call going (dialling out counts). */
enum class CallPhase { None, Ringing, Active }

/** The call as Cockpit shows it. [number] is known only for a call Cockpit placed itself. */
data class CallLine(val phase: CallPhase, val number: String? = null)

/**
 * Keeps Cockpit on the screen through a phone call (the owner: "no blockers when I tap call"). Android hands every call to the phone's
 * own app, which opens its call screen over whatever is there. When Cockpit was in front as the call began, [at] says once the call is
 * up that Cockpit may come back over it ([Step.ComeBack]), and again if that screen rises a second time.
 *
 * Never while the phone only rings, or while it asks which SIM to use (no call is up yet): the driver needs that screen. After
 * [WINDOW_MS] nothing comes back by itself: whoever opens the call screen later wants to see it. Pure: the clock, the phone's state and
 * "is Cockpit in front" are given.
 */
class CallTrack {
    enum class Step {
        Nothing,
        /** The call is up now, and Cockpit was in front when it began: from here on it keeps its place. */
        Began,
        ComeBack,
    }

    var line: CallLine? = null
        private set

    private var phase = CallPhase.None
    private var frontAt: Long? = null
    private var placedAt: Long? = null
    private var placed: String? = null
    private var keeps = false
    private var activeAt = 0L
    private var triedAt: Long? = null
    private var tries = 0

    /** Something to follow closely: a call, or one just asked for. */
    val busy: Boolean get() = line != null || placedAt != null

    /** Cockpit asked the phone to ring [number]; [front]: from Cockpit's own screen. */
    fun placed(number: String, now: Long, front: Boolean) {
        placed = number
        placedAt = now
        if (front) frontAt = now
        keeps = front
    }

    fun at(now: Long, next: CallPhase, front: Boolean): Step {
        if (phase == CallPhase.None && next != CallPhase.None) {
            keeps = if (placedAt != null) keeps else front || recentlyInFront(now)
        }
        if (front) frontAt = now
        val began = next == CallPhase.Active && phase != CallPhase.Active
        phase = next
        if (began) { activeAt = now; triedAt = null; tries = 0 }
        if (next == CallPhase.None) { ended(now); return Step.Nothing }
        line = CallLine(next, placed)
        placedAt = null
        return when {
            began && keeps -> Step.Began
            comesBack(now, front) -> { triedAt = now; tries++; Step.ComeBack }
            else -> Step.Nothing
        }
    }

    private fun ended(now: Long) {
        if (line != null) { line = null; placed = null; keeps = false }
        placedAt?.let { if (now - it > NEVER_RANG_MS) { placedAt = null; placed = null; keeps = false } }
    }

    private fun recentlyInFront(now: Long) = frontAt?.let { now - it <= RECENT_MS } == true

    private fun comesBack(now: Long, front: Boolean): Boolean {
        val up = phase == CallPhase.Active && keeps && !front
        val settled = now - activeAt in SETTLE_MS..WINDOW_MS && triedAt.let { it == null || now - it >= AGAIN_MS }
        return up && settled && tries < MAX_TRIES
    }

    companion object {
        /** The phone's own screen has finished opening by then; sooner, it would open over Cockpit again. */
        const val SETTLE_MS = 500L
        const val AGAIN_MS = 1_500L
        const val WINDOW_MS = 10_000L
        const val MAX_TRIES = 4
        /** The state is looked at once a second while nothing goes on: the call screen may already be up at the first look. */
        const val RECENT_MS = 3_000L
        /** A call asked for that never came up (no network, the SIM question left unanswered). */
        const val NEVER_RANG_MS = 60_000L
    }
}
