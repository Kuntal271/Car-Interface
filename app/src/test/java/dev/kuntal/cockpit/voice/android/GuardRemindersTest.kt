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

    /** The clock was days off when it was set, and is put right a minute later: "in 20 minutes" is still 20 minutes. */
    @Test fun oneCountedFromNowOutlivesAClockSetRight() {
        val set = System.currentTimeMillis()
        val booted = android.os.SystemClock.elapsedRealtime()
        val at = (set + 20 * MIN).let { if (it % MIN == 0L) it + 1 else it }
        book.add(at, "call rahul", Lang.En)
        var min = 0L
        var off = 0L
        val m = MegReminders(app, Handler(Looper.getMainLooper()), { true }, { s, _ -> said += s }, now = { set + off + min * MIN }, up = { booted + min * MIN })
        m.look()
        off = 400 * ReminderBook.DAY_MS
        for (i in 1L..19) { min = i; m.look() }
        assertEquals("$said", 0, said.size)
        assertFalse(book.all().single().missed)
        min = 21
        repeat(3) { m.look() }
        assertEquals(listOf("You asked me to remind you: call rahul."), said)
    }

    /** One for a clock time that a clock set right by days leaves far behind: the list says so for a day, not for no time at all. */
    @Test fun aMissedOneStaysInTheListForADay() {
        val set = System.currentTimeMillis()
        book.add((set / MIN + 300) * MIN, "call rahul", Lang.En)
        var wall = set + 3 * ReminderBook.DAY_MS
        val m = MegReminders(app, Handler(Looper.getMainLooper()), { true }, { s, _ -> said += s }, now = { wall })
        m.look(); m.look()
        assertTrue("${book.all()}", book.all().single().missed)
        ReminderBook.WRITER.submit { }.get()                         // on disk by then: the write is not waited for in the look
        ReminderBook.forget()                                        // a restart reads the same from the file
        wall += ReminderBook.DAY_MS - MIN; m.look()
        assertTrue(book.all().single().missed)
        wall += 2 * MIN; m.look()
        assertEquals(emptyList<Any>(), book.all())
    }

    /** A tap on the notes page: the row goes at once, whatever the disk does, and comes back when it could not be written. */
    @Test fun aTapDoesNotWaitForTheDiskAndIsUndoneWhenItRefuses() {
        book.add(System.currentTimeMillis() + 3_600_000L, "call rahul", Lang.En)
        val id = book.all().single().id
        val disk = HeldDisk()
        val inTheWay = File(app.filesDir, "reminders.tsv.tmp/x").apply { mkdirs() }
        book.remove(listOf(id), wait = false)
        assertFalse("gone before the disk had its turn", disk.satOut)
        assertEquals(emptyList<Any>(), book.all())
        disk.free()
        repeat(3) { ReminderBook.WRITER.submit { }.get() }
        assertEquals(listOf(id), book.all().map { it.id })
        inTheWay.parentFile!!.deleteRecursively()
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

    private companion object { const val OLD = 1_600_000_000_000L; const val MIN = 60_000L }
}

/** The reminders' disk, busy until [free]. [satOut]: the hold ran to its end, so whoever was to go on without the disk waited for it. */
internal class HeldDisk {
    private val gate = java.util.concurrent.CountDownLatch(1)
    @Volatile var satOut = false
        private set
    init { ReminderBook.WRITER.execute { satOut = !gate.await(HOLD_S, java.util.concurrent.TimeUnit.SECONDS) } }
    fun free() = gate.countDown()
    private companion object { const val HOLD_S = 10L }
}
