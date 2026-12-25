package dev.kuntal.cockpit.source

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.view.KeyEvent
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.kuntal.cockpit.data.CockpitData
import dev.kuntal.cockpit.data.MediaFacts
import dev.kuntal.cockpit.data.MegMedia
import dev.kuntal.cockpit.data.MemoryTripStore
import dev.kuntal.cockpit.data.PlayerActions
import dev.kuntal.cockpit.data.RepeatMode
import dev.kuntal.cockpit.data.toggle
import dev.kuntal.cockpit.voice.core.LocalGrammar
import dev.kuntal.cockpit.voice.core.MegCommand
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowMediaSessionManager
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration

/**
 * The driver's everyday music, end to end as far as the JVM goes: Meg's words as speech recognition hands them over -> the local
 * grammar -> the cockpit's host ([MegMedia], what CockpitApp's MegHost calls) -> the real [SessionMediaSource] -> the player's
 * session (a real MediaController over a recording binder), from real device states. The rule under every test: Meg's "done"
 * (a true) only when the player got the control; a false sends nothing she could take credit for. docs/teams/media-daily.md.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [30], shadows = [ShadowGatedMediaSessionManager::class])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MediaDailyTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private val listener = ComponentName(ctx, MediaListener::class.java)
    private val notifications get() = shadowOf(ctx.getSystemService(NotificationManager::class.java))
    private val sessions get() = Shadow.extract<ShadowGatedMediaSessionManager>(ctx.getSystemService(MediaSessionManager::class.java))
    private val audio get() = shadowOf(ctx.getSystemService(AudioManager::class.java))
    private fun access(granted: Boolean) = notifications.setNotificationListenerAccessGranted(listener, granted)

    @Before fun clean() { ShadowMediaSessionManager.reset(); access(true); sounds(); audio.clearDispatchedMediaKeyEvents() }
    @After fun quiet() { sounds() }

    /** What is playing on the unit now, by audio usage (a player's music is USAGE_MEDIA; Meg's voice USAGE_ASSISTANT). */
    private fun sounds(vararg usage: Int) =
        audio.setActivePlaybackConfigurationsFor(usage.map { android.media.AudioAttributes.Builder().setUsage(it).build() })

    private fun ytm(meta: MediaMetadata? = YtmFixtures.song(), state: PlaybackState? = YtmFixtures.state()) =
        FakePlayer.of(ctx, YtmFixtures.YTM, meta, state)

    private fun TestScope.source(vararg players: FakePlayer): SessionMediaSource {
        players.forEach { sessions.addController(it.controller) }
        return SessionMediaSource(ctx, covers = kotlinx.coroutines.Dispatchers.Unconfined).also { s -> backgroundScope.launch { s.run() }; runCurrent() }
    }

    /** What the cockpit's MegHost does with a spoken sentence: true = she says it was done. */
    private fun say(text: String, m: SessionMediaSource): Boolean = when (val c = LocalGrammar.parse(text)?.command) {
        is MegCommand.Media -> MegMedia.media(m, c.op)
        is MegCommand.Control -> MegMedia.control(m, c.ctl)
        is MegCommand.PlayMusic -> MegMedia.playSearch(m, c.query, YtmFixtures.YTM)
        else -> error("\"$text\" is not a music command for the grammar: $c")
    }

    private fun keys() = audio.dispatchedMediaKeyEvents.filter { it.action == KeyEvent.ACTION_DOWN }.map { it.keyCode }

    // ---- YouTube Music playing, the cockpit in front or behind it ---------------------------------------------------------------

    @Test fun `pause, next song, previous, gaana band karo and agla gaana reach YouTube Music as spoken`() = runTest {
        val p = ytm()
        val m = source(p)
        assertTrue(say("pause", m)); assertTrue(say("next song", m)); assertTrue(say("previous song", m))
        assertTrue(say("gaana band karo", m)); assertTrue(say("agla gaana", m))
        // "previous" past the first 3 s: back to the start first, so the player goes to the song before instead of restarting this one
        assertEquals(listOf("pause", "next", "seekTo", "previous", "pause", "next"), p.transport)
        assertTrue("no media key when the session is there", keys().isEmpty())
    }

    @Test fun `hey Meg with filler words still pauses`() = runTest {
        val p = ytm()
        val m = source(p)
        assertTrue(say("Hey Meg, pause the music please", m))
        assertEquals(listOf("pause"), p.transport)
    }

    @Test fun `skip 30 seconds with the cockpit behind YouTube Music seeks from where the song really is`() = runTest {
        val p = ytm(state = YtmFixtures.state(posMs = 60_000))
        val m = source(p)                                  // nobody collects state: the app is behind YouTube Music
        ShadowSystemClock.advanceBy(Duration.ofSeconds(20))
        assertTrue(say("skip 30 seconds", m))
        val to = p.sent("seekTo").single().second.last() as Long
        assertTrue("seek from about 80 s, not the 60 s last published: $to", to in 108_000L..112_000L)
    }

    @Test fun `play Arijit Singh on YouTube Music goes to its session and nothing comes to the front`() = runTest {
        val p = ytm()
        val m = source(p)
        assertTrue(say("play Arijit Singh on YouTube Music", m))
        val q = p.sent("playFromSearch").single().second.filterIsInstance<String>().last()
        assertEquals("arijit singh", q.lowercase())
    }

    @Test fun `play some Arijit, said with a pause, still searches Arijit`() = runTest {
        val p = ytm()
        val m = source(p)
        assertTrue(say("play some arijit", m))
        assertEquals("arijit", p.sent("playFromSearch").single().second.filterIsInstance<String>().last().lowercase())
    }

    @Test fun `like this song uses YouTube Music's own thumbs up, and a song already liked is not un-liked`() = runTest {
        val p = ytm()
        val m = source(p)
        assertTrue(say("like this song", m))
        assertEquals("thumbs_up_action", p.sent("sendCustomAction").single().second.filterIsInstance<String>().first { it.contains("thumb") })
        // liked already: the toggle now reads "Undo like"; Meg must not press it (it would remove the like), the rating says it
        // as on a phone: the controller already reads the new state when its callback is told about it
        val liked = YtmFixtures.state(custom = YtmFixtures.thumbs(liked = true))
        shadowOf(p.controller).setPlaybackState(liked)
        callbackOf(p).onPlaybackStateChanged(liked)
        assertTrue(say("like this song", m))
        assertEquals(1, p.sent("sendCustomAction").size)
        assertEquals(1, p.sent("rate").size)
    }

    @Test fun `shuffle on and repeat this song are sent and shown`() = runTest {
        val p = ytm()
        val m = source(p)
        assertTrue(say("shuffle on", m))
        assertTrue(say("repeat this song", m))
        assertTrue(m.state.value!!.shuffle)
        assertEquals(RepeatMode.One, m.state.value!!.repeat)
        val actions = p.sent("sendCustomAction").map { it.second.filterIsInstance<String>().first { s -> s.startsWith("android.support") } }
        assertEquals(listOf(PlayerActions.SET_SHUFFLE, PlayerActions.SET_REPEAT), actions)
    }

    // ---- what the screen shows is what the player said -------------------------------------------------------------------------

    @Test fun `a real YouTube Music song shows its title, artist, length, cover and the app's own name`() = runTest {
        val m = source(ytm())
        val s = m.state.value!!
        assertEquals("Kesariya", s.track!!.title); assertEquals("Pritam, Arijit Singh", s.track!!.artist)
        assertEquals(268, s.track!!.durationSec)
        assertNotNull(s.art); assertEquals(YtmFixtures.YTM, s.pkg)
        assertTrue(s.playing); assertTrue(s.canSeek)
    }

    @Test fun `the cover arriving in a second update shows then, and the next song without one never shows the old one`() = runTest {
        val p = ytm(meta = YtmFixtures.song(art = null))
        val m = source(p)
        assertNull(m.state.value!!.art)
        callbackOf(p).onMetadataChanged(YtmFixtures.song())
        assertNotNull(m.state.value!!.art)
        callbackOf(p).onMetadataChanged(YtmFixtures.song(title = "Raabta", art = null))
        assertNull(m.state.value!!.art)
    }

    @Test fun `an ad is labelled, and skipping it is the player's choice, not a crash`() = runTest {
        val p = ytm(meta = YtmFixtures.ad(), state = YtmFixtures.state(actions = YtmFixtures.AD_ACTIONS, custom = emptyList()))
        val m = source(p)
        assertTrue(m.state.value!!.ad)
        assertFalse("no seeking an ad", m.state.value!!.canSeek)
        assertFalse("skip 30 seconds is refused, and Meg says so", say("skip 30 seconds", m))
        assertTrue(p.sent("seekTo").isEmpty())
        callbackOf(p).onMetadataChanged(YtmFixtures.ad(flagged = false))
        assertFalse("without the flag it is just a track called Advertisement", m.state.value!!.ad)
    }

    @Test fun `a live radio stream shows Live, cannot be sought, and never shows a minus-one position`() = runTest {
        val p = ytm(meta = YtmFixtures.live(), state = YtmFixtures.liveState())
        val m = source(p)
        val s = m.state.value!!
        assertEquals(0, s.track!!.durationSec); assertEquals(0, s.positionSec)
        assertFalse(s.canSeek)
        assertFalse(say("go back 10 seconds", m)); assertFalse(say("play from the beginning", m))
        assertTrue(p.sent("seekTo").isEmpty())
        assertTrue("pause still works on a stream", say("pause", m))
    }

    @Test fun `a music video without album or length plays and pauses like a song`() = runTest {
        val p = ytm(meta = YtmFixtures.video())
        val m = source(p)
        assertEquals("Tum Hi Ho (Official Video)", m.state.value!!.track!!.title)
        assertEquals("", m.state.value!!.track!!.album)
        assertTrue(say("pause", m))
    }

    @Test fun `signed out of YouTube Music, the screen says sign in, and play is not claimed as playing`() = runTest {
        val p = ytm(state = YtmFixtures.signedOut())
        val m = source(p)
        assertEquals("Sign in to YouTube Music", m.state.value!!.error)
        assertFalse(m.state.value!!.playing)
    }

    // ---- other players, two at once -----------------------------------------------------------------------------------------

    @Test fun `Spotify instead of YouTube Music, controls go to Spotify, and a YouTube Music search does not go to Spotify`() = runTest {
        val sp = FakePlayer.of(
            ctx, YtmFixtures.SPOTIFY, YtmFixtures.spotifySong(), YtmFixtures.state(actions = YtmFixtures.SPOTIFY_ACTIONS, custom = emptyList()),
            ratingType = android.media.Rating.RATING_NONE,
        )
        val m = source(sp)
        assertTrue(say("next song", m))
        assertEquals(listOf("next"), sp.transport)
        assertFalse("the search goes to YouTube Music's own screen instead", say("play Arijit Singh on YouTube Music", m))
        assertTrue(sp.sent("playFromSearch").isEmpty())
        assertFalse("Spotify offers no thumbs here", say("like this song", m))
    }

    @Test fun `YouTube Music paused and Spotify playing, the one playing is the one Meg pauses`() = runTest {
        val y = ytm(state = YtmFixtures.state(PlaybackState.STATE_PAUSED))
        val sp = FakePlayer.of(ctx, YtmFixtures.SPOTIFY, YtmFixtures.spotifySong(), YtmFixtures.state(actions = YtmFixtures.SPOTIFY_ACTIONS, custom = emptyList()))
        val m = source(y, sp)
        assertEquals("Raabta", m.state.value!!.track!!.title)
        assertTrue(say("pause", m))
        assertEquals(listOf("pause"), sp.transport); assertTrue(y.transport.isEmpty())
    }

    @Test fun `demo data on never hides the real YouTube Music`() = runTest {
        val m = source(ytm())
        assertTrue(CockpitData(demo = true, realTrips = MemoryTripStore(), realMedia = m).media === m)
    }

    // ---- no session: access not given, revoked mid-drive, a build without the listener, nothing at all ---------------------

    @Test fun `no session and nothing playing, pause and next are not claimed`() = runTest {
        val m = source()
        assertFalse(say("pause", m)); assertFalse(say("next song", m))
        assertTrue("no key sent for nobody", keys().isEmpty())
        assertFalse("seeking needs a session", say("skip 30 seconds", m))
    }

    @Test fun `access not given, music playing, pause and next go out as media keys to the app that plays`() = runTest {
        access(false)
        val m = source(ytm())
        assertTrue(m.needsAccess); assertNull(m.state.value)
        sounds(android.media.AudioAttributes.USAGE_MEDIA)
        assertTrue(say("pause", m)); assertTrue(say("next song", m))
        assertEquals(listOf(KeyEvent.KEYCODE_MEDIA_PAUSE, KeyEvent.KEYCODE_MEDIA_NEXT), keys())
    }

    @Test fun `Meg's own voice is not music, so a pause to nobody is still not claimed`() = runTest {
        access(false)
        val m = source()
        sounds(android.media.AudioAttributes.USAGE_ASSISTANT, android.media.AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        assertFalse(say("pause", m))
        assertTrue(keys().isEmpty())
    }

    @Test fun `access not given, nothing playing, play goes out as a media key, which resumes the app that played last`() = runTest {
        access(false)
        val m = source()
        assertTrue(say("play", m))
        assertEquals(listOf(KeyEvent.KEYCODE_MEDIA_PLAY), keys())
    }

    @Test fun `access revoked mid-drive, noticed at the next resume, then the keys take over`() = runTest {
        val p = ytm()
        val m = source(p)
        assertTrue(say("pause", m))
        access(false); m.onForeground(); runCurrent()
        assertTrue(m.needsAccess); assertNull("the old player is not shown any more", m.state.value)
        sounds(android.media.AudioAttributes.USAGE_MEDIA)
        assertTrue(say("next song", m))
        assertEquals(listOf("pause"), p.transport)
        assertEquals(listOf(KeyEvent.KEYCODE_MEDIA_NEXT), keys())
    }

    @Test fun `the phone demo without the listener asks for no access and works by keys`() = runTest {
        shadowOf(ctx.packageManager).removeService(listener)
        try {
            val m = source(ytm())
            assertTrue(m.sessionsUnavailable)
            assertFalse("no access card that could never be granted", m.needsAccess)
            assertNull(m.state.value)
            m.playPause()
            assertEquals(listOf(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE), keys())
        } finally { shadowOf(ctx.packageManager).addServiceIfNotPresent(listener) }
    }

    // ---- taps on the screen, the same chain --------------------------------------------------------------------------------

    @Test fun `a storm of play-pause taps ends where the taps say, each sent once`() = runTest {
        val p = ytm()
        val m = source(p)
        repeat(7) { m.toggle() }                          // the player never answers in between
        assertFalse("seven taps from playing: paused", m.state.value!!.playing)
        assertEquals(listOf("pause", "play", "pause", "play", "pause", "play", "pause"), p.transport)
    }

    @Test fun `a seek tap goes to the player clamped to the song`() = runTest {
        val p = ytm()
        val m = source(p)
        m.seekTo(10_000)
        assertEquals(268_000L, p.sent("seekTo").single().second.last())
    }

    // ---- "what's playing", "what's next", "which app", from the real session (docs/teams/media-daily.md 24-28) ---------------------

    private fun asked(text: String, m: SessionMediaSource): String {
        val p = LocalGrammar.parse(text) ?: error("not understood: $text")
        val out = dev.kuntal.cockpit.voice.core.Planner.plan(p.command, dev.kuntal.cockpit.voice.core.PlanContext(p.lang, playing = { MediaFacts.of(m) }))
        return (out as dev.kuntal.cockpit.voice.core.Outcome.Say).says
    }

    @Test fun `YouTube Music with its queue - what's playing, which app, what's next and how much is left`() = runTest {
        YtmFixtures.install(ctx, YtmFixtures.YTM, "YouTube Music")
        val p = ytm(state = YtmFixtures.state(posMs = 74_000, activeItem = 1))
        val m = source(p)
        callbackOf(p).onQueueChanged(YtmFixtures.ytmQueue().toMutableList())
        assertEquals("Kesariya by Pritam, Arijit Singh, on YouTube Music.", asked("what's playing", m))
        assertEquals("It's playing on YouTube Music.", asked("which app is this", m))
        assertEquals("Next is Raabta by Arijit Singh.", asked("umm what's next", m))
        assertEquals("Agla gaana Raabta, Arijit Singh hai.", asked("agla gaana kaunsa hai", m))
        assertEquals("3 minutes 14 seconds left.", asked("how much of this song is left", m))
    }

    @Test fun `Spotify without a queue is named, and what's next is not guessed`() = runTest {
        YtmFixtures.install(ctx, YtmFixtures.SPOTIFY, "Spotify")
        val sp = FakePlayer.of(
            ctx, YtmFixtures.SPOTIFY, YtmFixtures.spotifySong(), YtmFixtures.state(actions = YtmFixtures.SPOTIFY_ACTIONS, custom = emptyList()),
            ratingType = android.media.Rating.RATING_NONE,
        )
        val m = source(sp)
        assertEquals("Spotify pe chal raha hai.", asked("kis app se chal raha hai", m))
        assertEquals("It's playing on Spotify.", asked("which app is this", m))
        assertEquals("Spotify doesn't share what's next.", asked("what's next", m))
        assertEquals("That's Arijit Singh.", asked("who sings this", m))
    }

    @Test fun `Meg asking from her own thread, with the cockpit behind YouTube Music, gets the position as it is now`() = runTest {
        val p = ytm(state = YtmFixtures.state(posMs = 60_000))
        val m = source(p)
        ShadowSystemClock.advanceBy(Duration.ofSeconds(30))
        var facts: dev.kuntal.cockpit.voice.core.PlayingFacts? = null
        val t = Thread { facts = MediaFacts.of(m) }
        t.start(); t.join()
        assertEquals("Kesariya", facts!!.title)
        assertTrue("about 90 s, not the 60 s last published: ${facts!!.positionSec}", facts!!.positionSec in 88..92)
        assertEquals("her thread wrote nothing the screen reads", 60, m.state.value!!.positionSec)
    }

    @Test fun `no access, she says why and names no song`() = runTest {
        access(false)
        val m = source(ytm())
        assertTrue(asked("what's playing", m).contains("notification access"))
        assertTrue(MediaFacts.of(m).line().startsWith("unknown"))
    }

    @Test fun `nothing playing at all, in Hinglish`() = runTest {
        val m = source()
        assertEquals("Abhi kuch nahi chal raha.", asked("ye kaunsa gaana hai", m))
    }

    // ---- thumbs on screen (journeys 44-46) ----------------------------------------------------------------------------------

    @Test fun `the thumbs show what YouTube Music says, and the thumbs up tapped again takes the like off`() = runTest {
        val p = ytm()
        val m = source(p)
        assertTrue(m.state.value!!.canLike); assertFalse(m.state.value!!.liked)
        assertTrue(m.like(true))
        // YouTube Music answers: its toggle now reads "Undo like" (the controller first, then the callback, as on the phone)
        val liked = YtmFixtures.state(custom = YtmFixtures.thumbs(liked = true))
        shadowOf(p.controller).setPlaybackState(liked)
        callbackOf(p).onPlaybackStateChanged(liked)
        assertTrue("lit because the player says so", m.state.value!!.liked)
        assertTrue(m.unlike())
        val sent = p.sent("sendCustomAction").map { it.second.filterIsInstance<String>().first { s -> s.contains("thumb") } }
        assertEquals("one like, then the same toggle to undo it", listOf("thumbs_up_action", "thumbs_up_action"), sent)
    }

    @Test fun `a liked rating in the metadata lights the thumb too`() = runTest {
        val meta = android.media.MediaMetadata.Builder(YtmFixtures.song())
            .putRating(android.media.MediaMetadata.METADATA_KEY_USER_RATING, android.media.Rating.newThumbRating(true)).build()
        val m = source(ytm(meta = meta, state = YtmFixtures.state(custom = emptyList())))
        assertTrue(m.state.value!!.liked)
        assertTrue("YouTube Music takes thumb ratings", m.state.value!!.canLike)
    }

    @Test fun `Spotify without thumbs shows none`() = runTest {
        val sp = FakePlayer.of(
            ctx, YtmFixtures.SPOTIFY, YtmFixtures.spotifySong(), YtmFixtures.state(actions = YtmFixtures.SPOTIFY_ACTIONS, custom = emptyList()),
            ratingType = android.media.Rating.RATING_NONE,
        )
        val m = source(sp)
        assertFalse(m.state.value!!.canLike)
        assertFalse(m.unlike())
    }

    private fun callbackOf(p: FakePlayer) = shadowOf(p.controller).callbacks.single()

}
