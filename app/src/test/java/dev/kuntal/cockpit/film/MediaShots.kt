package dev.kuntal.cockpit.film

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import dev.kuntal.cockpit.data.Artwork
import dev.kuntal.cockpit.data.DemoLibrary
import dev.kuntal.cockpit.data.MediaKind
import dev.kuntal.cockpit.data.MediaSource
import dev.kuntal.cockpit.data.MediaState
import dev.kuntal.cockpit.data.MockAudioSettings
import dev.kuntal.cockpit.data.MockMediaSource
import dev.kuntal.cockpit.data.RepeatMode
import dev.kuntal.cockpit.data.Track
import dev.kuntal.cockpit.data.EngineStyle
import dev.kuntal.cockpit.ui.screens.EngineSoundUi
import dev.kuntal.cockpit.ui.screens.MediaRoute
import dev.kuntal.cockpit.ui.screens.MusicApp
import dev.kuntal.cockpit.ui.screens.RadioDemoScreen
import dev.kuntal.cockpit.ui.screens.SoundScreen
import dev.kuntal.cockpit.ui.shell.SystemVolume
import dev.kuntal.cockpit.ui.theme.DesignCanvas
import dev.kuntal.cockpit.ui.theme.FordPalette
import dev.kuntal.cockpit.ui.theme.Palette
import dev.kuntal.cockpit.ui.theme.night
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import java.io.File
import java.util.concurrent.TimeUnit

/** A real player's session as the Media screen sees it, with nothing behind the controls. */
class FakePlayer(initial: MediaState?, needsAccess: Boolean = false) : MediaSource {
    val s = MutableStateFlow(initial)
    val access = MutableStateFlow(needsAccess)
    override val state: StateFlow<MediaState?> = s
    override val accessNeeded: StateFlow<Boolean> = access
    override fun play() { s.value = s.value?.copy(playing = true) }
    override fun pause() { s.value = s.value?.copy(playing = false) }
    override fun next() = Unit
    override fun prev() = Unit
    override fun seekTo(sec: Int) = Unit
    override fun select(index: Int) = Unit
    override fun setShuffle(on: Boolean) { s.value = s.value?.copy(shuffle = on) }
    override fun cycleRepeat() = Unit
    override fun setKind(kind: MediaKind) = Unit
}

/**
 * Every state of the media area at 1280 x 800, day and night, for the designer to look at. Opt-in: -PphoneShot=<dir> writes
 * media-*.png there.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = "w1280dp-h800dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class MediaShots {
    private fun gradient(): Artwork {
        val w = 300; val h = 300
        val px = IntArray(w * h) { i -> val x = i % w; val y = i / w; (0xFF shl 24) or ((x * 255 / w) shl 16) or (60 shl 8) or (y * 255 / h) }
        return Artwork(w, h, px)
    }

    private fun real(art: Artwork?, title: String = "Kesariya", dur: Int = 268, queue: Boolean = true): MediaState {
        val cur = Track(title, "Pritam, Arijit Singh", "Brahmastra", dur)
        val q = if (queue) listOf(Track("Tum Hi Ho", "Arijit Singh", "", 0), cur, Track("Raabta", "Arijit Singh", "", 0), Track("Agar Tum Saath Ho", "Alka Yagnik", "", 0)) else listOf(cur)
        return MediaState(MediaKind.Streaming, queue = q, index = if (queue) 1 else 0, positionSec = 74, playing = true, app = "YouTube Music", art = art, repeat = RepeatMode.All)
    }

    private val music = MusicApp(installed = true, library = null, onShow = {}, onGet = {})
    private val noMusic = MusicApp(installed = false, library = null, onShow = {}, onGet = {})

    private fun shot(dir: String, name: String, palette: Palette, content: @Composable () -> Unit) {
        dev.kuntal.cockpit.testing.ComposeMain.unstick()   // an earlier test may have left Compose's main dispatcher asleep
        val c = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        c.get().setContent { DesignCanvas(palette) { content() } }
        shadowOf(Looper.getMainLooper()).idleFor(2, TimeUnit.SECONDS)
        val v = c.get().window.decorView
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
        File(dir).mkdirs()
        File(dir, "media-$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        c.pause().stop().destroy()
    }

    @Test fun shots() {
        val dir = System.getProperty("phoneShot").orEmpty()
        assumeTrue(dir.isNotEmpty())
        val vol = SystemVolume(null, frozen = true)
        val engine = EngineSoundUi(EngineStyle.Off, 60, {}, {})
        for ((look, pal) in listOf("day" to FordPalette, "night" to FordPalette.night())) {
            fun route(name: String, m: MediaSource?, app: MusicApp = music) =
                shot(dir, "$name-$look", pal) { MediaRoute(m, vol, "Flat", {}, {}, {}, {}, app) }
            route("access", FakePlayer(null, needsAccess = true), noMusic)
            route("noplayer", FakePlayer(null))
            route("real-art", FakePlayer(real(gradient())))
            route("real-noart", FakePlayer(real(null, title = "A very long title that will not fit on two lines at all, really")))
            route("live", FakePlayer(real(null, title = "BBC Radio 6", dur = 0, queue = false)))
            route("demo", MockMediaSource(DemoLibrary.state(playing = false, positionSec = 40)), noMusic)
            shot(dir, "sound-$look", pal) { SoundScreen(MockAudioSettings(), vol, engine) {} }
            shot(dir, "sound-unit-$look", pal) { SoundScreen(null, vol, engine) {} }
            shot(dir, "radio-$look", pal) { RadioDemoScreen({}, {}) }
        }
    }
}
