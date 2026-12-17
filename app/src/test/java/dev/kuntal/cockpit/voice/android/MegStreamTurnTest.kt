package dev.kuntal.cockpit.voice.android

import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.voice.core.BrainAnswer
import dev.kuntal.cockpit.voice.core.BrainFacts
import dev.kuntal.cockpit.voice.core.BrainMessage
import dev.kuntal.cockpit.voice.core.BrainReply
import dev.kuntal.cockpit.voice.core.BrainTurn
import dev.kuntal.cockpit.voice.core.MediaCtl
import dev.kuntal.cockpit.voice.core.MediaOp
import dev.kuntal.cockpit.voice.core.MegBrain
import dev.kuntal.cockpit.voice.core.MegUi
import dev.kuntal.cockpit.voice.core.Mood
import dev.kuntal.cockpit.voice.core.StreamHold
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

/**
 * Streamed replies in whole Meg turns: her first sentence is said while the model is still writing, the rest follows on the same
 * voice once the answer is complete, and what she says in all is the reply's text. A barge-in cuts the stream and the voice at once,
 * a line that drops mid-reply ends with her saying so, and a reply that acts says early only what claims nothing. The brain is a
 * fake that streams through the real [StreamHold], fed in small pieces as OpenRouter sends them.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class MegStreamTurnTest {
    /** Streams [raw] in small pieces through a real StreamHold, waiting on [gate] after the first sentence went out. */
    private class StreamBrain : Brain {
        override var hasKey = true
        var raw = ""
        var commands: List<String> = emptyList()
        var dropAfterFirst = false
        var gate: CountDownLatch? = null
        @Volatile var cancels = 0
        val happened = mutableListOf<String>()
        override fun ask(facts: BrainFacts, said: String, nowMs: Long) = BrainAnswer.Unreachable
        override fun ask(facts: BrainFacts, said: String, nowMs: Long, early: (BrainReply) -> Unit): BrainAnswer {
            val hold = StreamHold()
            var first = true
            raw.chunked(PIECE).forEach { piece ->
                hold.text(piece).forEach {
                    early(it)
                    if (first) { first = false; gate?.await(WAIT_S, TimeUnit.SECONDS); if (dropAfterFirst) return BrainAnswer.Unreachable }
                }
            }
            if (commands.isNotEmpty()) hold.acting()
            val end = hold.end()
            return BrainAnswer.Said(BrainTurn(end.full, commands), listOf(BrainMessage("user", said)), hold.spoken)
        }
        override fun report(first: BrainAnswer.Said, happened: String): BrainReply? { this.happened += happened; return null }
        override fun remember(said: String, meg: String, nowMs: Long) = Unit
        override fun cancel() { cancels++ }
    }

    private class Host : MegHost {
        val did = mutableListOf<String>()
        override fun openScreen(screen: String) = Unit
        override val volumeMax = 30
        override val volumeLevel = 12
        override fun setVolume(level: Int) { did += "volume $level" }
        override fun stepVolume(step: Int) { did += "step $step" }
        override fun mute(on: Boolean) = Unit
        override fun media(op: MediaOp) = true
        override fun control(ctl: MediaCtl) = true
    }

    private val ears = MegTurnTest.FakeEars()
    private val mouth = MegTurnTest.FakeMouth()
    private val wake = MegTurnTest.FakeWake()
    private val brain = StreamBrain()
    private val host = Host()
    private val meg = MegController(ApplicationProvider.getApplicationContext(), MegParts(ears, mouth, wake, brain) { false }).also { it.host = host }

    @After fun end() { brain.gate?.countDown(); meg.shutdown() }

    private fun idle(ms: Long = 0) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    private fun settle(what: String, until: () -> Boolean) {
        val end = System.currentTimeMillis() + WAIT_S * MS_PER_S
        while (!until() && System.currentTimeMillis() < end) { Thread.sleep(POLL_MS); idle() }
        assertTrue("timed out waiting for $what; ui=${meg.ui.value} said=${mouth.said}", until())
    }

    private fun spokenAll() = mouth.said.joinToString(" ").replace(Regex("\\s+"), " ").trim()

    @Test fun aJokesFirstSentenceIsSaidWhileTheModelStillWritesAndTheWholeJokeIsSpoken() {
        brain.raw = "[playfully] Why did the auto refuse to go to Koramangala? It heard the parking there costs more than the ride! Haha."
        brain.gate = CountDownLatch(1)
        meg.inject("ek joke sunao yaar")
        settle("her first sentence") { mouth.said.isNotEmpty() }
        assertEquals(listOf("Why did the auto refuse to go to Koramangala?"), mouth.said)
        val ui = meg.ui.value as MegUi.Speaking
        assertEquals("the caption shows what she has said so far", "Why did the auto refuse to go to Koramangala?", ui.says)
        brain.gate!!.countDown()
        idle(); Thread.sleep(POLL_MS * 5); idle()
        assertEquals("nothing more while the first sentence plays", 1, mouth.said.size)
        mouth.finish()
        settle("the second sentence") { mouth.said.size >= 2 }
        assertEquals("It heard the parking there costs more than the ride!", mouth.said[1])
        mouth.finish()
        settle("the end of the reply") { mouth.said.size >= 3 }
        assertEquals("Haha.", mouth.said[2])
        assertEquals(MegBrain.reply(brain.raw)!!.text, spokenAll())
        assertEquals(MegBrain.reply(brain.raw)!!.text, (meg.ui.value as MegUi.Speaking).says)
    }

    @Test fun aTapMidReplyCutsTheStreamAndTheVoiceAtOnce() {
        brain.raw = "[warmly] So the story goes like this. Long ago in Mysore there lived a king who loved filter coffee more than his crown."
        brain.gate = CountDownLatch(1)
        meg.inject("tell me a long story")
        settle("her first sentence") { mouth.said.isNotEmpty() }
        assertTrue(mouth.talking)
        val cancelsBefore = brain.cancels
        meg.begin()                                    // the steering key or a tap: barge-in
        assertFalse("silence at once", mouth.talking)
        assertTrue("the stream is cut", brain.cancels > cancelsBefore)
        assertTrue(meg.ui.value is MegUi.Listening)
        ears.hear("Meg stop"); idle()
        brain.gate!!.countDown()
        Thread.sleep(POLL_MS * 10); idle(MegController.LINGER_MS + 1)
        assertEquals("nothing of the old reply is said after the stop", 1, mouth.said.size)
        assertEquals(MegUi.Idle, meg.ui.value)
    }

    @Test fun aLineThatDropsMidReplyEndsWithHerSayingSo() {
        brain.raw = "[cheerfully] Great question about the monsoon! It usually reaches Bengaluru in early June and stays till September."
        brain.gate = CountDownLatch(1)
        brain.dropAfterFirst = true
        meg.inject("monsoon kab aata hai bangalore mein")
        settle("her first sentence") { mouth.said.isNotEmpty() }
        brain.gate!!.countDown()
        idle()
        mouth.finish()
        settle("the lost line") { mouth.said.size >= 2 }
        assertEquals(MegBrain.lostLine(dev.kuntal.cockpit.voice.core.Lang.Hinglish), mouth.said[1])
        mouth.finish(); idle(MegController.LINGER_MS + 1)
        assertEquals(MegUi.Idle, meg.ui.value)
    }

    @Test fun aReplyThatActsSaysEarlyOnlyWhatClaimsNothingAndTheRestOnce() {
        brain.raw = "[warmly] Let me soften the cabin for you, yaar. I'm lowering the volume a bit."
        brain.commands = listOf("volume down")
        meg.inject("bahut loud hai yaar")
        settle("her words") { mouth.said.isNotEmpty() }
        assertEquals("Let me soften the cabin for you, yaar.", mouth.said[0])
        mouth.finish()
        settle("the rest after acting") { mouth.said.size >= 2 }
        assertTrue("the volume really went down", host.did.isNotEmpty())
        assertFalse("the claim was never said before the act ran", mouth.said[0].contains("lowering"))
        assertEquals(1, mouth.said.count { it.contains("Let me soften") })
    }

    @Test fun aClaimWithNoActIsNeverSaidEarly() {
        brain.raw = "[warmly] Done, maine volume kam kar diya hai."
        meg.inject("thoda dheere karo na")
        settle("her answer") { mouth.said.isNotEmpty() || meg.ui.value == MegUi.Idle }
        assertFalse(mouth.said.toString(), mouth.said.any { it.contains("kam kar diya") })
    }

    private companion object {
        const val PIECE = 4
        const val WAIT_S = 10L
        const val MS_PER_S = 1000L
        const val POLL_MS = 20L
    }
}
