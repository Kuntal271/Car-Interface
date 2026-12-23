package dev.kuntal.cockpit.data

import org.junit.Assert.assertEquals
import org.junit.Test

/** Backlog 23: "Playing." only once music is heard, within 5 s; else silence is called silence. */
class PlayWatchTest {
    @Test fun `music heard at any moment before the limit is heard`() {
        assertEquals(PlayWatch.Step.Heard, PlayWatch.at(0, sounding = true))
        assertEquals(PlayWatch.Step.Heard, PlayWatch.at(4_999, sounding = true))
    }

    @Test fun `silence waits, then after five seconds is silence`() {
        assertEquals(PlayWatch.Step.Wait, PlayWatch.at(0, sounding = false))
        assertEquals(PlayWatch.Step.Wait, PlayWatch.at(4_999, sounding = false))
        assertEquals(PlayWatch.Step.Silent, PlayWatch.at(5_000, sounding = false))
    }

    @Test fun `music that starts on the last tick still counts as heard`() {
        assertEquals(PlayWatch.Step.Heard, PlayWatch.at(5_000, sounding = true))
    }
}
