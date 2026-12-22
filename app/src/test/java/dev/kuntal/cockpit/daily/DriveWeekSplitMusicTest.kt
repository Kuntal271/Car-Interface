package dev.kuntal.cockpit.daily

import android.app.NotificationManager
import android.content.ComponentName
import android.media.session.MediaSessionManager
import dev.kuntal.cockpit.monkey.MonkeyHarness
import dev.kuntal.cockpit.source.FakePlayer
import dev.kuntal.cockpit.source.MediaListener
import dev.kuntal.cockpit.source.ShadowGatedMediaSessionManager
import dev.kuntal.cockpit.source.YtmFixtures
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

/** The split screen's player, drive findings 15 and 16 (the tester's tests, brought with their fix by team maps). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT, shadows = [ShadowGatedMediaSessionManager::class])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class DriveWeekSplitMusicTest : DriveWeekRig() {
    private val listener get() = ComponentName(app, MediaListener::class.java)
    private fun access(on: Boolean) = shadowOf(app.getSystemService(NotificationManager::class.java)).setNotificationListenerAccessGranted(listener, on)
    private fun plays(p: FakePlayer) = Shadow.extract<ShadowGatedMediaSessionManager>(app.getSystemService(MediaSessionManager::class.java)).addController(p.controller)

    @Before fun fresh() { ShadowMediaSessionManager.reset(); cleanRecords(); lite() }
    @After fun quiet() = ShadowMediaSessionManager.reset()

    @Test fun theSplitScreenNamesThePlayerThatPlays() {
        access(true)
        YtmFixtures.install(app, SPOTIFY, "Spotify")
        plays(FakePlayer.of(app, SPOTIFY, YtmFixtures.spotifySong(), YtmFixtures.state()))
        val d = drive("Split")
        assertTrue("${d.texts()}", d.waitFor { d.has("Raabta") })
        assertFalse("Spotify plays, the card is headed YouTube Music: ${d.texts()}", d.has("YouTube Music"))
    }

    @Test fun aLiveStationOnTheSplitScreenHasNoLength() {
        access(true)
        plays(FakePlayer.of(app, YtmFixtures.YTM, YtmFixtures.live(), YtmFixtures.liveState()))
        val d = drive("Split")
        assertTrue("${d.texts()}", d.waitFor { d.has("Radio Mirchi 98.3") })
        assertEquals("a live stream reads 0:00 of 0:00", emptyList<String>(), d.texts().filter { it == "0:00" })
    }

    private companion object { const val SPOTIFY = "com.spotify.music" }
}
