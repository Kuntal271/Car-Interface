package dev.kuntal.cockpit.ui.screens

import androidx.compose.runtime.mutableStateOf
import dev.kuntal.cockpit.data.MediaKind
import dev.kuntal.cockpit.data.MediaSource
import dev.kuntal.cockpit.data.MediaState
import dev.kuntal.cockpit.data.Track
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The song bar on Media and on Maps & music ([SeekBar]): a drag is one seek, the knob stays put meanwhile, a stream takes none. */
@OptIn(ExperimentalCoroutinesApi::class)
class SeekBarTest {
    private class Player(s: MediaState) : MediaSource {
        val seeks = mutableListOf<Int>()
        override val state: StateFlow<MediaState?> = MutableStateFlow(s)
        override fun play() = Unit; override fun pause() = Unit; override fun next() = Unit; override fun prev() = Unit
        override fun seekTo(sec: Int) { seeks += sec }
        override fun select(index: Int) = Unit; override fun setShuffle(on: Boolean) = Unit; override fun cycleRepeat() = Unit
        override fun setKind(kind: MediaKind) = Unit
    }

    private fun song(len: Int = 200) = MediaState(MediaKind.Streaming, queue = listOf(Track("Kesariya", "Arijit Singh", "", len)), positionSec = 20, playing = true)

    @Test fun `a drag of twenty moves sends one seek, to where the finger rested`() = runTest {
        val st = mutableStateOf<MediaState?>(song())
        val p = Player(st.value!!)
        val bar = SeekBar(st, p, backgroundScope)
        for (i in 1..20) { bar.onFrac(i / 40f); advanceTimeBy(16); runCurrent() }
        assertEquals("the knob shows the finger while the seek is on its way", 0.5f, bar.frac(), 0.001f)
        assertTrue(p.seeks.isEmpty())
        advanceTimeBy(SeekBar.SETTLE_MS + 1); runCurrent()
        assertEquals(listOf(100), p.seeks)
        advanceTimeBy(SeekBar.SHOW_MS + 1); runCurrent()
        assertNull("then the bar follows the player again", bar.dragged.value)
    }

    @Test fun `a live stream takes no seek and the knob does not move`() = runTest {
        val st = mutableStateOf<MediaState?>(song(len = 0))
        val p = Player(st.value!!)
        val bar = SeekBar(st, p, backgroundScope)
        bar.onFrac(0.7f); advanceTimeBy(1_000); runCurrent()
        assertTrue(p.seeks.isEmpty())
        assertNull(bar.dragged.value)
    }

    @Test fun `a track change during the wait sends nothing sized for the old track`() = runTest {
        val st = mutableStateOf<MediaState?>(song(len = 200))
        val p = Player(st.value!!)
        val bar = SeekBar(st, p, backgroundScope)
        bar.onFrac(0.5f)
        st.value = song(len = 60)                        // the next song started
        bar.reset()                                       // what the screen does on a track change
        advanceTimeBy(1_000); runCurrent()
        assertTrue(p.seeks.isEmpty())
        assertNull(bar.dragged.value)
    }
}
