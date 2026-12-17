package dev.kuntal.cockpit.data

import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.LocalGrammar
import dev.kuntal.cockpit.voice.core.MediaAsk
import dev.kuntal.cockpit.voice.core.MegCommand
import dev.kuntal.cockpit.voice.core.Outcome
import dev.kuntal.cockpit.voice.core.PlanContext
import dev.kuntal.cockpit.voice.core.Planner
import dev.kuntal.cockpit.voice.core.PlayerStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * "What's playing" end to end without Android: the driver's words as speech recognition hands them over -> the local grammar ->
 * the planner -> her reply, with the facts built from a media source in each state the phone can be in (data/MediaFacts.kt).
 * Whatever she says must be what the player has; without a player she says why and never names a song.
 */
class MediaFactsTest {
    /** A player as the session source would show it, with the source's own flags. */
    private class Src(s: MediaState?, val noAccess: Boolean = false, val noListener: Boolean = false) : MediaSource {
        override val state: StateFlow<MediaState?> = MutableStateFlow(s)
        override val accessNeeded: StateFlow<Boolean> = MutableStateFlow(noAccess)
        override val sessionsUnavailable: Boolean get() = noListener
        override fun play() = Unit; override fun pause() = Unit; override fun next() = Unit; override fun prev() = Unit
        override fun seekTo(sec: Int) = Unit; override fun select(index: Int) = Unit; override fun setShuffle(on: Boolean) = Unit
        override fun cycleRepeat() = Unit; override fun setKind(kind: MediaKind) = Unit
    }

    private val kesariya = Track("Kesariya", "Pritam, Arijit Singh", "Brahmastra", 268)
    private val raabta = Track("Raabta", "Arijit Singh", "", 0)

    /** YouTube Music with its queue: Kesariya playing at 1:14, Raabta next. */
    private fun ytm(playing: Boolean = true, queue: Boolean = true, pos: Int = 74) = MediaState(
        MediaKind.Streaming, queue = if (queue) listOf(Track("Tum Hi Ho", "Arijit Singh", "", 0), kesariya, raabta) else listOf(kesariya),
        index = if (queue) 1 else 0, positionSec = pos, playing = playing, app = "YouTube Music", pkg = "com.google.android.apps.youtube.music",
    )

    private fun ask(text: String, m: MediaSource?): String {
        val p = LocalGrammar.parse(text) ?: error("not understood: $text")
        val out = Planner.plan(p.command, PlanContext(p.lang, playing = { MediaFacts.of(m) }))
        return (out as Outcome.Say).says
    }

    @Test fun `what's playing, which app, who sings, how much is left and what's next, in English`() {
        val m = Src(ytm())
        assertEquals("Kesariya by Pritam, Arijit Singh, on YouTube Music.", ask("what's playing", m))
        assertEquals("It's playing on YouTube Music.", ask("Hey Meg, which app is this?", m))
        assertEquals("That's Pritam, Arijit Singh.", ask("who sings this", m))
        assertEquals("3 minutes 14 seconds left.", ask("how much of this song is left", m))
        assertEquals("Next is Raabta by Arijit Singh.", ask("what's next", m))
    }

    @Test fun `the same in Hinglish, with fillers`() {
        val m = Src(ytm())
        assertEquals("Kesariya, Pritam, Arijit Singh, YouTube Music pe.", ask("ye kaunsa gaana hai", m))
        assertEquals("YouTube Music pe chal raha hai.", ask("kis app se chal raha hai", m))
        assertEquals("3 minute 14 second baaki hai.", ask("gaana kitna baaki hai", m))
        assertEquals("Agla gaana Raabta, Arijit Singh hai.", ask("agla gaana kaunsa hai", m))
        assertEquals("Yeh Pritam, Arijit Singh ka hai.", ask("singer kaun hai", m))
    }

    @Test fun `paused is said, and a player that shares no queue is not given a made-up next song`() {
        val m = Src(ytm(playing = false, queue = false))
        assertEquals("Kesariya by Pritam, Arijit Singh, on YouTube Music, paused.", ask("what's playing", m))
        assertEquals("YouTube Music doesn't share what's next.", ask("what's next", m))
    }

    @Test fun `a live stream has no time left`() {
        val m = Src(MediaState(MediaKind.Radio, queue = listOf(Track("Radio Mirchi 98.3", "Live", "", 0)), playing = true, app = "Radio Mirchi"))
        assertEquals("It's a live stream, so there's no end to it.", ask("how much of this song is left", m))
    }

    @Test fun `an ad is called an ad, not a song`() {
        val m = Src(ytm().copy(ad = true, queue = listOf(Track("Advertisement", "", "", 15)), index = 0))
        assertEquals("An ad, on YouTube Music.", ask("what's playing", m))
    }

    @Test fun `no player, no access, a build without the listener - she says why, plainly, and names no song`() {
        assertEquals("Nothing is playing right now.", ask("what's playing", Src(null)))
        assertEquals("Nothing is playing right now.", ask("what's next", null))
        val noAccess = ask("what's playing", Src(null, noAccess = true))
        assertTrue(noAccess, noAccess.contains("notification access"))
        assertEquals("This version of Cockpit can't see what other apps play.", ask("who sings this", Src(null, noListener = true)))
        assertEquals("Abhi kuch nahi chal raha.", ask("kya baj raha hai", Src(null)))
    }

    @Test fun `the demo player is called the demo, so she never passes it off as the driver's music`() {
        val m = MockMediaSource(DemoLibrary.state(playing = true, positionSec = 40))
        val reply = ask("what's playing", m)
        assertEquals("Midnight City by M83, on the demo player.", reply)
        assertEquals(PlayerStatus.Demo, MediaFacts.of(m).status)
    }

    @Test fun `her chat model gets the whole picture in one line, or why there is none`() {
        assertEquals(
            "Kesariya by Pritam, Arijit Singh on YouTube Music, 1:14 of 4:28; next: Raabta by Arijit Singh",
            MediaFacts.of(Src(ytm())).line(),
        )
        assertEquals("Kesariya by Pritam, Arijit Singh on YouTube Music, 1:14 of 4:28, paused", MediaFacts.of(Src(ytm(false, false))).line())
        assertTrue(MediaFacts.of(Src(null, noAccess = true)).line().startsWith("unknown"))
        assertEquals("nothing: no player has a track", MediaFacts.of(null).line())
    }

    @Test fun `hostile player text never breaks a reply`() {
        val weird = MediaState(queue = listOf(Track("", "", "", -5)), playing = true)
        assertFalse(MediaFacts.of(Src(weird)).hasTrack)
        assertEquals("Nothing is playing right now.", ask("what's playing", Src(weird)))
        val past = Src(ytm(pos = 9_999))
        assertEquals("0 seconds left.", ask("how much of this song is left", past))
    }

    @Test fun `the questions are her own commands, never sent by the chat model as an act`() {
        for (a in MediaAsk.entries) assertEquals(null, dev.kuntal.cockpit.voice.core.ActForms.of(MegCommand.MediaQuery(a)))
        assertEquals(Lang.Hinglish, LocalGrammar.parse("ye kaunsa gaana hai")!!.lang)
    }
}
