package dev.kuntal.cockpit.settings

import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.data.FileMemoStore
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.testing.ComposeMain
import dev.kuntal.cockpit.ui.screens.MegHooks
import dev.kuntal.cockpit.ui.screens.MegPage
import dev.kuntal.cockpit.ui.screens.NotesPage
import dev.kuntal.cockpit.ui.theme.DesignCanvas
import dev.kuntal.cockpit.voice.android.HeldDisk
import dev.kuntal.cockpit.voice.android.ReminderBook
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.SilencedMic
import dev.kuntal.cockpit.voice.core.WakeCheck
import dev.kuntal.cockpit.voice.core.speech.HearingNow
import dev.kuntal.cockpit.voice.core.speech.HearingStatus
import java.io.File
import java.time.Duration
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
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

/** Settings > Meg and its notes page say what is true now, not when the page was opened, and do what their buttons say. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = "w1280dp-h800dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MegPageNowTest {
    private val app = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val notes = FileMemoStore(File(app.filesDir, "page-notes.tsv"))
    private lateinit var shown: ActivityController<ComponentActivity>
    private val probe = HearingStatus.probe

    @Before fun fresh() { File(app.filesDir, "reminders.tsv").delete(); ReminderBook.forget() }
    @After fun end() { if (::shown.isInitialized) runCatching { shown.destroy() }; HearingStatus.probe = probe; ReminderBook.forget() }

    private fun show(page: @Composable () -> Unit) {
        ComposeMain.unstick()
        shown = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        shown.get().setContent { DesignCanvas { page() } }
        idle()
    }
    private fun idle(ms: Long = 500) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    private val texts get() = screenText(shown.get().window.decorView)

    private fun tap(label: String) = press(textNodes(shown.get().window.decorView).first { it.first == label }.second.boundsInRoot.center)

    /** The first control with only a spoken [label]. */
    private fun tapIcon(label: String) {
        fun hit(n: SemanticsNode): SemanticsNode? =
            n.takeIf { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(label) == true } ?: n.children.firstNotNullOfOrNull(::hit)
        fun find(v: View): SemanticsNode? = (v as? ViewRootForTest)?.let { hit(it.semanticsOwner.unmergedRootSemanticsNode) }
            ?: (v as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { find(g.getChildAt(it)) } }
        press(find(shown.get().window.decorView)!!.boundsInRoot.center)
    }

    private fun press(c: Offset) {
        val v = shown.get().window.decorView
        val t = SystemClock.uptimeMillis()
        for (act in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            MotionEvent.obtain(t, t + 50, act, c.x, c.y, 0).also { v.dispatchTouchEvent(it); it.recycle() }
        }
        idle(100)
    }

    /** Words heard before the microphone was taken hid the reason she is deaf. */
    @Test fun aSilencedMicrophoneIsSaidOverTheWordsLastHeard() {
        val wake = MutableStateFlow(WakeCheck("listening", heard = "hey mag"))
        show { MegPage(Settings(), {}, MegHooks(null, wake, {})) {} }
        assertTrue("$texts", texts.any { "hey mag" in it })
        wake.value = wake.value.copy(status = SilencedMic.STATUS)
        idle()
        assertTrue("$texts", texts.any { it.startsWith("Microphone silenced") } && "Try again \u203A" in texts)
        assertFalse("$texts", texts.any { "hey mag" in it })
    }

    @Test fun noteListFollowsNewNotes() {
        show { NotesPage(MegHooks(notes, null, {})) }
        assertTrue("$texts", texts.any { it.startsWith("Nothing yet.") })
        notes.add("the locker code is 42", 1_000)                      // told to Meg with the page open
        idle()
        assertTrue("$texts", texts.any { "locker code is 42" in it })
        notes.delete(notes.all().map { it.id }.toSet())
        idle()
        assertTrue("forgotten by voice: $texts", texts.any { it.startsWith("Nothing yet.") })
    }

    @Test fun forgetAllForgetsNotesAddedWhileThePageIsOpen() {
        notes.add("the locker code is 42", 1_000)
        show { NotesPage(MegHooks(notes, null, {})) }
        tap("Forget all notes")
        notes.add("the gate code is 7", 2_000)
        idle(100)
        tap("Tap to confirm")
        assertEquals(emptyList<Any>(), notes.all())
    }

    /** Eight wait, six fit: all of them go, the page says how many it does not show, and the tap does not wait for the disk. */
    @Test fun cancelAllRemindersIsAllOfThem() {
        val book = ReminderBook.get(app)
        repeat(8) { book.add(System.currentTimeMillis() + (it + 1) * 3_600_000L, "errand $it", Lang.En) }
        show { NotesPage(MegHooks(notes, null, {})) }
        assertTrue("$texts", "And 2 more" in texts)
        val disk = HeldDisk()
        tap("Cancel all reminders")
        assertEquals(8, book.all().size)
        tap("Tap to confirm")
        assertEquals(emptyList<Any>(), book.all())
        assertFalse("the tap waited for the disk", disk.satOut)
        assertFalse("$texts", texts.any { "errand" in it })
        disk.free()
    }

    @Test fun aReminderCrossedOffGoesAtOnceWithTheDiskBusy() {
        val book = ReminderBook.get(app)
        repeat(2) { book.add(System.currentTimeMillis() + (it + 1) * 3_600_000L, "errand $it", Lang.En) }
        show { NotesPage(MegHooks(notes, null, {})) }
        val disk = HeldDisk()
        tapIcon("Delete reminder")
        assertEquals(listOf("errand 1"), book.all().map { it.text })
        assertFalse("the tap waited for the disk", disk.satOut)
        assertFalse("$texts", texts.any { "errand 0" in it })
        disk.free()
    }

    @Test fun behindAnotherAppTheHearingLineIsNotWorkedOut() {
        var looks = 0
        HearingStatus.probe = { looks++; HearingNow.Online }
        show { MegPage(Settings(), {}, MegHooks(null, null, {})) {} }
        val end = System.currentTimeMillis() + 10_000
        while (looks < 2 && System.currentTimeMillis() < end) { Thread.sleep(20); idle(20) }
        assertTrue("$looks", looks >= 2)
        shown.pause().stop(); idle(100)
        // Pages left open by other test classes look too, every 2 s: what tells is the look at once on the return, which only a page that
        // had stopped looking takes.
        val then = looks
        shown.restart().start().resume(); idle(50)
        assertTrue("no fresh look on the return: it had never stopped", looks > then)
    }
}
