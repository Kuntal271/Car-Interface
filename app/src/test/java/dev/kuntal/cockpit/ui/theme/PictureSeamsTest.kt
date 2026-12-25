package dev.kuntal.cockpit.ui.theme

import android.app.Application
import android.graphics.Bitmap
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.testing.ComposeMain
import dev.kuntal.cockpit.ui.voice.MegMark
import dev.kuntal.cockpit.ui.voice.rememberMegMotion
import dev.kuntal.cockpit.voice.core.MegLook
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.concurrent.TimeUnit

/** Pictures read once, at the size shown, and drawn again only when they change. Night review, architecture 5, 7 and 8. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = "w1280dp-h800dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PictureSeamsTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()

    @Before fun fresh() { ComposeMain.unstick(); SkinArtCache.entered(Themes.all.firstNotNullOf { it.palette.skin }); SkinArtCache.entered(null) }
    @After fun empty() { PictureSlot.entries.forEach { OwnPictures.clear(app, it) }; SkinArtCache.entered(null) }

    private fun until(ok: () -> Boolean): Boolean {
        val end = System.nanoTime() + 10_000_000_000L
        while (!ok() && System.nanoTime() < end) { Thread.sleep(10); shadowOf(Looper.getMainLooper()).idleFor(50, TimeUnit.MILLISECONDS) }
        return ok()
    }

    /** What a new process finds: the files, nothing read yet. */
    private fun forgetWhatWasRead() {
        val held = OwnPictures::class.java.getDeclaredField("held").apply { isAccessible = true }.get(OwnPictures)
        (held as MutableStateFlow<*>).let { @Suppress("UNCHECKED_CAST") (it as MutableStateFlow<Any?>).value = null }
    }

    @Test fun aPictureSharedIntoAFreshStartLeavesTheOthersOnScreen() {
        fun picture() = Bitmap.createBitmap(40, 30, Bitmap.Config.ARGB_8888)
        assertTrue(OwnPictures.put(app, PictureSlot.Home, picture()))
        forgetWhatWasRead()
        assertTrue(OwnPictures.put(app, PictureSlot.Standby, picture()))
        OwnPictures.load(app)                                       // Home opens and asks for its picture
        assertTrue("control: still on the unit", File(app.filesDir, "pictures/home").exists())
        assertEquals(setOf(PictureSlot.Home, PictureSlot.Standby), OwnPictures.shown.value!!.keys)
    }

    /** Standby's clock blinks its colon in the same scope: the three full-screen layers must not be drawn again for it. */
    @Test fun theSceneIsTheSameOneWhenNothingInItChanged() {
        val palette = Themes.all.first { it.palette.skin?.scene != null }.palette
        val second = mutableIntStateOf(0)
        val seen = mutableListOf<Pair<Int, HomeScene?>>()
        val c = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        c.get().setContent {
            DesignCanvas(palette) { val at = second.intValue; val s = homeScene(); SideEffect { seen += at to s } }
        }
        assertTrue("the picture is read", until { seen.lastOrNull()?.second?.back != null && (palette.skin!!.scene!!.fore == null || seen.last().second!!.fore != null) })
        val before = seen.last().second
        second.intValue = 1
        assertTrue("control: a second passed", until { seen.last().first == 1 })
        assertTrue("a new scene for the same pictures", before === seen.last().second)
        c.pause().stop().destroy()
    }

    @Test fun aSmallDrawingIsNeverReadWhole() {
        val art = Themes.all.firstNotNullOf { t -> t.palette.skin?.art?.takeIf { it.companion != null } }
        val id = art.companion!!.idle
        val c = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        c.get().setContent { Box { Drawing(id, Modifier.size(SMALL.dp)) } }
        assertTrue("shown small", until { SkinArtCache.of(id, SMALL)?.let { it !== SkinArtCache.of(id) } == true })
        assertNull("and kept whole beside it", SkinArtCache.of(id))
        c.pause().stop().destroy()
    }

    @Test fun megsCompanionIsNeverReadWhole() {
        val palette = Themes.all.first { it.palette.skin?.art?.companion != null }.palette
        val who = palette.skin!!.art!!.companion!!
        val c = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        c.get().setContent {
            androidx.compose.runtime.CompositionLocalProvider(LocalPalette provides palette) { MegMark(rememberMegMotion(MegLook.Idle), Modifier.size(SMALL.dp)) }
        }
        assertTrue("shown small", until { SkinArtCache.of(who.idle, (SMALL * who.scale).toInt()) != null })
        assertNull("and kept whole beside it", SkinArtCache.of(who.idle))
        assertNotNull(who)
        c.pause().stop().destroy()
    }

    private companion object { const val SMALL = 64 }
}
