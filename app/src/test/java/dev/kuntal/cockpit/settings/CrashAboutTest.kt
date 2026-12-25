package dev.kuntal.cockpit.settings

import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.CrashRecord
import dev.kuntal.cockpit.SettingsStore
import dev.kuntal.cockpit.data.CrashWords
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.daily.HomeDriver
import dev.kuntal.cockpit.monkey.MonkeyHarness
import dev.kuntal.cockpit.testing.ComposeMain
import dev.kuntal.cockpit.testing.FreshViewModels
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowChoreographer
import java.io.File
import java.time.Duration
import java.time.ZoneId

/** Night round S45, S58: the last crash in plain words on About, only when there is one; the record starts with its build. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class CrashAboutTest {
    private val app get() = ApplicationProvider.getApplicationContext<android.app.Application>()
    private var m: MonkeyHarness? = null

    @Before fun setUp() {
        SettingsStore::class.java.getDeclaredField("instance").apply { isAccessible = true }.set(null, null)
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(MonkeyHarness.FRAME_MS))
        File(app.filesDir, CrashRecord.FILE).delete(); File(app.filesDir, CrashRecord.SEEN).delete()
    }

    @After fun end() { m?.finish() }

    private fun about(): String {
        SettingsStore.get(app).update { Settings(spokenAlerts = false, bootSplash = false, screenSeeded = true) }
        ComposeMain.unstick(); FreshViewModels.reset()
        m = MonkeyHarness(0).also { it.start("Settings", mapOf("page" to "About", "noboot" to true)); it.idle(MonkeyHarness.SETTLE_MS) }
        return screenText(m!!.activity.window.decorView).joinToString(" | ")
    }

    @Test fun theRecordSaysItsBuildAndItsWordsSayWhenAndWhat() {
        val r = CrashRecord.text("main", IllegalStateException("no screen"), 1_766_607_900_000L)
        assertTrue(r.lines().first(), r.lines().first().startsWith("build "))
        assertEquals("Wed 24 Dec, 20:25: IllegalStateException", CrashWords.headline(r, ZoneId.of("UTC")))
        assertEquals(null, CrashWords.headline("nothing here", ZoneId.of("UTC")))
    }

    @Test fun noCrashNoRow() {
        assertFalse(about().contains("Last error"))
    }

    /** The place chosen may be a cloud app's or a slow stick's: writing there must not hold the screen. */
    @Test fun savingItIsNotDoneOnTheMainThreadAndSaysHowItWent() {
        File(app.filesDir, CrashRecord.SEEN).writeText(CrashRecord.text("main", IllegalStateException("boom"), System.currentTimeMillis()))
        about()
        val d = HomeDriver(m!!)
        val wrote = java.util.concurrent.atomic.AtomicReference<Thread>()
        fun save(uri: String, out: java.io.OutputStream) {
            org.robolectric.Shadows.shadowOf(app.contentResolver).registerOutputStream(Uri.parse(uri), out)
            val row = d.find("Last error")!!
            val button = d.seen().last { it.text == "Save" && it.cy > row.y0 - ROW_SLACK }
            d.tapAt(button.cx, button.cy)
            val a = org.robolectric.Shadows.shadowOf(m!!.activity)
            val pick = checkNotNull(a.nextStartedActivityForResult) { "the file picker" }
            a.receiveResult(pick.intent, android.app.Activity.RESULT_OK, android.content.Intent().setData(Uri.parse(uri)))
        }
        val file = object : java.io.ByteArrayOutputStream() {
            override fun write(b: ByteArray, off: Int, len: Int) { wrote.set(Thread.currentThread()); super.write(b, off, len) }
        }
        save("content://slow.cloud/error.txt", file)
        assertTrue("${d.texts()}", d.waitReal(5_000) { d.texts().any { it.startsWith("Saved. It holds the build") } })
        assertTrue("the record itself", "boom" in file.toString())
        assertFalse("not on the main thread", wrote.get() === android.os.Looper.getMainLooper().thread)
        save("content://full.stick/error.txt", object : java.io.OutputStream() {
            override fun write(b: Int): Unit = throw java.io.IOException("full")
        })
        assertTrue("${d.texts()}", d.waitReal(5_000) { d.has("Not saved: IOException") })
    }

    private companion object { const val ROW_SLACK = 12f }

    @Test fun aCrashIsOnAboutInPlainWords() {
        File(app.filesDir, CrashRecord.SEEN).writeText(CrashRecord.text("main", IllegalStateException("boom"), System.currentTimeMillis()))
        val t = about()
        assertTrue(t, "Last error" in t && "IllegalStateException" in t && "Save" in t)
        assertFalse("no trace on screen", "at dev.kuntal" in t)
    }
}
