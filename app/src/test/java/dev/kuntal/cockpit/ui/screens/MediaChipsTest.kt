package dev.kuntal.cockpit.ui.screens

import android.content.Intent
import android.media.audiofx.AudioEffect
import android.os.Looper
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.data.DemoLibrary
import dev.kuntal.cockpit.data.MediaKind
import dev.kuntal.cockpit.data.MediaSource
import dev.kuntal.cockpit.data.MediaState
import dev.kuntal.cockpit.data.MockMediaSource
import dev.kuntal.cockpit.data.Track
import dev.kuntal.cockpit.film.FakePlayer
import dev.kuntal.cockpit.ui.shell.AppLauncher
import dev.kuntal.cockpit.ui.shell.SystemVolume
import dev.kuntal.cockpit.ui.theme.DesignCanvas
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.concurrent.TimeUnit

/**
 * Night M5, M13, M15, M16: the EQ chip opens something real and says nothing invented under a real song, and the Radio chip is
 * drawn only when something can open a radio.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = "w1280dp-h800dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MediaChipsTest {
    private var ctl: ActivityController<ComponentActivity>? = null
    private val history = dev.kuntal.cockpit.data.RecentSearches()
    private val searched = mutableListOf<String>()
    private val music = MusicApp(installed = true, library = null, onShow = {}, onGet = {}, onSearch = { searched += it }, recent = history)
    private val real = MediaState(MediaKind.Streaming, queue = listOf(Track("Kesariya", "Arijit Singh", "Brahmastra", 268)), positionSec = 74, playing = true, app = "YouTube Music")

    private fun host(m: MediaSource, radio: (() -> Unit)?, vol: SystemVolume = SystemVolume(null, frozen = true), app: MusicApp = music): List<String> {
        dev.kuntal.cockpit.testing.ComposeMain.unstick()   // an earlier test may have left Compose's main dispatcher asleep
        val c = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        ctl = c
        c.get().setContent { DesignCanvas { MediaRoute(m, vol, "Punch", {}, radio, {}, {}, app) } }
        shadowOf(Looper.getMainLooper()).idleFor(1, TimeUnit.SECONDS)
        return texts(c.get())
    }

    private fun texts(a: ComponentActivity): List<String> {
        fun find(v: android.view.View): android.view.View? {
            if (v.javaClass.name.endsWith("AndroidComposeView")) return v
            if (v is android.view.ViewGroup) for (i in 0 until v.childCount) find(v.getChildAt(i))?.let { return it }
            return null
        }
        val out = mutableListOf<String>()
        fun walk(n: SemanticsNode) {
            n.config.getOrNull(SemanticsProperties.Text)?.forEach { out += it.text }
            n.config.getOrNull(SemanticsProperties.ContentDescription)?.let { out += it }
            n.children.forEach(::walk)
        }
        walk((find(a.window.decorView) as RootForTest).semanticsOwner.unmergedRootSemanticsNode)
        return out
    }

    @After fun tearDown() { ctl?.pause()?.stop()?.destroy(); shadowOf(Looper.getMainLooper()).idleFor(16, TimeUnit.MILLISECONDS) }

    @Test fun aRealSongWithDemoDataOnShowsNoInventedPreset() {
        val t = host(FakePlayer(real), radio = null)
        assertFalse("the demo preset under a real song: $t", t.any { "Punch" in it || "EQ \u00B7" in it })
        assertTrue(t.toString(), "Sound" in t)
    }

    @Test fun theRadioChipIsLeftOutWhenNothingCanOpenARadio() {
        assertFalse(host(FakePlayer(real), radio = null).contains("Radio"))
    }

    @Test fun theRadioChipIsThereWhenTheDemoRadioCanOpen() {
        assertTrue(host(FakePlayer(real), radio = {}).contains("Radio"))
    }

    @Test fun theDemoPlayerKeepsItsPreset() {
        assertTrue(host(MockMediaSource(DemoLibrary.state(playing = false, positionSec = 40)), radio = {}).contains("EQ \u00B7 Punch"))
    }

    @Test fun eqOpensThePhonesOwnPanelForAResultFromTheActivity() {
        val a = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        assertTrue(AppLauncher.launch(a, "eq"))
        val started = shadowOf(a).nextStartedActivityForResult
        assertEquals(AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL, started.intent.action)
        assertEquals(AppLauncher.EQ_REQUEST, started.requestCode)
        assertEquals(a.packageName, started.intent.getStringExtra(AudioEffect.EXTRA_PACKAGE_NAME))
        assertEquals(AudioEffect.CONTENT_TYPE_MUSIC, started.intent.getIntExtra(AudioEffect.EXTRA_CONTENT_TYPE, -1))
    }

    @Test fun eqWithoutAnActivityOpensTheSoundSettings() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        assertTrue(AppLauncher.launch(app, "eq"))
        val i: Intent? = shadowOf(app).nextStartedActivity
        assertEquals(Settings.ACTION_SOUND_SETTINGS, i?.action)
        assertEquals("This unit has no sound settings to open", AppLauncher.refused("eq", "equalizer"))
        assertEquals("No radio app found on this unit", AppLauncher.refused("radio", "radio"))
    }

    /** Nothing playing, controls by media keys: the Controls tab (night M6, M7). */
    private val keysOnly = object : MediaSource by FakePlayer(null) { override val keysReach = MutableStateFlow(true) }

    @Test fun nothingPlayingStillHasTheVolumeAndTheCardStaysAwayOnlyWhileItIsShown() {
        val vol = SystemVolume(null, frozen = false).also { it.set(9) }
        val t = host(keysOnly, radio = null, vol = vol)
        assertTrue(t.toString(), "Volume" in t && "9 / ${vol.max}" in t)
        assertTrue("the slider on screen keeps the card away", vol.sliderShown)
        ctl?.pause()?.stop()?.destroy(); shadowOf(Looper.getMainLooper()).idleFor(16, TimeUnit.MILLISECONDS); ctl = null
        assertFalse("gone with the screen: the card shows again", vol.sliderShown)
    }

    @Test fun withAccessGivenTheKeysNoteDoesNotClaimCockpitIsBlind() {
        val t = host(keysOnly, radio = null)
        assertTrue(t.toString(), "Play resumes the app that played last." in t)
        assertFalse(t.any { "cannot see" in it })
    }

    @Test fun beforeTheFirstSearchTheCardOffersSomethingToStartWith() {
        val t = host(keysOnly, radio = null)
        assertTrue(t.toString(), "Something to start with" in t && "Road trip songs" in t && "Play again" !in t)
    }

    @Test fun nothingPlayingOffersTheLastSongsToPlayAgainFourAtMost() {
        listOf("Tum Hi Ho", "Raabta", "Kesariya", "Agar Tum Saath Ho", "Channa Mereya").forEach(history::add)
        val t = host(keysOnly, radio = null)
        assertTrue(t.toString(), "Play again" in t && "Channa Mereya" in t && "Raabta" in t)
        assertFalse("four at most: $t", "Tum Hi Ho" in t)
    }

    /** Spotify's state: the current song alone, no queue shared (night M14). */
    private val spotify = real.copy(app = "Spotify", queue = listOf(Track("Raabta", "Arijit Singh", "Agent Vinod", 240)))

    @Test fun aPlayerWithoutAQueueDoesNotListTheSongPlayingAsUpNext() {
        val t = host(FakePlayer(spotify), radio = null)
        assertFalse("the playing song as up next: $t", "01" in t || "Up next" in t)
        assertTrue("search instead, YouTube Music being there: $t", "Search" in t)
    }

    @Test fun withNothingElseToShowTheCardSaysThePlayerSharesNoQueue() {
        val t = host(FakePlayer(spotify), radio = null, app = MusicApp(installed = false, library = null, onShow = {}, onGet = {}))
        assertTrue(t.toString(), "Spotify doesn't share what's next" in t)
        assertFalse("01" in t)
    }
}
