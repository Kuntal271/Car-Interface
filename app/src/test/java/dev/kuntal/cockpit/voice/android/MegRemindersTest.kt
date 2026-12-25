package dev.kuntal.cockpit.voice.android

import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.voice.core.BrainAnswer
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.MediaCtl
import dev.kuntal.cockpit.voice.core.MediaOp
import dev.kuntal.cockpit.voice.core.MegUi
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
import java.time.Duration

/**
 * Timed reminders end to end (backlog 9, meg-daily R1-R6): the words through MegController into the real ReminderBook, and what she
 * says when one comes due, after a turn, and at the next start. The wall clock is real here, so "due" is written into the book.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class MegRemindersTest {
    private class Host : MegHost {
        override fun openScreen(screen: String) = Unit
        override val volumeMax = 30
        override fun setVolume(level: Int) = Unit
        override fun stepVolume(step: Int) = Unit
        override fun mute(on: Boolean) = Unit
        override fun media(op: MediaOp) = true
        override fun control(ctl: MediaCtl) = true
    }

    private val app = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val ears = MegTurnTest.FakeEars()
    private val mouth = MegTurnTest.FakeMouth()
    private val chatted = mutableListOf<String>()
    private val brain = MegTurnTest.FakeBrain().apply { answer = { chatted += it; BrainAnswer.Unreachable } }
    private var calling = false
    private val megs = mutableListOf<MegController>()
    private fun meg() = MegController(app, MegParts(ears, mouth, MegTurnTest.FakeWake(), brain, online = { true }) { calling })
        .also { it.host = Host(); megs += it }
    private val book get() = ReminderBook.get(app)
    private lateinit var meg: MegController

    @Before fun setUp() { book.remove(book.all().map { it.id }); meg = meg() }
    @After fun end() { megs.forEach { it.shutdown() }; book.remove(book.all().map { it.id }) }

    private fun idle(ms: Long = 0) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    private fun say(heard: String): String {
        meg.begin()
        val n = mouth.said.size
        ears.hear(heard)
        val end = System.currentTimeMillis() + WAIT_MS
        while (mouth.said.size <= n && System.currentTimeMillis() < end) { Thread.sleep(POLL_MS); idle() }
        assertTrue("no answer to \"$heard\"; ui=${meg.ui.value}", mouth.said.size > n)
        val s = mouth.said.last()
        mouth.finish(); idle(MegController.LINGER_MS + 1)
        return s
    }

    /** The reminder [id] comes due now ([agoMs] ago). */
    private fun dueNow(id: Long, agoMs: Long = 1_000) {
        val r = book.all().single { it.id == id }
        book.remove(listOf(id))
        book.add(System.currentTimeMillis() - agoMs, r.text, r.lang)
    }

    /** A full or broken disk: she says nothing is set, so nothing may be in the list either, nor be said later. */
    @Test fun aReminderThatCouldNotBeSavedIsNotKept() {
        val inTheWay = java.io.File(app.filesDir, "reminders.tsv.tmp/x").apply { mkdirs() }
        try {
            assertFalse(book.add(System.currentTimeMillis() + 60_000, "call Rahul", Lang.En))
            assertEquals(emptyList<String?>(), book.all().map { it.text })
        } finally {
            inTheWay.parentFile!!.deleteRecursively()
        }
        assertTrue(book.add(System.currentTimeMillis() + 60_000, "call Rahul", Lang.En))
        assertEquals(1, book.all().size)
    }

    /** Storage full: "cancel" could not be written, so it is not said to be done and the reminder stays (guard's review). */
    @Test fun aReminderThatCouldNotBeCancelledIsSaidSo() {
        say("remind me in 20 minutes to call Rahul")
        val inTheWay = java.io.File(app.filesDir, "reminders.tsv.tmp/x").apply { mkdirs() }
        val s = try { say("cancel the reminder") } finally { inTheWay.parentFile!!.deleteRecursively() }
        assertEquals("That reminder couldn't be cancelled on this unit; it's still set.", s)
        assertEquals(listOf("call rahul"), book.all().map { it.text })
    }

    /** The storage is slow: the screen goes on, the look goes on, and she says it is set only once it is. */
    @Test fun aSlowDiskHoldsNeitherTheScreenNorTheLook() {
        val held = java.util.concurrent.CountDownLatch(1)
        ReminderBook.WRITER.execute { held.await(HELD_S, java.util.concurrent.TimeUnit.SECONDS) }
        meg.begin(); ears.hear("remind me in 20 minutes to call Rahul")
        val end = System.currentTimeMillis() + WAIT_MS
        while (book.all().isEmpty() && System.currentTimeMillis() < end) { Thread.sleep(POLL_MS); idle() }
        val t0 = System.nanoTime()
        idle(MegReminders.TICK_MS + 1)
        assertTrue("the main thread waited for the disk", (System.nanoTime() - t0) / 1_000_000_000 < HELD_S - 1)
        assertEquals("not said before it is kept", emptyList<String>(), mouth.said)
        held.countDown()
        while (mouth.said.isEmpty() && System.currentTimeMillis() < end) { Thread.sleep(POLL_MS); idle() }
        assertTrue("${mouth.said}", mouth.said.single().startsWith("In 20 minutes, at "))
    }

    @Test fun setThenSaidWhenDueThenSnoozed() {
        val s = say("remind me in 20 minutes to call Rahul")
        assertTrue(s, s.startsWith("In 20 minutes, at "))
        val r = book.all().single()
        assertEquals("call rahul", r.text)
        assertTrue(r.atMs - System.currentTimeMillis() in 19 * 60_000L..20 * 60_000L)
        dueNow(r.id)
        idle(MegReminders.TICK_MS + 1)
        assertEquals("You asked me to remind you: call rahul.", mouth.said.last())
        assertTrue((meg.ui.value as MegUi.Speaking).alert == "Reminder")
        mouth.finish(); idle(MegController.LINGER_MS + 1)
        val again = say("10 minute baad phir")
        assertTrue(again, "10 minute" in again)
        assertEquals(1, book.all().count { it.saidMs == null && it.text == "call rahul" })
        assertTrue(chatted.isEmpty())
    }

    @Test fun neverOverATurnOrACall() {
        say("remind me in 20 minutes")
        dueNow(book.all().single().id)
        calling = true
        idle(MegReminders.TICK_MS + 1)
        assertFalse("${mouth.said}", mouth.said.any { it.startsWith("It's time") })
        calling = false
        idle(MegReminders.TICK_MS + 1)
        assertEquals("${mouth.said} ${meg.ui.value}", "It's time: you asked me to tell you.", mouth.said.last())
    }

    private fun dueAndSpeaking() {
        say("remind me in 20 minutes to call Rahul")
        dueNow(book.all().single().id)
        idle(MegReminders.TICK_MS + 1)
        assertEquals("You asked me to remind you: call rahul.", mouth.said.last())
        assertEquals(1, timesSaid())
    }
    private fun timesSaid() = mouth.said.count { "asked me to remind you: call rahul" in it }

    /** Night round, M29: a reminder a call cut off is not said yet. */
    @Test fun cutOffByACallItIsSaidOnceMoreAfterIt() {
        dueAndSpeaking()
        calling = true; idle(1_000)
        assertEquals(MegUi.Idle, meg.ui.value)
        idle(60_000)
        assertEquals("not over the call", 1, timesSaid())
        calling = false; idle(MegReminders.TICK_MS + 1)
        assertEquals(2, timesSaid())
        calling = true; idle(1_000); calling = false; idle(60_000)
        assertEquals("once more, not for ever", 2, timesSaid())
    }

    @Test fun endedByTheDriverOrHeardToTheEndItIsNotRepeated() {
        dueAndSpeaking()
        meg.cancel(); idle(60_000)
        assertEquals(1, timesSaid())
        book.remove(book.all().map { it.id }); mouth.said.clear()
        dueAndSpeaking()
        mouth.finish(); calling = true; idle(1_000); calling = false; idle(60_000)
        assertEquals("a call after its last word", 1, timesSaid())
    }

    @Test fun listedAndCancelled() {
        say("remind me at 6 to pick up the cake")
        say("remind me in 30 minutes to call Rahul")
        val list = say("what are my reminders")
        assertTrue(list, list.startsWith("Your reminders: ") && "call rahul" in list && "pick up the cake" in list)
        assertTrue(say("cancel the reminder").startsWith("Which one?"))
        assertEquals("Cancelled: pick up the cake.", say("cancel the cake one"))
        assertEquals(listOf("call rahul"), book.all().map { it.text })
    }

    @Test fun aRestartSaysWhatCameDueWhileOffAndDropsTheVeryLate() {
        book.add(System.currentTimeMillis() - 3_600_000L, "pick up the cake", Lang.En)
        book.add(System.currentTimeMillis() - 13 * 3_600_000L, "old one", Lang.En)
        meg.shutdown()
        meg = meg()                                                  // the next start
        idle(MegReminders.TICK_MS + 1)
        val s = mouth.said.last()
        assertTrue(s, s.startsWith("At ") && s.endsWith("you asked me to remind you: pick up the cake."))
        assertTrue(book.all().single { it.text == "old one" }.missed)
        assertFalse(mouth.said.any { "old one" in it })
    }

    /** No screen hosts her: the car alerts' notification, so it is never silent while the process lives (the lead's list, 1). */
    @Test fun withNoScreenItIsANotification() {
        say("remind me in 20 minutes to call Rahul")
        dueNow(book.all().single().id)
        meg.host = null
        val said = mouth.said.size
        idle(MegReminders.TICK_MS + 1)
        val nm = app.getSystemService(android.app.NotificationManager::class.java)
        val posted = shadowOf(nm).allNotifications.map { it.extras.getCharSequence(android.app.Notification.EXTRA_TEXT).toString() }
        assertTrue("$posted", posted.any { "call rahul" in it })
        assertEquals("nothing spoken without a screen", said, mouth.said.size)
        assertTrue(book.all().single().saidMs != null)
    }

    @Test fun noTimeAsksWhen() {
        assertEquals("When?", say("remind me to call Rahul").also { meg.begin(answering = true) })
    }

    private companion object {
        const val WAIT_MS = 5_000L
        const val POLL_MS = 10L
        const val HELD_S = 4L
    }
}
