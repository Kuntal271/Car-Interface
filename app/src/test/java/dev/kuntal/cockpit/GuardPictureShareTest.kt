package dev.kuntal.cockpit

import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Intent
import android.content.res.AssetFileDescriptor
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Looper
import android.os.ParcelFileDescriptor
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.data.NightLook
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.data.ThemePlan
import dev.kuntal.cockpit.settings.screenText
import dev.kuntal.cockpit.settings.textNodes
import dev.kuntal.cockpit.testing.ComposeMain
import dev.kuntal.cockpit.ui.screens.ThemeChoices
import dev.kuntal.cockpit.ui.theme.OwnLook
import dev.kuntal.cockpit.ui.theme.OwnPictures
import dev.kuntal.cockpit.ui.theme.PictureReader
import dev.kuntal.cockpit.ui.theme.PictureSlot
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.zip.CRC32
import java.util.zip.DeflaterOutputStream

/** "Share > Cockpit" with a hostile app on the other end: Home runs in the same process, so nothing it does may crash or hang us. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = "w1280dp-h800dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class GuardPictureShareTest {
    /** The other app: [answer] is what it does when asked for the picture. */
    class Other : ContentProvider() {
        override fun onCreate() = true
        override fun openTypedAssetFile(uri: Uri, mimeTypeFilter: String, opts: Bundle?): AssetFileDescriptor? {
            asked++
            return AssetFileDescriptor(ParcelFileDescriptor.open(answer(), ParcelFileDescriptor.MODE_READ_ONLY), 0, AssetFileDescriptor.UNKNOWN_LENGTH)
        }
        override fun query(uri: Uri, p: Array<String>?, s: String?, a: Array<String>?, o: String?) = null
        override fun getType(uri: Uri) = "image/png"
        override fun insert(uri: Uri, values: ContentValues?) = null
        override fun delete(uri: Uri, s: String?, a: Array<String>?) = 0
        override fun update(uri: Uri, values: ContentValues?, s: String?, a: Array<String>?) = 0
    }

    private val app = ApplicationProvider.getApplicationContext<Application>()

    @After fun empty() { asked = 0; PictureSlot.entries.forEach { OwnPictures.clear(app, it) } }

    private fun idle() = shadowOf(Looper.getMainLooper()).idleFor(60, TimeUnit.MILLISECONDS)

    private fun settle(seen: () -> String = { "" }, until: () -> Boolean) {
        val end = System.currentTimeMillis() + 15_000
        while (!until() && System.currentTimeMillis() < end) { Thread.sleep(10); idle() }
        assertTrue(seen(), until())
    }

    private fun other(authority: String = "evil.app", does: () -> File): Uri {
        answer = does
        Robolectric.buildContentProvider(Other::class.java).create(authority)
        return Uri.parse("content://$authority/picture")
    }

    private fun picture(color: Int = Color.RED): File = File.createTempFile("pic", ".png", app.cacheDir).also { f ->
        val b = Bitmap.createBitmap(40, 30, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
        f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun aPlainPictureIsRead() {
        assertNotNull(PictureReader.read(app, other { picture() }))
        assertTrue("our copy of it is gone", app.cacheDir.list().orEmpty().none { it.startsWith("shared") })
    }

    @Test fun whateverItThrowsIsNoPicture() {
        listOf(IllegalStateException("x"), NullPointerException(), UnsupportedOperationException(), SecurityException()).forEach { e ->
            assertNull("$e", PictureReader.read(app, other { throw e }))
        }
    }

    @Test fun oneThatNeverAnswersIsGivenUpAndAFewCannotTakeEveryThread() {
        val never = CountDownLatch(1)
        val from = other { while (never.count > 0) runCatching { never.await() }; picture() }
        try {
            repeat(6) { assertNull(PictureReader.read(app, from, withinMs = 100)) }
            assertTrue("$asked", asked <= 3)
        } finally {
            never.countDown()
        }
    }

    @Test fun aPictureTooLargeToUnpackOrToCopyIsRefused() {
        assertNull("72 megapixels in a few kilobytes", PictureReader.read(app, other { blank(9_000, 8_000) }))
        val long = picture().also { f -> RandomAccessFile(f, "rw").use { it.setLength(PictureReader.MAX_BYTES + 1) } }
        assertNull("more than it may send", PictureReader.read(app, other { long }))
    }

    @Test fun aLinkToCockpitItselfIsNotOpened() {
        assertNull(PictureReader.read(app, other("${app.packageName}.files") { picture() }))
        assertEquals("not even asked", 0, asked)
    }

    @Test fun somethingElseInPlaceOfTheLinkOnlyClosesTheScreen() {
        val i = Intent(app, PictureShareActivity::class.java).setAction(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, Intent("not a link"))
        assertTrue(Robolectric.buildActivity(PictureShareActivity::class.java, i).create().get().isFinishing)
    }

    /** The app could send one picture to be looked at and another to be kept. */
    @Test fun thePictureKeptIsTheOneThatWasShown() {
        val from = other { picture(if (asked == 1) Color.RED else Color.BLUE) }
        ComposeMain.unstick()
        val i = Intent(app, PictureShareActivity::class.java).setAction(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, from)
        val c = Robolectric.buildActivity(PictureShareActivity::class.java, i).setup()
        val root = c.get().window.decorView
        settle { textNodes(root).any { it.first == "Only on standby" } }
        val label = textNodes(root).first { it.first == "Only on standby" }.second
        val press = generateSequence(label) { it.parent }.firstNotNullOf { it.config.getOrNull(SemanticsActions.OnClick) }
        press.action!!.invoke()
        settle({ screenText(root).toString() }) { c.get().isFinishing }
        val kept = OwnPictures.shown.value!!.getValue(PictureSlot.Standby).asAndroidBitmap()
        assertEquals(Color.RED, kept.getPixel(5, 5))
        assertEquals("asked once", 1, asked)
    }

    /** With "each day" on the day's look stayed on, and "Make it my theme" showed nothing (night architecture 4). */
    @Test fun makeItMyThemeIsShownWithEachDayOn() {
        val store = SettingsStore.get(app)
        store.update { it.copy(nightLook = NightLook.Never, themePlan = ThemePlan(daily = true)) }
        try {
            val from = other { picture() }
            ComposeMain.unstick()
            val i = Intent(app, PictureShareActivity::class.java).setAction(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, from)
            val c = Robolectric.buildActivity(PictureShareActivity::class.java, i).setup()
            val root = c.get().window.decorView
            settle { textNodes(root).any { it.first == "Make it my theme" } }
            val label = textNodes(root).first { it.first == "Make it my theme" }.second
            generateSequence(label) { it.parent }.firstNotNullOf { it.config.getOrNull(SemanticsActions.OnClick) }.action!!.invoke()
            settle({ screenText(root).toString() }) { c.get().isFinishing }
            assertEquals(OwnLook.ID, ThemeChoices.now(store.flow.value, false, java.time.LocalDate.now()).id.id)
        } finally {
            store.update { Settings() }
        }
    }

    /** A real black-and-white PNG of [w] x [h], all one colour: huge once unpacked, tiny as a file. */
    private fun blank(w: Int, h: Int): File = File.createTempFile("big", ".png", app.cacheDir).also { f ->
        fun chunk(o: DataOutputStream, name: String, data: ByteArray) {
            val body = name.toByteArray() + data
            o.writeInt(data.size); o.write(body); o.writeInt(CRC32().apply { update(body) }.value.toInt())
        }
        val rows = ByteArrayOutputStream().also { b -> DeflaterOutputStream(b).use { d -> ByteArray(1 + w / 8).let { row -> repeat(h) { d.write(row) } } } }
        val head = ByteArrayOutputStream().also { b -> DataOutputStream(b).apply { writeInt(w); writeInt(h); write(byteArrayOf(1, 0, 0, 0, 0)) } }
        DataOutputStream(f.outputStream()).use { o ->
            o.write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
            chunk(o, "IHDR", head.toByteArray()); chunk(o, "IDAT", rows.toByteArray()); chunk(o, "IEND", ByteArray(0))
        }
    }

    companion object {
        @Volatile var answer: () -> File = { error("nothing") }
        @Volatile var asked = 0
    }
}
