package dev.kuntal.cockpit.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionMappingTest {
    private val snap = SessionSnapshot("com.spotify.music", "Nightcall", "Kavinsky", "OutRun", durationMs = 258_000, positionMs = 61_400, playing = true)

    @Test fun aPlayingSessionBecomesARealNowPlaying() {
        val s = SessionMapping.toState(snap)!!
        assertFalse(s.demo); assertTrue(s.playing)
        assertEquals("Nightcall", s.track!!.title); assertEquals(258, s.track!!.durationSec); assertEquals(61, s.positionSec)
        assertEquals(MediaKind.Streaming, s.kind)
        val np = s.nowPlaying!!
        assertEquals("Streaming", np.source); assertEquals("Kavinsky", np.artist)
    }

    @Test fun noSessionOrNoTitleIsNothingToShow() {
        assertNull(SessionMapping.toState(null))
        assertNull(SessionMapping.toState(snap.copy(title = " ")))
    }

    @Test fun thePlayersQueueIsShownWithTheCurrentTrackInPlace() {
        val s = SessionMapping.toState(snap.copy(queue = listOf("A" to "x", "Nightcall" to "Kavinsky", "C" to "z"), activeQueueIndex = 1))!!
        assertEquals(listOf("A", "Nightcall", "C"), s.queue.map { it.title })
        assertEquals(1, s.index); assertEquals(258, s.track!!.durationSec)
    }

    @Test fun anInvalidQueueIndexFallsBackToTheCurrentTrackAlone() {
        val s = SessionMapping.toState(snap.copy(queue = listOf("A" to "x"), activeQueueIndex = 4))!!
        assertEquals(1, s.queue.size); assertEquals(0, s.index)
    }

    @Test fun positionIsClampedToTheTrackAndUnknownDurationIsAllowed() {
        assertEquals(258, SessionMapping.toState(snap.copy(positionMs = 999_000))!!.positionSec)
        assertEquals(0, SessionMapping.toState(snap.copy(positionMs = -5_000))!!.positionSec)
        val live = SessionMapping.toState(snap.copy(durationMs = 0, positionMs = 30_000))!!
        assertEquals(30, live.positionSec); assertEquals(0.0, live.progress, 0.0)
    }

    /** The position moves every second: the queue's rows are cleaned when they change, not each time. */
    @Test fun theQueuesRowsAreMadeOnceUntilTheyChange() {
        val whole = (0 until 120).map { "Song\n$it" to "Artist $it" }
        fun at(pos: Long, start: Int, q: List<Pair<String, String>> = whole) =
            SessionMapping.toState(snap.copy(positionMs = pos, queue = q.subList(start, start + 50), queueStart = start, activeQueueIndex = 3))!!
        val a = at(1_000, 10)
        val b = at(2_000, 10)
        assertEquals(1 to 2, a.positionSec to b.positionSec)
        assertTrue("the same rows", a.queue === b.queue)
        assertEquals("Song 10", b.queue[0].title)
        assertEquals("another window", "Song 11", at(2_000, 11).queue[0].title)
        assertEquals("another queue", "New", at(2_000, 10, whole.map { "New" to "x" }).queue[0].title)
        assertEquals("the current track in its place", "Nightcall", at(2_000, 10).queue[3].title)
    }

    @Test fun kindFromThePlayersPackage() {
        assertEquals(MediaKind.Bluetooth, SessionMapping.kindOf("com.android.bluetooth"))
        assertEquals(MediaKind.Radio, SessionMapping.kindOf("com.vendor.radio"))
        assertEquals(MediaKind.Usb, SessionMapping.kindOf("com.vendor.usbmusic"))
        assertEquals(MediaKind.Streaming, SessionMapping.kindOf("com.google.android.apps.youtube.music"))
    }

    @Test fun positionMovesOnOnlyWhilePlaying() {
        assertEquals(15_000, SessionMapping.positionNow(10_000, 1_000, 6_000, 1f, playing = true))
        assertEquals(20_000, SessionMapping.positionNow(10_000, 1_000, 6_000, 2f, playing = true))
        assertEquals(10_000, SessionMapping.positionNow(10_000, 1_000, 6_000, 1f, playing = false))
        assertEquals(10_000, SessionMapping.positionNow(10_000, 9_000, 6_000, 1f, playing = true))   // clock went backwards
    }

    @Test fun homeCardUsesTheRealSessionWhateverDemoSays() {
        val real = object : MediaSource {
            override val state = kotlinx.coroutines.flow.MutableStateFlow(SessionMapping.toState(snap))
            override fun play() = Unit; override fun pause() = Unit; override fun next() = Unit; override fun prev() = Unit
            override fun seekTo(sec: Int) = Unit; override fun select(index: Int) = Unit; override fun setShuffle(on: Boolean) = Unit
            override fun cycleRepeat() = Unit; override fun setKind(kind: MediaKind) = Unit
        }
        val d = CockpitData(demo = false, realTrips = MemoryTripStore(), realMedia = real)
        val home = HomeContent.live(HomeContent.EMPTY, d.media!!.state.value?.nowPlaying, null)
        assertEquals("Nightcall", home.media!!.title)
        // Demo data never hides a real player: the owner's YouTube Music wins; the demo player only stands in when there is none.
        assertTrue(CockpitData(demo = true, realTrips = MemoryTripStore(), realMedia = real).media === real)
        assertTrue(CockpitData(demo = true, realTrips = MemoryTripStore(), realMedia = null).media is MockMediaSource)
    }
}
