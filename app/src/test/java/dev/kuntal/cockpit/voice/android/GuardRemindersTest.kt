package dev.kuntal.cockpit.voice.android

import android.os.Handler
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.voice.core.Lang
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

/** What the reminders' look, every 15 s on the main thread, does to the disk, and what a disk that refuses does to the driver. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class GuardRemindersTest {
    private val app = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val file = File(app.filesDir, "reminders.tsv")
    private val said = mutableListOf<String>()
    private val book get() = ReminderBook.get(app)
    private val looks = MegReminders(app, Handler(Looper.getMainLooper()), { true }, { s, _ -> said += s })

    @Before fun fresh() { file.deleteRecursively(); ReminderBook.forget() }
    @After fun end() { file.deleteRecursively(); ReminderBook.forget() }

    @Test fun aLookWithNothingDueWritesNothing() {
        looks.look()
        assertFalse("no reminder was ever set: no file", file.exists())
        book.add(System.currentTimeMillis() + 3_600_000L, "call rahul", Lang.En)
        file.setLastModified(OLD)
        repeat(240) { looks.look() }                                 // an hour of looks
        assertEquals("the file was written again with nothing to change", OLD, file.lastModified())
    }

    @Test fun aDiskThatRefusesDoesNotSayItAgainAndAgain() {
        book.add(System.currentTimeMillis() - 1_000L, "call rahul", Lang.En)
        file.delete(); File(file, "in the way").mkdirs()             // from now on no write works
        repeat(4) { looks.look() }
        assertEquals("$said", 1, said.size)
        assertFalse("one that cannot be kept is not said to be set", book.add(System.currentTimeMillis() + 60_000L, "x", Lang.En))
    }

    @Test fun aLineBreakInTheWordsKeepsTheReminder() {
        book.add(System.currentTimeMillis() + 3_600_000L, "call\rrahul\nnow", Lang.En)
        ReminderBook.forget()
        assertEquals("call rahul now", book.all().single().text)
        assertTrue("written whole, nothing left beside it", app.filesDir.list().orEmpty().none { it.endsWith(".tmp") })
    }

    @Test fun aLockedScreenThatHidesThingsShowsNoReminderWords() {
        dev.kuntal.cockpit.CarNotice.post(app, "Reminder", "You asked me to remind you: call rahul.")
        val n = shadowOf(app.getSystemService(android.app.NotificationManager::class.java)).allNotifications.single()
        assertEquals(android.app.Notification.VISIBILITY_PRIVATE, n.visibility)
        val shown = n.publicVersion.extras
        assertEquals("Reminder", shown.getCharSequence(android.app.Notification.EXTRA_TITLE).toString())
        assertEquals(null, shown.getCharSequence(android.app.Notification.EXTRA_TEXT))
    }

    private companion object { const val OLD = 1_600_000_000_000L }
}
