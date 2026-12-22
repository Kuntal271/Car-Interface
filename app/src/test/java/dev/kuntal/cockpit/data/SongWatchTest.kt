package dev.kuntal.cockpit.data

import dev.kuntal.cockpit.data.SongWatch.Step
import org.junit.Assert.assertEquals
import org.junit.Test

/** When Cockpit comes back over YouTube Music: once the song it was asked for really plays. */
class SongWatchTest {
    /** Four looks a second; [sound] by the time. The first step that is not Wait, and when. */
    private fun run(before: Boolean, sound: (Long) -> Boolean): Pair<Step, Long> {
        val w = SongWatch(before)
        var t = 0L
        while (true) { t += 250; val s = w.at(t, sound(t)); if (s != Step.Wait) return s to t }
    }

    @Test fun itComesBackASecondAfterTheSongStarts() = assertEquals(Step.ComeBack to 3_500L, run(before = false) { it >= 2_500 })

    @Test fun aClickOrANotificationIsNotTheSong() =
        assertEquals(Step.ComeBack to 5_000L, run(before = false) { it in 500L..1_000L || it >= 4_000 })

    /** The old song goes on until the new one is found: hearing it says nothing, so the app gets its time to change over. */
    @Test fun withMusicAlreadyPlayingTheAppGetsTimeToChangeOver() = assertEquals(Step.ComeBack to 5_000L, run(before = true) { true })

    @Test fun aSlowChangeOverIsWaitedFor() = assertEquals(Step.ComeBack to 9_000L, run(before = true) { it < 3_000 || it >= 9_000 })

    /** No internet, or a sign-in page: YouTube Music stays in front, where the driver sees why nothing plays. */
    @Test fun ifNothingPlaysItGivesUp() = assertEquals(Step.GiveUp to 20_000L, run(before = false) { false })
}
