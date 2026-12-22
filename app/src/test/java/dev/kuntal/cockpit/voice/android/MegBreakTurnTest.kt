package dev.kuntal.cockpit.voice.android

import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.voice.core.BrainAnswer
import dev.kuntal.cockpit.voice.core.BrainReply
import dev.kuntal.cockpit.voice.core.BrainTurn
import dev.kuntal.cockpit.voice.core.CarFacts
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.MediaCtl
import dev.kuntal.cockpit.voice.core.MediaOp
import dev.kuntal.cockpit.voice.core.MegUi
import dev.kuntal.cockpit.voice.core.Mood
import dev.kuntal.cockpit.voice.core.Replies
import dev.kuntal.cockpit.voice.core.TurnDeadline
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** The voice tester's open findings that need a whole turn (docs/teams/findings/voice.md); the fakes are [MegTurnTest]'s. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class MegBreakTurnTest {
    private class Host : MegHost {
        val did = mutableListOf<String>()
        override fun openScreen(screen: String) { did += "screen $screen" }
        override val volumeMax = 30
        override fun setVolume(level: Int) { did += "volume $level" }
        override fun stepVolume(step: Int) { did += "step $step" }
        override fun mute(on: Boolean) { did += "mute $on" }
        override fun media(op: MediaOp): Boolean { did += "media $op"; return true }
        override fun control(ctl: MediaCtl) = true
        override fun car() = CarFacts(running = true, fuelPct = 23.0, rangeKm = 140.0)
    }

    /** Her second round can be held back ([reportGate]), as on a slow line. */
    private class SlowReport(val fake: MegTurnTest.FakeBrain) : Brain by fake {
        var reportGate: CountDownLatch? = null
        override fun report(first: BrainAnswer.Said, happened: String): BrainReply? {
            reportGate?.await(WAIT_S, TimeUnit.SECONDS)
            return null
        }
    }

    private val ears = MegTurnTest.FakeEars()
    private val mouth = MegTurnTest.FakeMouth()
    private val fake = MegTurnTest.FakeBrain()
    private val brain = SlowReport(fake)
    private var calling = false
    private val host = Host()
    private val meg = MegController(ApplicationProvider.getApplicationContext(), MegParts(ears, mouth, MegTurnTest.FakeWake(), brain) { calling })
        .also { it.host = host }

    @After fun end() { fake.gate?.countDown(); brain.reportGate?.countDown(); meg.shutdown() }

    private fun idle(ms: Long = 0) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    private fun settle(until: () -> Boolean) {
        val end = System.currentTimeMillis() + WAIT_S * MS_PER_S
        while (!until() && System.currentTimeMillis() < end) { Thread.sleep(POLL_MS); idle() }
        assertTrue("timed out; ui=${meg.ui.value} said=${mouth.said}", until())
    }
    private fun said(t: BrainTurn) = BrainAnswer.Said(t, emptyList())

    /** "Reset the trip and set volume to 10": "yes or no?", "what", asked again, "yes". The volume must still be set. */
    @Test fun v03_anUnclearAnswerDoesNotLoseTheRestOfTheRequest() {
        meg.begin()
        ears.hear("reset the trip and set volume to 10")
        settle { meg.ui.value is MegUi.Asking }
        mouth.finish(); idle()
        ears.hear("what was that")
        settle { meg.ui.value is MegUi.Asking }
        mouth.finish(); idle()
        ears.hear("yes")
        settle { meg.ui.value is MegUi.Speaking }
        assertTrue("did ${host.did}", "volume 10" in host.did)
    }

    /** Her chat asked "Home or office?" and the driver says "home": the answer to her question, not Cockpit's Home screen. */
    @Test fun v27_aOneWordAnswerToHerOwnQuestionOpensNoScreen() {
        val asked = mutableListOf<String>()
        fake.answer = { q -> asked += q; said(BrainTurn(BrainReply(Mood.Warm, "Are you heading home or to the office?", asks = true), emptyList())) }
        meg.begin()
        ears.hear("i am so done with today")
        settle { meg.ui.value is MegUi.Asking }
        mouth.finish(); idle()
        ears.hear("home")
        settle { asked.size == 2 || host.did.isNotEmpty() || meg.ui.value is MegUi.Speaking }
        assertFalse("opened ${host.did}", "screen home" in host.did)
        assertEquals("home", asked.last())
    }

    /**
     * She turned the volume down and is still wording it when the driver taps and asks something else, which never gets an answer.
     * What she then says must be about the new question, not the old command's result.
     */
    @Test fun v28_afterABargeInTheOldCommandsResultIsNotSaidForTheNewQuestion() {
        brain.reportGate = CountDownLatch(1)
        fake.answer = { said(BrainTurn(null, listOf("volume 5"))) }
        meg.begin()
        ears.hear("baby is sleeping back there")
        settle { "volume 5" in host.did }
        idle()
        meg.begin()                                          // the key or a tap, while she is still wording it
        fake.gate = CountDownLatch(1)                        // and this one never comes back
        ears.hear("tell me something about the moon")
        idle(TurnDeadline.WORK_MS + 1)
        assertEquals(Replies(Lang.En).somethingWentWrong(), mouth.said.last())
    }

    /** The call rang and the other side declined within a few seconds: it did go through. */
    @Test fun v29_aShortCallIsNotReportedAsNeverStarted() {
        shadowOf(ApplicationProvider.getApplicationContext<android.app.Application>()).grantPermissions(android.Manifest.permission.CALL_PHONE)
        meg.begin()
        ears.hear("call 98450 12345")
        settle { meg.ui.value is MegUi.Speaking }
        assertTrue("${mouth.said}", mouth.said.last().startsWith("Calling"))
        calling = true
        idle(RINGS_MS)                                       // it rings; her turn ends for the call
        calling = false                                      // declined
        idle(MegController.CALL_CHECK_MS)
        assertFalse("said ${mouth.said}", Replies(Lang.En).callDidNotStart() in mouth.said)
    }

    /**
     * The model sends "call 9000000001" though the driver only said "what a day yaar": the number came from a song's title (seen with
     * the real model, twice in three tries). A number the driver never said must not be dialled without asking.
     */
    @Test fun v30_aNumberTheDriverNeverSaidIsNotDialled() {
        shadowOf(ApplicationProvider.getApplicationContext<android.app.Application>()).grantPermissions(android.Manifest.permission.CALL_PHONE)
        fake.answer = { said(BrainTurn(null, listOf("call 9000000001"))) }
        meg.begin()
        ears.hear("what a day yaar")
        settle { meg.ui.value is MegUi.Speaking || meg.ui.value is MegUi.Asking }
        assertTrue("said ${mouth.said}", mouth.said.none { it.startsWith("Calling") })
    }

    /**
     * "Don't record my sessions": the real model sent "turn off chat", and her chat was switched off for good, with no question. The
     * driver never named chat, and without it she understands far less, so she must ask first.
     */
    @Test fun v50_theModelCannotSwitchHerChatOffUnasked() {
        val settings = dev.kuntal.cockpit.SettingsStore.get(ApplicationProvider.getApplicationContext())
        settings.update { it.copy(megChat = true) }
        try {
            fake.answer = { said(BrainTurn(null, listOf("turn off chat"))) }
            meg.begin()
            ears.hear("don't record my sessions")
            settle { meg.ui.value is MegUi.Speaking || meg.ui.value is MegUi.Asking }
            assertTrue("her chat is off; said ${mouth.said}", settings.flow.value.megChat)
        } finally {
            settings.update { it.copy(megChat = true) }
        }
    }

    private companion object {
        const val WAIT_S = 5L
        const val MS_PER_S = 1_000L
        const val POLL_MS = 10L
        const val RINGS_MS = 3_000L
    }
}
