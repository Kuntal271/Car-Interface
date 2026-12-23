package dev.kuntal.cockpit.daily

import android.app.NotificationManager
import android.content.ComponentName
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import dev.kuntal.cockpit.monkey.MonkeyHarness
import dev.kuntal.cockpit.source.FakePlayer
import dev.kuntal.cockpit.source.MediaListener
import dev.kuntal.cockpit.source.ShadowGatedMediaSessionManager
import dev.kuntal.cockpit.source.YtmFixtures
import dev.kuntal.cockpit.voice.android.Meg
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowMediaSessionManager

/**
 * "What's playing?" end to end, through the real app and the real Meg: her words come in as text, the answer comes from a real
 * YouTube Music session (recorded shape, YtmFixtures) through the cockpit's own host (playingFacts), and is read off her caption.
 * Device-only: the same with the S24's own YouTube Music.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT, shadows = [ShadowGatedMediaSessionManager::class])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class DailyWhatsPlayingTest : DailyBase() {
    private val listener get() = ComponentName(app, MediaListener::class.java)
    private fun access(on: Boolean) = shadowOf(app.getSystemService(NotificationManager::class.java)).setNotificationListenerAccessGranted(listener, on)
    private fun plays(p: FakePlayer) = Shadow.extract<ShadowGatedMediaSessionManager>(app.getSystemService(MediaSessionManager::class.java)).addController(p.controller)
    private fun HomeDriver.say(words: String) { Meg.get(app).inject(words); settle() }
    private fun HomeDriver.heard(part: String) = waitFor { texts().any { part in it } }

    @Before fun fresh() { ShadowMediaSessionManager.reset() }
    @After fun quiet() = ShadowMediaSessionManager.reset()

    @Test fun whatsPlayingNamesTheSongTheArtistAndTheApp() {
        access(true)
        YtmFixtures.install(app, YtmFixtures.YTM, "YouTube Music")
        plays(FakePlayer.of(app, YtmFixtures.YTM, YtmFixtures.song(), YtmFixtures.state()))
        val d = drive()
        d.say("what's playing")
        assertTrue("${d.texts()}", d.heard("Kesariya by Pritam, Arijit Singh, on YouTube Music."))
    }

    @Test fun aPausedSongIsSaidToBePaused() {
        access(true)
        YtmFixtures.install(app, YtmFixtures.YTM, "YouTube Music")
        plays(FakePlayer.of(app, YtmFixtures.YTM, YtmFixtures.song(), YtmFixtures.state(PlaybackState.STATE_PAUSED)))
        val d = drive()
        d.say("ye kaunsa gaana hai")
        assertTrue("${d.texts()}", d.heard("Kesariya, Pritam, Arijit Singh, YouTube Music pe, ruka hua."))
    }

    @Test fun whichAppAndWhoSings() {
        access(true)
        YtmFixtures.install(app, YtmFixtures.SPOTIFY, "Spotify")
        plays(FakePlayer.of(app, YtmFixtures.SPOTIFY, YtmFixtures.spotifySong(), YtmFixtures.state(custom = emptyList())))
        val d = drive()
        d.say("which app is this")
        assertTrue("${d.texts()}", d.heard("It's playing on Spotify."))
        d.say("who sings this")
        assertTrue("${d.texts()}", d.heard("That's Arijit Singh."))
    }

    @Test fun withoutAccessSheSaysWhyAndNamesNoSong() {
        access(false)
        plays(FakePlayer.of(app, YtmFixtures.YTM, YtmFixtures.song(), YtmFixtures.state()))
        val d = drive()
        d.say("what's playing")
        assertTrue("${d.texts()}", d.heard("notification access"))
        assertTrue("never the song she cannot see: ${d.texts()}", d.texts().none { "Kesariya" in it })
    }
}
