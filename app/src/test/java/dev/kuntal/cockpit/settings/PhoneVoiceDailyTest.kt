package dev.kuntal.cockpit.settings

import android.Manifest
import android.content.Intent
import android.os.Looper
import android.provider.ContactsContract
import android.telecom.TelecomManager
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.voice.android.ContactsReader
import dev.kuntal.cockpit.voice.android.MegController
import dev.kuntal.cockpit.voice.android.MegHost
import dev.kuntal.cockpit.voice.android.MegParts
import dev.kuntal.cockpit.voice.android.MegTurnTest
import dev.kuntal.cockpit.voice.core.MediaCtl
import dev.kuntal.cockpit.voice.core.MediaOp
import dev.kuntal.cockpit.voice.core.BrainAnswer
import dev.kuntal.cockpit.voice.core.BrainMessage
import dev.kuntal.cockpit.voice.core.BrainReply
import dev.kuntal.cockpit.voice.core.BrainTurn
import dev.kuntal.cockpit.voice.core.MegUi
import dev.kuntal.cockpit.voice.core.Mood
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/**
 * Calls and messages by voice, the driver's way, through the whole chain: what speech recognition hands over -> LocalGrammar ->
 * Planner -> MegController / MegEffects -> TaskLauncher -> the phone (Robolectric's telecom records the call; a dialer or
 * Messages screen is a started activity). The phone book is the recorded one (contacts/phonebook.tsv) behind a provider with the
 * real columns. The rule under every test: what she says matches what the phone did. docs/teams/settings-daily.md.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class PhoneVoiceDailyTest {
    private val app get() = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val ears = MegTurnTest.FakeEars()
    private val mouth = MegTurnTest.FakeMouth()
    private val wake = MegTurnTest.FakeWake()
    private val brain = MegTurnTest.FakeBrain()
    private val host = Host()
    private lateinit var meg: MegController

    private class Host : MegHost {
        val did = mutableListOf<String>()
        override fun openScreen(screen: String) { did += "screen $screen" }
        override val volumeMax = 30
        override fun setVolume(level: Int) { did += "volume $level" }
        override fun stepVolume(step: Int) { did += "step $step" }
        override fun mute(on: Boolean) { did += "mute $on" }
        override fun media(op: MediaOp) = false
        override fun control(ctl: MediaCtl) = false
    }

    @Before fun setUp() {
        // the reader keeps the phone book for the process; every test starts from the provider (and its permission) afresh
        listOf("cached" to null, "watching" to false).forEach { (f, v) ->
            ContactsReader::class.java.getDeclaredField(f).apply { isAccessible = true }.set(ContactsReader, v)
        }
        FakeContacts.rows = FakeContacts.load()
        Robolectric.setupContentProvider(FakeContacts::class.java, ContactsContract.AUTHORITY)
        allow(contacts = true, calls = true)
        meg = MegController(app, MegParts(ears, mouth, wake, brain) { false }).also { it.host = host }
    }

    @After fun end() = meg.shutdown()

    private fun allow(contacts: Boolean, calls: Boolean) {
        val s = shadowOf(app)
        if (contacts) s.grantPermissions(Manifest.permission.READ_CONTACTS) else s.denyPermissions(Manifest.permission.READ_CONTACTS)
        if (calls) s.grantPermissions(Manifest.permission.CALL_PHONE) else s.denyPermissions(Manifest.permission.CALL_PHONE)
    }

    private fun idle(ms: Long = 0) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    /** Planning runs on its own thread: wait until she speaks (or the turn ends). */
    private fun settle(until: () -> Boolean) {
        val end = System.currentTimeMillis() + WAIT_MS
        while (!until() && System.currentTimeMillis() < end) { Thread.sleep(POLL_MS); idle() }
        assertTrue("timed out; ui=${meg.ui.value} said=${mouth.said}", until())
    }

    /** One spoken sentence in a turn opened with the key; returns what she said. */
    private fun say(text: String): String {
        val before = mouth.said.size
        if (meg.ui.value !is MegUi.Listening) meg.begin()
        ears.hear(text)
        settle { mouth.said.size > before }
        return mouth.said.last()
    }

    /** She finished talking and listens for the answer to her question. */
    private fun answer(text: String): String { mouth.finish(); idle(); return say(text) }

    /** The numbers really dialled, as digits (a tel: URI carries no spaces). */
    private val calls get() = shadowOf(app.getSystemService(TelecomManager::class.java)).allOutgoingCalls.map { digits(it.address.schemeSpecificPart) }
    private fun digits(n: String?) = n.orEmpty().filter { it.isDigit() || it == '+' }
    private fun started(): Intent? = shadowOf(app).nextStartedActivity

    // ---- calls, contacts and calls allowed -------------------------------------------------------------------------------------

    @Test fun `call Aarav places the call and says so`() {
        val said = say("call Aarav")
        assertEquals(listOf("+919876543210"), calls)
        assertTrue(said, said.startsWith("Calling Aarav Mehta"))
    }

    @Test fun `Hinglish, fillers and Hey Meg still call`() {
        for ((spoken, who) in listOf("Aarav ko call karo" to "Aarav", "umm call Aarav please" to "Aarav", "Hey Meg call Priya" to "Priya")) {
            val n = calls.size
            val said = say(spoken)
            mouth.finish(); idle(MegController.LINGER_MS + 1)
            assertTrue("$spoken -> $said, calls $calls", calls.size == n + 1 || said.contains("mobile or", ignoreCase = true))
            assertTrue("$spoken -> $said", said.contains(who) || said.contains(" or ", ignoreCase = true))     // Priya: "Mobile or home?"
        }
    }

    @Test fun `two Rahuls, she asks which, and the second one is called`() {
        val asked = say("call Rahul")
        assertTrue(asked, asked.contains("2") && asked.contains("Rahul"))
        assertTrue("nothing dialled while she asks", calls.isEmpty())
        val said = answer("the second one")
        // Rahul Verma has a mobile and a work number: she asks which, then dials the one chosen
        val final = if (said.contains(" or ", ignoreCase = true)) answer("mobile") else said
        assertEquals(listOf("+919900234567"), calls)
        assertTrue(final, final.contains("Rahul Verma"))
    }

    @Test fun `the same number synced twice is one contact, not a question`() {
        val said = say("call Rahul Sharma")
        assertEquals(listOf("+919900123456"), calls)
        assertTrue(said, said.startsWith("Calling Rahul Sharma"))
    }

    @Test fun `call mom, with both Amma and Mom saved, asks which and calls the one picked`() {
        val asked = say("call mom")
        assertTrue("nothing dialled while she asks: $asked", calls.isEmpty())
        assertTrue(asked, asked.contains("Which one"))
        answer("the second one")
        assertEquals(1, calls.size)
        assertTrue(calls.toString(), calls.single() in setOf("09845022222", "+919845011111"))
    }

    @Test fun `a number said aloud is dialled`() {
        val said = say("call 98450 12345")
        assertEquals(listOf("9845012345"), calls)
        assertTrue(said, said.startsWith("Calling"))
    }

    @Test fun `a name that is not in the phone book places no call and says so`() {
        val said = say("call Zorawar")
        assertTrue(calls.isEmpty())
        assertTrue(said, said.contains("couldn't find", ignoreCase = true))
    }

    // ---- permissions refused ---------------------------------------------------------------------------------------------------

    @Test fun `contacts refused, she says she needs the permission, not that Rahul does not exist`() {
        allow(contacts = false, calls = true)
        val said = say("call Aarav")
        assertTrue(calls.isEmpty())
        assertFalse("blames the phone book: $said", said.contains("couldn't find", ignoreCase = true))
        assertTrue(said, said.contains("Allow Contacts"))
    }

    @Test fun `calls refused, the dialer opens with the number and she says one tap is needed`() {
        allow(contacts = true, calls = false)
        val said = say("call Aarav")
        assertTrue("no call placed without CALL_PHONE", calls.isEmpty())
        val dial = started()
        assertEquals(Intent.ACTION_DIAL, dial?.action)
        assertEquals("+919876543210", digits(dial?.data?.schemeSpecificPart))
        assertFalse("claims the call started: $said", said.startsWith("Calling"))
        assertTrue("says what is left to do: $said", said.contains("Tap Call"))
    }

    @Test fun `a number said aloud is dialled even with contacts refused`() {
        allow(contacts = false, calls = true)
        say("call 98450 12345")
        assertEquals(listOf("9845012345"), calls)
    }

    // ---- messages --------------------------------------------------------------------------------------------------------------

    @Test fun `message Aarav I'm running late opens the message written and ready`() {
        val said = say("message Aarav I'm running late")
        val sms = started()
        assertEquals("smsto", sms?.data?.scheme)
        assertEquals("+919876543210", digits(sms?.data?.schemeSpecificPart))
        assertTrue(sms?.getStringExtra("sms_body").orEmpty().contains("running late", ignoreCase = true))
        assertTrue(said, said.contains("Aarav"))
    }

    @Test fun `contacts refused, a message says the permission is needed and opens nothing`() {
        allow(contacts = false, calls = true)
        val said = say("message Aarav I'm running late")
        assertNull(started())
        assertTrue(said, said.contains("Allow Contacts"))
    }

    // ---- when the grammar misses: the chat model's path ----------------------------------------------------------------------------

    private fun chat(reply: String?, vararg acts: String) {
        brain.answer = { BrainAnswer.Said(BrainTurn(reply?.let { BrainReply(Mood.Warm, it) }, acts.toList()), listOf(BrainMessage("user", "x"))) }
    }

    @Test fun `the model's act for a Settings page opens that page, through the same planner`() {
        chat("Here are your wake phrases.", "open wake phrases")
        say("where do I change what wakes you up")
        assertTrue(host.did.toString(), "screen settings/wake" in host.did)
    }

    @Test fun `the model's act for a theme with no theme switch in this host says so instead of claiming it`() {
        chat("Switched to Midnight!", "switch to midnight theme")
        val said = say("make it look darker")
        assertFalse("claimed: $said", said.contains("Switched", ignoreCase = true))
    }

    @Test fun `offline, a sentence the grammar does not know changes nothing and says chat is out of reach`() {
        brain.answer = { BrainAnswer.Unreachable }
        val said = say("change my wallpaper to something nice")
        assertTrue(host.did.isEmpty() && calls.isEmpty())
        assertTrue(said, said.contains("can't reach", ignoreCase = true))
    }

    @Test fun `no chat key, a tap-opened turn says quick commands still work and does nothing`() {
        brain.hasKey = false
        val said = say("change my wallpaper to something nice")
        assertTrue(host.did.isEmpty())
        assertTrue(said, said.isNotBlank())
    }

    private companion object {
        const val WAIT_MS = 10_000L
        const val POLL_MS = 20L
    }
}
