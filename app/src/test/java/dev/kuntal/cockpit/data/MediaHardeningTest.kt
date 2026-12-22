package dev.kuntal.cockpit.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The media team's breaks of the pure media code: hostile text from other apps, play intent timing, cover sizes, queue windows. */
class MediaHardeningTest {
    private fun snap(title: String?, artist: String = "A", durationMs: Long = 200_000, positionMs: Long = 0, error: String? = null) =
        SessionSnapshot("com.google.android.apps.youtube.music", title, artist, "", durationMs, positionMs, true, error = error, app = "YouTube Music")

    @Test fun `a title from another app is one clean bounded line`() {
        val s = SessionMapping.toState(snap("Line one\nline two‮ reversed " + "x".repeat(10_000)))!!
        val t = s.track!!.title
        assertFalse('\n' in t); assertFalse('‮' in t)
        assertTrue(t.length <= LibraryMapper.MAX_TITLE)
        assertTrue(t.startsWith("Line one line two reversed"))
    }

    @Test fun `joiners survive cleaning, so Devanagari half forms and emoji sequences stay whole`() {
        val ksha = "क्‍ष"                         // क्‍ष with a zero-width joiner
        val family = "👨‍👩‍👧"
        assertEquals(ksha, LibraryMapper.clean(ksha))
        assertEquals(family, LibraryMapper.clean(family))
        assertEquals("हिंदी", SessionMapping.toState(snap("हिंदी"))!!.track!!.title)
    }

    @Test fun `the length cut never leaves half an emoji`() {
        val c = LibraryMapper.clean("a".repeat(LibraryMapper.MAX_TITLE - 1) + "😀")
        assertFalse(Character.isHighSurrogate(c.last()))
        assertEquals(LibraryMapper.MAX_TITLE - 1, c.length)
    }

    @Test fun `a blank or control-only title is no player`() {
        assertNull(SessionMapping.toState(snap("\u0000\u0007 \n")))
        assertNull(SessionMapping.toState(snap("")))
    }

    @Test fun `a stream without a length cannot show a wall-clock position`() {
        val s = SessionMapping.toState(snap("Live", durationMs = 0, positionMs = 1_700_000_000_000))!!
        assertEquals(SessionMapping.MAX_DURATION_SEC, s.positionSec)
        assertFalse(s.canSeek)
    }

    @Test fun `an error is shown in the player's words, or a plain sentence when it gave none`() {
        assertEquals("No connection", SessionMapping.toState(snap("T", error = "No connection"))!!.error)
        assertEquals("The player stopped on an error", SessionMapping.toState(snap("T", error = ""))!!.error)
        assertNull(SessionMapping.toState(snap("T"))!!.error)
    }

    @Test fun `the source is named by the player app, the demo as demo, else by kind`() {
        assertEquals("YouTube Music", SessionMapping.toState(snap("T"))!!.source)
        assertEquals("YouTube Music", SessionMapping.toState(snap("T"))!!.nowPlaying!!.source)
        assertEquals("Demo audio", DemoLibrary.state().source)
        assertEquals("Streaming", MediaState(MediaKind.Streaming, queue = listOf(Track("T", "", "", 1))).source)
    }

    @Test fun `play intent holds only until the player answers or the hold ends`() {
        assertTrue(PlayIntent.shown(reported = false, want = true, askedAtMs = 1_000, nowMs = 1_500))
        assertFalse(PlayIntent.shown(reported = false, want = true, askedAtMs = 1_000, nowMs = 1_000 + PlayIntent.HOLD_MS + 1))
        assertFalse("a clock that went backwards does not hold forever", PlayIntent.shown(false, true, 5_000, 1_000))
        assertNull(PlayIntent.after(reported = true, want = true))
        assertEquals(false, PlayIntent.after(reported = true, want = false))
        assertNull(PlayIntent.after(reported = true, want = null))
    }

    @Test fun `covers are scaled to fit and keep their shape, absurd sizes give nothing`() {
        assertEquals(384 to 384, Artwork.fit(4096, 4096))
        assertEquals(384 to 216, Artwork.fit(1920, 1080))
        assertEquals(1 to 384, Artwork.fit(1, 100_000))
        assertEquals(100 to 50, Artwork.fit(100, 50))
        assertEquals(0 to 0, Artwork.fit(0, 50))
        assertEquals(0 to 0, Artwork.fit(-5, Int.MAX_VALUE))
        assertEquals(384 to 384, Artwork.fit(Int.MAX_VALUE, Int.MAX_VALUE))
    }

    @Test fun `the queue window shows the current row with a little history and is always in range`() {
        assertEquals(0, SessionMapping.windowStart(30, 25, 50))
        assertEquals(117, SessionMapping.windowStart(300, 120, 50))
        assertEquals(250, SessionMapping.windowStart(300, 299, 50))
        assertEquals(0, SessionMapping.windowStart(300, -1, 50))
        assertEquals(0, SessionMapping.windowStart(300, 1, 50))
    }

    @Test fun `radio save says why it cannot, an empty tile takes the station, and the state survives a round trip`() {
        val r = RadioState()
        assertEquals("Saved as P3", r.saveBlocked)                     // 93.5 is preset 3
        val moved = r.tune(1)
        assertNull(moved.saveBlocked)
        val tile = moved.saveAt(10)
        assertEquals(936, tile.presets[10]); assertEquals(10, tile.presetIndex)
        assertEquals("a frequency is saved once", 1, tile.saveAt(11).presets.count { it == 936 })
        val full = RadioState(presets = List(12) { 900 + it })
        assertEquals("Presets full", full.tune(-500).saveBlocked)
        assertEquals(tile, RadioState.fromInts(tile.toInts()))
        assertEquals(RadioState(), RadioState.fromInts(intArrayOf(1, 2)))
        assertEquals(RadioState().tenths, RadioState.fromInts(IntArray(13) { -7 }).tenths)
        assertTrue(RadioState.fromInts(IntArray(13) { 99_999 }).presets.all { it == null })
        assertEquals(tile, tile.saveAt(-1)); assertEquals(tile, tile.saveAt(99))
    }

    @Test fun `skip 30 seconds is a seek understood on the phone, not a question for the chat model`() {
        fun cmd(t: String) = dev.kuntal.cockpit.voice.core.LocalGrammar.parse(t)?.command
        val seek = { n: Int -> dev.kuntal.cockpit.voice.core.MegCommand.Control(dev.kuntal.cockpit.voice.core.MediaCtl.SeekBy(n)) }
        assertEquals(seek(30), cmd("skip 30 seconds"))
        assertEquals(seek(30), cmd("Hey Meg, skip thirty seconds"))
        assertEquals(seek(120), cmd("skip 2 minutes"))
        assertEquals("skip alone is still the next song",
            dev.kuntal.cockpit.voice.core.MegCommand.Media(dev.kuntal.cockpit.voice.core.MediaOp.Next), cmd("skip"))
    }

    @Test fun `YouTube Music's like toggle - Like likes, Undo like takes it off, a dislike is never either`() {
        val notLiked = listOf("thumbs_up_action" to "Like", "thumbs_down_action" to "Dislike")
        val liked = listOf("thumbs_up_action" to "Undo like", "thumbs_down_action" to "Dislike")
        assertEquals("thumbs_up_action", PlayerActions.likeAction(notLiked, up = true))
        assertNull(PlayerActions.unlikeAction(notLiked))
        assertNull("liked already: a like would press Undo", PlayerActions.likeAction(liked, up = true))
        assertEquals("thumbs_up_action", PlayerActions.unlikeAction(liked))
        assertEquals("thumbs_down_action", PlayerActions.likeAction(liked, up = false))
        assertNull(PlayerActions.unlikeAction(listOf("thumbs_down_action" to "Undo dislike")))
    }
}
