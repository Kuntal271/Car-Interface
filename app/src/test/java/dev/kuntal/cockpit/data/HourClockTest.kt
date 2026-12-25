package dev.kuntal.cockpit.data

import androidx.compose.runtime.mutableStateOf
import dev.kuntal.cockpit.ui.screens.SeekBar
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.MediaAsk
import dev.kuntal.cockpit.voice.core.MediaReplies
import dev.kuntal.cockpit.voice.core.PlayerStatus
import dev.kuntal.cockpit.voice.core.PlayingFacts
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

/** Night M18: one hour-aware clock on Home, Media, the split and in Meg's words, and the time follows the finger on the bar. */
@OptIn(ExperimentalCoroutinesApi::class)
class HourClockTest {
    @Test fun `under an hour minutes, from an hour hours`() {
        assertEquals("59:59", MediaFmt.clock(3599))
        assertEquals("1:00:00", MediaFmt.clock(3600))
        assertEquals("3:05:05", MediaFmt.clock(11_105))
        assertEquals("\u22121:32:05", MediaFmt.remaining(5525))
        assertEquals("1:32:05", PlayingFacts.clock(5525))
    }

    @Test fun `Meg says an hour and minutes, not ninety-one minutes`() {
        val f = PlayingFacts(PlayerStatus.Known, title = "Episode 214", playing = true, positionSec = 60, durationSec = 60 + 5465)
        assertEquals("1 hour 31 minutes left.", MediaReplies(Lang.En).answer(MediaAsk.Left, f))
        assertEquals("2 minutes 5 seconds left.", MediaReplies(Lang.En).answer(MediaAsk.Left, f.copy(durationSec = 185)))
    }

    private class Player(s: MediaState) : MediaSource {
        override val state: StateFlow<MediaState?> = MutableStateFlow(s)
        override fun play() = Unit; override fun pause() = Unit; override fun next() = Unit; override fun prev() = Unit
        override fun seekTo(sec: Int) = Unit; override fun select(index: Int) = Unit; override fun setShuffle(on: Boolean) = Unit
        override fun cycleRepeat() = Unit; override fun setKind(kind: MediaKind) = Unit
    }

    @Test fun `while a finger drags the knob the time shows where it is`() = runTest {
        val s = MediaState(MediaKind.Streaming, queue = listOf(Track("Kesariya", "Arijit Singh", "", 200)), positionSec = 20, playing = true)
        val st = mutableStateOf<MediaState?>(s)
        val bar = SeekBar(st, Player(s), backgroundScope)
        assertEquals(20, bar.sec())
        bar.onFrac(0.5f)
        assertEquals(100, bar.sec())
    }
}
