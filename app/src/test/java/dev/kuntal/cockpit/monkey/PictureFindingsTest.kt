package dev.kuntal.cockpit.monkey

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.data.TripEvent
import dev.kuntal.cockpit.data.TripEventKind
import dev.kuntal.cockpit.data.TripPoint
import dev.kuntal.cockpit.data.TripRecord
import dev.kuntal.cockpit.data.TripStory
import dev.kuntal.cockpit.testing.ComposeMain
import dev.kuntal.cockpit.ui.theme.OwnLook
import dev.kuntal.cockpit.ui.theme.OwnPictures
import dev.kuntal.cockpit.ui.theme.Palette
import dev.kuntal.cockpit.ui.theme.PictureSlot
import dev.kuntal.cockpit.ui.theme.SkinArtCache
import dev.kuntal.cockpit.ui.theme.Themes
import dev.kuntal.cockpit.ui.theme.ready
import dev.kuntal.cockpit.voice.core.FindPicture
import dev.kuntal.cockpit.voice.core.TaskSpecs
import dev.kuntal.cockpit.voice.core.ThemePhrases
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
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
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.TimeUnit
import kotlin.coroutines.CoroutineContext

/** The night round's pictures under a hostile hand: odd images, a process that has just begun, a slow disk, every look one after the other. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PictureFindingsTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()

    @Before fun fresh() { newProcess(); SkinArtCache.entered(null) }

    @After fun empty() { PictureSlot.entries.forEach { OwnPictures.clear(app, it) }; newProcess(); SkinArtCache.entered(null) }

    /** What a new process knows of the driver's pictures: nothing yet. The files stay. */
    private fun newProcess() {
        val held = OwnPictures::class.java.getDeclaredField("held").apply { isAccessible = true }.get(null)
        @Suppress("UNCHECKED_CAST")
        (held as MutableStateFlow<Any?>).value = null
        OwnLook.from(null)
    }

    private fun picture(w: Int, h: Int, color: Int = Color.RED) = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }

    private fun file(name: String, b: Bitmap, how: Bitmap.CompressFormat = Bitmap.CompressFormat.PNG) =
        File(app.cacheDir, name).also { f -> f.outputStream().use { b.compress(how, 90, it) } }

    // ---------------------------------------------------------------- Share > Cockpit in a process that has just begun

    @Test fun aPictureSharedIntoANewProcessLeavesTheOthersWhereTheyWere() {
        assertTrue(OwnPictures.put(app, PictureSlot.Screen, picture(320, 200)))
        assertTrue(OwnPictures.put(app, PictureSlot.Drive, picture(320, 200, Color.GREEN)))
        newProcess()
        assertTrue("shared, for standby only", OwnPictures.put(app, PictureSlot.Standby, picture(320, 200, Color.BLUE)))
        OwnPictures.load(app)                                       // Home opens
        assertEquals("every kept picture is shown", setOf(PictureSlot.Screen, PictureSlot.Drive, PictureSlot.Standby), OwnPictures.shown.value!!.keys)
        assertNotNull("the My picture look still has its picture", OwnLook.scene.value)
    }

    @Test fun removingOneInANewProcessLeavesTheOthersWhereTheyWere() {
        assertTrue(OwnPictures.put(app, PictureSlot.Home, picture(320, 200)))
        assertTrue(OwnPictures.put(app, PictureSlot.Drive, picture(320, 200)))
        newProcess()
        OwnPictures.clear(app, PictureSlot.Drive)
        OwnPictures.load(app)
        assertEquals(setOf(PictureSlot.Home), OwnPictures.shown.value!!.keys)
    }

    // ---------------------------------------------------------------- a disk that does not answer

    /** Holds everything it is given: a read that never comes back. */
    private class Stuck : CoroutineDispatcher() {
        val waiting = ConcurrentLinkedQueue<Runnable>()
        override fun dispatch(context: CoroutineContext, block: Runnable) { waiting += block }
    }

    /** SkinArtCache.ready promises it: "a slow disk never keeps a look from being put on". */
    @Test fun aDiskThatDoesNotAnswerDoesNotKeepALookFromBeingPutOn() {
        ComposeMain.unstick()
        val disk = Stuck()
        val dial = Themes.Dial.palette; val ukiyo = Themes.Ukiyo.palette
        var picked by mutableStateOf(dial)
        var worn: Palette? = null
        val c = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        c.get().setContent { worn = ready(picked, disk) }
        fun pass(ms: Long, until: () -> Boolean) {
            val end = System.currentTimeMillis() + ms
            while (!until() && System.currentTimeMillis() < end) { Thread.sleep(10); shadowOf(Looper.getMainLooper()).idleFor(16, TimeUnit.MILLISECONDS) }
        }
        pass(3_000) { worn != null }
        assertSame(dial, worn)
        picked = ukiyo
        pass(3_000) { worn === ukiyo }
        assertTrue("the read had begun and never ended", disk.waiting.isNotEmpty())
        assertSame("the new look is on after its 600 ms, pictures or not", ukiyo, worn)
        c.pause().stop().destroy()
    }

    // ---------------------------------------------------------------- memory

    /** The trip list shows each drive in the look it was driven in: with "each day" on, going down it reads the pictures of every look. */
    @Test fun thePicturesOfOtherLooksOnPostcardsAreLetGo() {
        val worn = Themes.Ukiyo.palette.skin!!
        SkinArtCache.warm(app, worn); SkinArtCache.entered(worn)
        var peak = 0L
        repeat(2) {
            for (t in Themes.all) {
                val s = t.palette.skin ?: continue
                val shown = s.scene?.let { listOfNotNull(it.back, it.fore) } ?: listOfNotNull(s.art?.figures?.wide)
                shown.forEach { SkinArtCache.load(app, it) }
                peak = maxOf(peak, SkinArtCache.bytes)
            }
        }
        println("pictures: at most ${peak shr 20} MB held after the postcards of every look twice")
        assertTrue("${peak shr 20} MB of drawings held", peak <= MOST_HELD)
        assertTrue("the look that is on keeps its own", worn.first.all { SkinArtCache.of(it) != null })
        val before = SkinArtCache.bytes
        app.onTrimMemory(android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN)
        assertTrue("memory short: other looks' pictures are given back", SkinArtCache.bytes < before)
        assertTrue("and not what is on screen", worn.first.all { SkinArtCache.of(it) != null })
    }

    /** Every look put on, twice, with the pictures its screens show: what is held never grows with the number of looks. */
    @Test fun everyLookTwiceHoldsNoMoreThanOne() {
        val ends = (1..2).map {
            var most = 0L; var which = ""
            for (t in Themes.all) {
                val s = t.palette.skin
                SkinArtCache.warm(app, s)
                most = maxOf(most, SkinArtCache.bytes)                 // both looks' at once: the new one is read before it is put on
                SkinArtCache.entered(s)
                s?.art?.all.orEmpty().forEach { SkinArtCache.load(app, it) }
                s?.first.orEmpty().forEach { SkinArtCache.small(app, it) }
                if (SkinArtCache.bytes > most) { most = SkinArtCache.bytes; which = t.id }
            }
            println("pictures: peak ${most shr 20} MB, with $which")
            most
        }
        assertTrue("the second time round holds more: $ends", ends[1] <= ends[0])
        assertTrue("${ends[0] shr 20} MB", ends[0] <= MOST_HELD)
    }

    // ---------------------------------------------------------------- odd images

    @Test fun picturesOfAnyShapeMakeALookOrAreRefused() {
        for ((w, h) in listOf(1 to 1, 2 to 1, 1 to 2, 8_000 to 1, 1 to 8_000, 8_000 to 3, 3 to 8_000, 1_600 to 1_391, 1_600 to 1_392)) {
            val from = Uri.fromFile(file("odd.png", picture(w, h)))
            assertTrue("$w x $h", OwnPictures.put(app, PictureSlot.Screen, from))
            val s = OwnLook.scene.value
            assertNotNull("$w x $h has a scene", s)
            for (b in listOfNotNull(s!!.back, s.fore)) assertTrue("$w x $h gives ${b.width} x ${b.height}", b.width.toLong() * b.height * 4 <= MOST_ONE)
            newProcess(); OwnPictures.load(app)
            assertNotNull("$w x $h is there again after a restart", OwnPictures.shown.value!![PictureSlot.Screen])
        }
    }

    @Test fun aSeeThroughPictureStaysSeeThrough() {
        assertTrue(OwnPictures.put(app, PictureSlot.Screen, picture(300, 200, Color.TRANSPARENT)))
        newProcess(); OwnPictures.load(app)
        assertEquals(0, Color.alpha(OwnPictures.shown.value!!.getValue(PictureSlot.Screen).asAndroidBitmap().getPixel(5, 5)))
        assertNotNull(OwnLook.scene.value)
    }

    /** A copy cut short at any length is a picture, whole or not, or is refused; it never throws and never takes the kept one's place half way. */
    @Test fun aFileCutShortNeverThrows() {
        val b = picture(400, 300, Color.BLUE)
        Canvas(b).drawCircle(90f, 90f, 60f, Paint().apply { color = Color.YELLOW })
        for (how in listOf(Bitmap.CompressFormat.PNG, Bitmap.CompressFormat.JPEG, @Suppress("DEPRECATION") Bitmap.CompressFormat.WEBP)) {
            val whole = file("whole", b, how).readBytes()
            for (share in listOf(0, 1, 10, 50, 90, 99)) {
                val cut = File(app.cacheDir, "cut").apply { writeBytes(whole.copyOf(whole.size * share / 100)) }
                val before = OwnPictures.shown.value?.get(PictureSlot.Home)
                val kept = OwnPictures.put(app, PictureSlot.Home, Uri.fromFile(cut))
                if (!kept) assertSame("$how cut to $share %", before, OwnPictures.shown.value?.get(PictureSlot.Home))
            }
        }
    }

    @Test fun aDamagedKeptPictureIsOnlyMissing() {
        assertTrue(OwnPictures.put(app, PictureSlot.Screen, picture(320, 200)))
        assertTrue(OwnPictures.put(app, PictureSlot.Home, picture(320, 200)))
        File(app.filesDir, "pictures/screen").writeBytes(ByteArray(500) { it.toByte() })
        newProcess(); OwnPictures.load(app)
        assertEquals(setOf(PictureSlot.Home), OwnPictures.shown.value!!.keys)
        File(app.filesDir, "pictures/home").apply { delete(); mkdirs() }          // a folder in its place
        newProcess(); OwnPictures.load(app)
        assertTrue(OwnPictures.shown.value!!.isEmpty())
        File(app.filesDir, "pictures/home").delete()
    }

    // ---------------------------------------------------------------- the postcard's story

    @Test fun aDamagedDriveStillTellsAStory() {
        val odd = listOf(0.0, 1e-300, 400.0, 1e30)          // what TripRecord.decode lets through: no NaN, nothing below 0
        for (v in odd) for (span in listOf(0L, -1L, 1_000L, Long.MAX_VALUE)) for (n in listOf(0, 1, 2, 3, 500)) {
            val t = TripRecord(
                1, 0, span, v, v, v, null, null, List(n) { i -> TripPoint(if (i % 2 == 0) v else 40.0, null) },
                listOf(TripEvent(TripEventKind.TopSpeed, "x", Int.MAX_VALUE),
                    TripEvent(TripEventKind.LongestStop, "\uD83D\uDE97 \u0930\u0941\u0915\u0947", -1)),
            )
            val road = TripStory.road(t, 72)
            assertEquals(72, road.size)
            assertFalse("$n points of $v give $road", road.any { it.isNaN() || it < 0f || it > 1.001f })
            val stops = TripStory.stops(t) { "$it" }
            assertTrue(stops.all { it.atSec in 0..t.durationSec })
        }
    }

    // ---------------------------------------------------------------- the picture search

    @Test fun aPictureSearchForAnyWordsIsOneWholeAddressAndQuick() {
        val odd = listOf("mountains", "a&b=c#d?e", "\u092A\u0939\u093E\u0921\u093C", "\uD83C\uDFD4\uFE0F", "\uD83C",
            "100%", "\"quoted\"", "x ".repeat(5_000).trim())
        val t0 = System.nanoTime()
        for (q in odd) {
            val c = ThemePhrases.parse("find a $q wallpaper")
            assertTrue("$q", c is FindPicture)
            val url = Uri.parse(TaskSpecs.pictureSearch((c as FindPicture).query))
            assertEquals("www.google.com", url.host)
            assertEquals("isch", url.getQueryParameter("tbm"))
            if (q != "\uD83C") assertEquals("$q wallpaper", url.getQueryParameter("q"))
        }
        assertTrue("took ${(System.nanoTime() - t0) / 1_000_000} ms", System.nanoTime() - t0 < 2_000_000_000L)
    }

    private companion object {
        /** One look's drawings, the next one's read ahead and the last few of others. */
        const val MOST_HELD = 100L shl 20
        const val MOST_ONE = 16L shl 20
    }
}
