package dev.kuntal.cockpit.voice.android

import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.voice.core.BrainAnswer
import dev.kuntal.cockpit.voice.core.BrainFacts
import dev.kuntal.cockpit.voice.core.BrainMessage
import dev.kuntal.cockpit.voice.core.BrainReply
import dev.kuntal.cockpit.voice.core.BrainTurn
import dev.kuntal.cockpit.voice.core.FakeHands
import dev.kuntal.cockpit.voice.core.MediaCtl
import dev.kuntal.cockpit.voice.core.MediaOp
import dev.kuntal.cockpit.voice.core.Mood
import dev.kuntal.cockpit.voice.core.ScreenFixtures
import dev.kuntal.cockpit.voice.core.ScreenHands
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/**
 * Meg's screen control takes its hands from the shell's host (MegHost.screen, the accessibility service): with no ScreenParts
 * injected, as in the app, "screen pe kya hai" reads the app in front through the host's hands, and with none she says screen
 * control is off. No network: the chat is a fake that picks "read the screen", and the run only looks.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class MegHandsWiringTest {
    private class Host(override val screen: ScreenHands?) : MegHost {
        override fun openScreen(screen: String) = Unit
        override val volumeMax = 30
        override fun setVolume(level: Int) = Unit
        override fun stepVolume(step: Int) = Unit
        override fun mute(on: Boolean) = Unit
        override fun media(op: MediaOp) = true
        override fun control(ctl: MediaCtl) = true
        override val inFront get() = false                    // the app in front is WhatsApp, not Cockpit
    }

    private class Chat : Brain {
        override var hasKey = true
        val happened = mutableListOf<String>()
        override fun ask(facts: BrainFacts, said: String, nowMs: Long): BrainAnswer =
            BrainAnswer.Said(BrainTurn(null, listOf("read the screen")), listOf(BrainMessage("user", said)))
        override fun report(first: BrainAnswer.Said, happened: String): BrainReply? { this.happened += happened; return BrainReply(Mood.Calm, "Rahul's chat is open.") }
        override fun remember(said: String, meg: String, nowMs: Long) = Unit
        override fun cancel() = Unit
    }

    private val ears = MegTurnTest.FakeEars()
    private val mouth = MegTurnTest.FakeMouth()
    private val chat = Chat()
    private var meg: MegController? = null

    private fun meg(host: MegHost): MegController =
        MegController(ApplicationProvider.getApplicationContext(), MegParts(ears, mouth, MegTurnTest.FakeWake(), chat, online = { true }) { false })
            .also { it.host = host; meg = it }

    @After fun end() { meg?.shutdown() }

    private fun settle(until: () -> Boolean) {
        val end = System.currentTimeMillis() + WAIT_MS
        while (!until() && System.currentTimeMillis() < end) { Thread.sleep(POLL_MS); shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(POLL_MS)) }
    }

    @Test fun theHostsHandsReachHerScreenControl() {
        val hands = FakeHands(ScreenFixtures.look("whatsapp_chat_rahul"))
        meg(Host(hands)).inject("screen pe kya hai")
        settle { mouth.said.isNotEmpty() }
        assertTrue("she looked through the host's hands: ${hands.looks}", hands.looks > 0)
        assertTrue("what she read went to the chat: ${chat.happened}", chat.happened.any { it.startsWith("The screen shows") })
        assertEquals("Rahul's chat is open.", mouth.said.last())
    }

    @Test fun withNoHandsSheSaysScreenControlIsOffAndReadsNothing() {
        meg(Host(null)).inject("screen pe kya hai")
        settle { mouth.said.isNotEmpty() }
        assertTrue("nothing was read: ${chat.happened}", chat.happened.none { it.startsWith("The screen shows") })
    }

    private companion object {
        const val WAIT_MS = 5_000L
        const val POLL_MS = 20L
    }
}
