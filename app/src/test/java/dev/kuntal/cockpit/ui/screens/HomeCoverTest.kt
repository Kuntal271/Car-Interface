package dev.kuntal.cockpit.ui.screens

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.mutableStateOf
import dev.kuntal.cockpit.data.Artwork
import dev.kuntal.cockpit.data.HomeContent
import dev.kuntal.cockpit.data.NowPlaying
import dev.kuntal.cockpit.data.VehicleUiState
import dev.kuntal.cockpit.testing.ComposeMain
import dev.kuntal.cockpit.ui.theme.DesignCanvas
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowChoreographer
import java.time.Duration
import java.util.concurrent.TimeUnit

/**
 * PM item 5, the real cover on Home: the cover the player sent with this track fills Home's art square, as on the Media screen; a
 * track sent without one shows the drawn placeholder, never the last song's cover.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = "w1280dp-h800dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class HomeCoverTest {
    private var ctl: ActivityController<ComponentActivity>? = null
    private val content = mutableStateOf(HomeContent.EMPTY)

    @Before fun setUp() {
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
        ComposeMain.unstick()
        ctl = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val state = mutableStateOf(VehicleUiState())          // made outside the composition (lint: UnrememberedMutableState)
        ctl!!.get().setContent { DesignCanvas { HomeScreen(state, content.value, {}) } }
        idle(500)
    }

    @After fun tearDown() { ctl?.pause()?.stop()?.destroy(); idle(16) }

    private fun idle(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(ms, TimeUnit.MILLISECONDS)

    private fun song(title: String, art: Artwork?) = NowPlaying(title, "Arijit Singh", "Brahmastra", "YouTube Music", 0, 240, true, art)

    /** The middle of the art square (design 44..314 x 152..422), in screen pixels: red when the cover is drawn. */
    private fun coverIsRed(): Boolean {
        val v = ctl!!.get().window.decorView
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888).also { v.draw(Canvas(it)) }
        val s = minOf(v.width / 1280f, v.height / 800f)
        val px = b.getPixel(((v.width - 1280 * s) / 2 + 179 * s).toInt(), ((v.height - 800 * s) / 2 + 287 * s).toInt())
        b.recycle()
        return (px shr 16 and 0xFF) > RED && (px shr 8 and 0xFF) < OTHER && (px and 0xFF) < OTHER
    }

    @Test fun theCoverSentWithTheTrackThenThePlaceholderAfterASkip() {
        val red = Artwork(4, 4, IntArray(16) { 0xFFFF0000.toInt() })
        content.value = HomeContent.EMPTY.copy(media = song("Kesariya", red)); idle(300)
        assertTrue("the player's cover is on Home", coverIsRed())
        content.value = HomeContent.EMPTY.copy(media = song("Apna Bana Le", null)); idle(300)
        assertFalse("the next track came without one: the placeholder, not Kesariya's cover", coverIsRed())
    }

    private companion object { const val RED = 200; const val OTHER = 60 }
}
