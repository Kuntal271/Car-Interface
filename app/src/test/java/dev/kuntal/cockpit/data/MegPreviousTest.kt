package dev.kuntal.cockpit.data

import dev.kuntal.cockpit.voice.core.MediaOp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Assert.assertEquals
import org.junit.Test

/** Night M10: "previous song" by voice goes to the previous song, even past 3 s into this one, and never two songs back. */
class MegPreviousTest {
    private class Player(s: MediaState) : MediaSource {
        val sent = mutableListOf<String>()
        override val state: StateFlow<MediaState?> = MutableStateFlow(s)
        override fun play() = Unit; override fun pause() = Unit; override fun next() = Unit
        override fun prev() { sent += "previous" }
        override fun seekTo(sec: Int) { sent += "seekTo $sec" }
        override fun select(index: Int) = Unit; override fun setShuffle(on: Boolean) = Unit; override fun cycleRepeat() = Unit
        override fun setKind(kind: MediaKind) = Unit
    }

    private fun at(sec: Int, len: Int = 240, seekable: Boolean = true) =
        Player(MediaState(MediaKind.Streaming, queue = listOf(Track("Kesariya", "Arijit Singh", "", len)), positionSec = sec, playing = true, seekable = seekable))

    @Test fun `a minute in, the player is sent back to the start and then to the previous song`() {
        val p = at(60)
        MegMedia.media(p, MediaOp.Prev)
        assertEquals(listOf("seekTo 0", "previous"), p.sent)
    }

    @Test fun `in the first seconds, previous alone`() {
        val p = at(1)
        MegMedia.media(p, MediaOp.Prev)
        assertEquals(listOf("previous"), p.sent)
    }

    @Test fun `a live stream or a player without seeking gets previous alone`() {
        listOf(at(60, len = 0), at(60, seekable = false)).forEach { p ->
            MegMedia.media(p, MediaOp.Prev)
            assertEquals(listOf("previous"), p.sent)
        }
    }

    @Test fun `the demo player goes to the previous song, not the start of this one`() {
        val m = MockMediaSource(MediaState(MediaKind.Streaming, queue = listOf(Track("A", "", "", 200), Track("B", "", "", 200)), index = 1, positionSec = 60))
        MegMedia.media(m, MediaOp.Prev)
        assertEquals("A", m.state.value?.track?.title)
    }
}
