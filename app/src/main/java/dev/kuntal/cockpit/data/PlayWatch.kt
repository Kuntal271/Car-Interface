package dev.kuntal.cockpit.data

/**
 * "Play" said or pressed once (backlog 23): her "Playing." only once music is heard. Fed the time since play was sent and whether
 * any app's music sounds (media audio only, never her voice or a turn prompt), it answers what to do now:
 *  - [Step.Heard] as soon as music sounds: she says "Playing.".
 *  - [Step.Silent] after [LIMIT_MS] of silence: nothing started, so YouTube Music opens (it has the driver's music) or she says that
 *    nothing started. Opening it only after silence means two players never start at once: the key or the session's play started
 *    nothing, so there is nothing for YouTube Music to play over.
 *  - [Step.Wait] until then, and up to [LOADING_MS] while the player says it is on its way ("loading": it plays, nothing sounds yet).
 * Pure: the clock and the sound are given in.
 */
object PlayWatch {
    enum class Step { Wait, Heard, Silent }

    const val LIMIT_MS = 5_000L
    const val LOADING_MS = 10_000L
    const val TICK_MS = 250L

    fun at(elapsedMs: Long, sounding: Boolean, loading: Boolean = false): Step = when {
        sounding -> Step.Heard
        elapsedMs >= (if (loading) LOADING_MS else LIMIT_MS) -> Step.Silent
        else -> Step.Wait
    }
}
