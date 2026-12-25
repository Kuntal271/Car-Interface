package dev.kuntal.cockpit.data

/**
 * "Music carries on" (round four): on the unit every drive starts a new process, and the song from last time was one more thing to
 * ask for. With the switch on (off by default), at the first start of a drive Cockpit sends one play to the app that played last,
 * when music was playing as the last drive ended (a driver's pause leaves it off) and within [WITHIN_MS]. It opens nothing.
 *
 * Never over a call or in reverse (it waits), never over something already playing, never after the driver touched a media
 * control, never twice in one start, and not after [START_WINDOW_MS] of driving. Meg's hello of the day goes first: it waits until
 * she has finished. Pure: the clock and the moment are given in; CarryOnWatch only looks.
 */
object CarryOn {
    /** The last drive's music counts only this long after it was last heard. */
    const val WITHIN_MS = 24 * 60 * 60 * 1000L
    /** It belongs to the start: after this much driving it is not sent at all. */
    const val START_WINDOW_MS = 180_000L
    /** After the play, this long for music to be heard; then it gives up, silently. */
    const val GIVE_UP_MS = 8_000L
    /** On its own it never plays above this share of the volume scale. */
    private const val MAX_SHARE = 0.6

    /** What was known as the last drive ended: whether music played, and when it was last heard (wall clock). */
    data class Last(val playing: Boolean, val atMs: Long)

    /** What may stop it now. [msSinceStart] is negative while the engine does not run. */
    data class Moment(
        val enabled: Boolean, val last: Last?, val nowMs: Long, val msSinceStart: Long, val fired: Boolean,
        val inCall: Boolean, val playing: Boolean, val reversing: Boolean, val touched: Boolean, val helloFirst: Boolean,
    )

    enum class Step { Wait, Play, Never }

    fun step(m: Moment): Step = when {
        !lastDriveHadMusic(m) || m.fired -> Step.Never
        m.touched || m.playing -> Step.Never                 // the driver has begun, or something plays: nothing to carry on
        m.msSinceStart < 0 -> Step.Wait
        m.msSinceStart > START_WINDOW_MS -> Step.Never
        m.inCall || m.reversing || m.helloFirst -> Step.Wait
        else -> Step.Play
    }

    private fun lastDriveHadMusic(m: Moment): Boolean {
        val l = m.last ?: return false
        return m.enabled && l.playing && m.nowMs - l.atMs in 0..WITHIN_MS
    }

    /** The level to play at: as it was, but never above 60 % of [max]. */
    fun volume(level: Int, max: Int): Int = minOf(level, (max * MAX_SHARE).toInt())

    /** After the play was sent: done once music is heard, or silently after [GIVE_UP_MS]; else keep looking. */
    fun after(sinceSentMs: Long, heard: Boolean): Boolean = heard || sinceSentMs >= GIVE_UP_MS
}
