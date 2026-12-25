package dev.kuntal.cockpit.data

import dev.kuntal.cockpit.data.PlayWatch.Step
import dev.kuntal.cockpit.voice.core.PlayerStatus
import dev.kuntal.cockpit.voice.core.PlayingFacts
import org.junit.Assert.assertEquals
import org.junit.Test

/** Night round, M3 and M16: a song is only said to play, or not to have started, on what is heard and seen. */
class SongCheckTest {
    private fun on(title: String, sec: Int, playing: Boolean = true, failed: Boolean = false) =
        PlayingFacts(PlayerStatus.Known, title, "X", playing = playing, positionSec = sec, failed = failed)

    private fun over(ms: Long, was: PlayingFacts?, now: PlayingFacts?) = SongCheck.overMusic(ms, "kesariya", was, now)

    @Test fun `from silence only sound is a song, and loading gets ten seconds`() {
        assertEquals(Step.Heard, SongCheck.fromSilence(300, true, null))
        assertEquals(Step.Silent, SongCheck.fromSilence(5_000, false, null))
        assertEquals(Step.Wait, SongCheck.fromSilence(9_000, false, on("Kesariya", 0)))
        assertEquals(Step.Silent, SongCheck.fromSilence(10_000, false, on("Kesariya", 0)))
    }

    @Test fun `over music the same track going on is no start`() {
        assertEquals(Step.Wait, over(7_000, on("Raabta", 60), on("Raabta", 67)))
        assertEquals(Step.Silent, over(8_000, on("Raabta", 60), on("Raabta", 68)))
    }

    @Test fun `a new track, one begun again and the one asked for are`() {
        assertEquals(Step.Heard, over(500, on("Raabta", 60), on("Kesariya", 0)))
        assertEquals(Step.Heard, over(500, on("Raabta", 60), on("Raabta", 0)))
        assertEquals(Step.Heard, over(500, on("Kesariya (From Brahmastra)", 60), on("Kesariya (From Brahmastra)", 61)))
    }

    @Test fun `an error is a song that did not start, a player nobody sees is not`() {
        assertEquals(Step.Silent, over(8_000, on("Raabta", 60), on("Kesariya", 0, playing = false, failed = true)))
        assertEquals(Step.Heard, over(8_000, null, null))
        assertEquals(Step.Heard, over(8_000, PlayingFacts(PlayerStatus.NoAccess), PlayingFacts(PlayerStatus.NoAccess)))
    }
}
