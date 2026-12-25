package dev.kuntal.cockpit.daily

import android.app.NotificationManager
import android.content.ComponentName
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import dev.kuntal.cockpit.monkey.MonkeyHarness
import dev.kuntal.cockpit.source.FakePlayer
import dev.kuntal.cockpit.source.MediaListener
import dev.kuntal.cockpit.source.ShadowGatedMediaSessionManager
import dev.kuntal.cockpit.source.YtmFixtures
import dev.kuntal.cockpit.voice.android.Meg
import org.junit.After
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

/**
 * Backlog 23, "press play once, hear music", through the real app and Meg: "Playing." only once music is heard (media audio, from
 * AudioManager's playback list), within 5 s; else YouTube Music opens, or she says nothing started. Device-only: how fast YouTube
 * Music on the S24 really starts after a media key.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT, shadows = [ShadowGatedMediaSessionManager::class])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class DailyPressPlayTest : DailyBase() {
    private val listener get() = ComponentName(app, MediaListener::class.java)
    private val audio get() = shadowOf(app.getSystemService(AudioManager::class.java))
    private fun access(on: Boolean) = shadowOf(app.getSystemService(NotificationManager::class.java)).setNotificationListenerAccessGranted(listener, on)
    private fun plays(p: FakePlayer) = Shadow.extract<ShadowGatedMediaSessionManager>(app.getSystemService(MediaSessionManager::class.java)).addController(p.controller)
    private fun HomeDriver.say(words: String) { Meg.get(app).inject(words); settle() }
    private fun music(on: Boolean) = audio.setActivePlaybackConfigurationsFor(
        if (on) listOf(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build()) else emptyList(),
    )

    @Before fun fresh() { dev.kuntal.cockpit.testing.FreshMeg.reset(); ShadowMediaSessionManager.reset(); music(false) }
    @After fun quiet() { ShadowMediaSessionManager.reset(); music(false) }

    @Test fun playingIsSaidOnceTheMusicIsHeard() {
        access(true)
        plays(FakePlayer.of(app, YtmFixtures.YTM, YtmFixtures.song(), YtmFixtures.state(PlaybackState.STATE_PAUSED)))
        val d = drive()
        d.say("play music")
        assertFalse("not before it is heard: ${d.texts()}", d.texts().any { it == "Playing." })
        music(true)                                            // YouTube Music starts the song
        assertTrue("${d.texts()}", d.waitFor { d.texts().any { it == "Playing." } })
    }

    @Test fun silenceForFiveSecondsOpensYouTubeMusicAndSheSaysSo() {
        access(false)
        YtmFixtures.install(app, YtmFixtures.YTM, "YouTube Music")
        val d = drive()
        generateSequence { shadowOf(app).nextStartedActivity }.count()
        d.say("gaana chalao")
        assertTrue("${d.texts()}", d.waitFor(maxMs = 8_000) { d.texts().any { "YouTube Music khol diya" in it } })
        assertFalse("never \"Playing\" to silence: ${d.texts()}", d.texts().any { "chala diya" in it })
        val started = generateSequence { shadowOf(app).nextStartedActivity }.toList()
        assertTrue("opened $started", started.any { it.`package` == YtmFixtures.YTM || it.component?.packageName == YtmFixtures.YTM })
    }

    @Test fun withoutYouTubeMusicSheSaysNothingStarted() {
        access(false)
        val d = drive()
        d.say("play")
        assertTrue("${d.texts()}", d.waitFor(maxMs = 8_000) { d.texts().any { it == "Nothing started playing." } })
    }

    @Test fun cockpitsOwnEngineSoundIsNotMusicSoPlayIsNotClaimed() {     // night M27
        access(false)
        audio.setActivePlaybackConfigurationsFor(listOf(
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
        ))
        val d = drive()
        d.say("play")
        assertTrue("${d.texts()}", d.waitFor(maxMs = 8_000) { d.texts().any { it == "Nothing started playing." } })
        assertFalse("never \"Playing\" to the engine: ${d.texts()}", d.texts().any { it == "Playing." })
    }
}
