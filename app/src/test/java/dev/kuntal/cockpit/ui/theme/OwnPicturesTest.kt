package dev.kuntal.cockpit.ui.theme

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Settings > Display > Your pictures: kept small on this unit, replaced whole, gone when removed. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OwnPicturesTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()

    @After fun empty() = PictureSlot.entries.forEach { OwnPictures.clear(app, it) }

    private fun picture(w: Int, h: Int): Uri = File(app.cacheDir, "p$w.png").also { f ->
        f.outputStream().use { Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it) }
    }.let(Uri::fromFile)

    @Test fun aBigPictureIsKeptSmallInItsOwnShape() {
        assertTrue(OwnPictures.put(app, PictureSlot.Home, picture(4000, 2000)))
        val b = OwnPictures.shown.value!!.getValue(PictureSlot.Home)
        assertEquals("sharp enough to fill Home", 1600 to 800, b.width to b.height)
        assertTrue("copied into Cockpit's own files", File(app.filesDir, "pictures/home").length() > 0)
        assertNull("the other slots stay empty", OwnPictures.shown.value!![PictureSlot.Drive])
    }

    @Test fun aFileThatIsNoPictureIsRefusedAndTheOldOneStays() {
        assertTrue(OwnPictures.put(app, PictureSlot.Standby, picture(300, 300)))
        val before = OwnPictures.shown.value!![PictureSlot.Standby]
        val text = File(app.cacheDir, "note.txt").apply { writeText("not a picture") }
        assertFalse(OwnPictures.put(app, PictureSlot.Standby, Uri.fromFile(text)))
        assertFalse("nor one that is not there", OwnPictures.put(app, PictureSlot.Standby, Uri.fromFile(File(app.cacheDir, "gone.png"))))
        assertEquals(before, OwnPictures.shown.value!![PictureSlot.Standby])
    }

    @Test fun removedIsGoneFromTheUnit() {
        assertTrue(OwnPictures.put(app, PictureSlot.Drive, picture(200, 100)))
        assertNotNull(OwnPictures.shown.value!![PictureSlot.Drive])
        OwnPictures.clear(app, PictureSlot.Drive)
        assertNull(OwnPictures.shown.value!![PictureSlot.Drive])
        assertFalse(File(app.filesDir, "pictures/drive").exists())
    }
}
