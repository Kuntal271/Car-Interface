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
import dev.kuntal.cockpit.voice.core.MegHarness
import dev.kuntal.cockpit.voice.core.MegUi
import dev.kuntal.cockpit.voice.core.Mood
import dev.kuntal.cockpit.voice.core.ScreenAct
import dev.kuntal.cockpit.voice.core.ScreenFixtures
import dev.kuntal.cockpit.voice.core.ScreenPrefs
import dev.kuntal.cockpit.voice.core.ScreenRuns
import dev.kuntal.cockpit.voice.core.ScriptBrain
import dev.kuntal.cockpit.voice.core.StepChoice
import dev.kuntal.cockpit.voice.core.field
import dev.kuntal.cockpit.voice.core.id
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Screen control inside real Meg turns (MegController + MegScreen) with fake ears, voice, chat and screen: the chat chooses a screen
 * task, she says "On it" and the turn ends, the run asks its yes as a turn of its own, "Meg, stop" stops it mid-run, and her last
 * words come from what the run reported. Recorded screens from app/src/test/resources/screens.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class MegScreenTurnTest {
    private class Host : MegHost {
        var speed: Double? = null
        var front = false
        override fun openScreen(screen: String) = Unit
        override val volumeMax = 30
        override fun setVolume(level: Int) = Unit
        override fun stepVolume(step: Int) = Unit
        override fun mute(on: Boolean) = Unit
        override fun media(op: MediaOp) = true
        override fun control(ctl: MediaCtl) = true
        override val inFront get() = front
        override val speedKmh get() = speed
        override val cockpitScreen get() = "the Drive screen is open: 42 km/h, 2100 rpm."
        override val cockpitSettings get() = "theme Midnight; speed in km/h."
    }

    private class Brain2 : Brain {
        override var hasKey = true
        var answer: (String) -> BrainAnswer = { BrainAnswer.Unreachable }
        var retold: (String) -> BrainReply? = { null }
        val happened = mutableListOf<String>()
        @Volatile var facts: BrainFacts? = null
        override fun ask(facts: BrainFacts, said: String, nowMs: Long): BrainAnswer { this.facts = facts; return answer(said) }
        override fun report(first: BrainAnswer.Said, happened: String): BrainReply? { this.happened += happened; return retold(happened) }
        override fun remember(said: String, meg: String, nowMs: Long) = Unit
        override fun cancel() = Unit
    }

    private val chats = ScreenFixtures.look("whatsapp_chats")
    private val chat = ScreenFixtures.look("whatsapp_chat_rahul")
    private val typed = ScreenFixtures.look("whatsapp_chat_rahul_typed")
    private val sent = ScreenFixtures.look("whatsapp_chat_rahul_sent")
    private val maps = ScreenFixtures.look("maps_navigating")

    private val ears = MegTurnTest.FakeEars()
    private val mouth = MegTurnTest.FakeMouth()
    private val wake = MegTurnTest.FakeWake()
    private val brain = Brain2()
    private val host = Host()
    private var hands: FakeHands? = null
    private var prefs = ScreenPrefs()
    /** Hands in place of [hands]: a look that takes as long as a test wants. */
    private var slow: dev.kuntal.cockpit.voice.core.ScreenHands? = null
    @Volatile private var thinking: CountDownLatch? = null

    private val stepBrain = ScriptBrain { c ->
        thinking?.await(WAIT_S, TimeUnit.SECONDS)
        when (c.look) {
            chats -> StepChoice.Act(ScreenAct.Tap(chats.id("Rahul")))
            chat -> StepChoice.Act(ScreenAct.Type(chat.field(), "running late"))
            typed -> StepChoice.Act(ScreenAct.Tap(typed.id("Send")))
            sent -> StepChoice.Done("Sent.")
            else -> StepChoice.GiveUp("unexpected screen")
        }
    }

    private val meg by lazy {
        val screen = ScreenParts(hands = { slow ?: hands }, prefs = { prefs }, brain = stepBrain, hasKey = { true },
            apps = { if (it.equals("WhatsApp", true)) "com.whatsapp" else null }, appName = { "WhatsApp" })
        MegController(ApplicationProvider.getApplicationContext(), MegParts(ears, mouth, wake, brain, screen = screen, online = { true }) { false })
            .also { it.host = host }
    }

    @Before fun fresh() { ScreenRuns.show(null); ScreenRuns.takeStop() }
    @After fun end() = meg.shutdown()

    private fun idle(ms: Long = 0) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    private fun settle(what: String, until: () -> Boolean) {
        val end = System.currentTimeMillis() + WAIT_S * MS_PER_S
        while (!until() && System.currentTimeMillis() < end) { Thread.sleep(POLL_MS); idle(POLL_MS) }
        assertTrue("timed out waiting for $what; ui=${meg.ui.value} said=${mouth.said}", until())
    }

    private fun chatSends(vararg commands: String) {
        brain.answer = { BrainAnswer.Said(BrainTurn(null, commands.toList()), listOf(BrainMessage("user", it))) }
    }

    private fun whatsApp() = FakeHands(chats).tap(chats, "Rahul", chat).type(chat, typed).tap(typed, "Send", sent)

    @Test fun theChatsScreenTaskRunsAsksItsYesAsATurnAndEndsOnWhatReallyHappened() {
        hands = whatsApp()
        chatSends("in WhatsApp: reply to Rahul saying running late")
        meg.inject("yaar Rahul ko whatsapp pe reply kar do ki running late hoon")
        settle("on it") { mouth.said.isNotEmpty() }
        assertTrue(mouth.said[0], mouth.said[0].contains("WhatsApp"))
        mouth.finish()
        settle("her question") { mouth.said.size >= 2 }
        assertEquals("Rahul ko 'running late' bhej doon?", mouth.said[1])
        assertEquals("Send has not reached the screen before the yes", 2, hands!!.acts.size)
        assertTrue(meg.ui.value is MegUi.Asking)
        mouth.finish(); idle()
        assertTrue("she listens for the answer", ears.open)
        ears.hear("haan bhej do"); idle()
        settle("the run's last words") { mouth.said.size >= 3 }
        assertEquals(3, hands!!.acts.size)
        assertTrue(hands!!.acts.last() is ScreenAct.Tap)
        assertTrue(brain.happened.last(), brain.happened.last().contains("tapped Send"))
        assertEquals("WhatsApp mein ho gaya.", mouth.said[2])         // the second round did not answer: her own line
        mouth.finish(); idle(MegController.LINGER_MS + 1)
        assertEquals(MegUi.Idle, meg.ui.value)
        assertNull(ScreenRuns.run.value)
    }

    @Test fun aNoToHerQuestionLeavesItUnsent() {
        hands = whatsApp()
        chatSends("in WhatsApp: reply to Rahul saying running late")
        meg.inject("reply to Rahul on whatsapp saying running late")
        settle("on it") { mouth.said.isNotEmpty() }
        mouth.finish()
        settle("her question") { mouth.said.size >= 2 }
        assertEquals("Send 'running late' to Rahul?", mouth.said[1])
        mouth.finish(); idle()
        ears.hear("no don't"); idle()
        settle("the run's last words") { mouth.said.size >= 3 }
        assertEquals("Okay, I didn't.", mouth.said[2])
        assertEquals(2, hands!!.acts.size)
    }

    @Test fun megStopMidRunStopsItBeforeTheNextAct() {
        hands = whatsApp()
        chatSends("in WhatsApp: reply to Rahul saying running late")
        thinking = CountDownLatch(1)
        meg.inject("reply to Rahul on whatsapp saying running late")
        settle("on it") { mouth.said.isNotEmpty() }
        mouth.finish(); idle(MegController.LINGER_MS + 1)
        assertEquals(MegUi.Idle, meg.ui.value)
        assertTrue("the wake word is back during the run", wake.listening)
        meg.inject("Meg stop")
        settle("stopping") { mouth.said.size >= 2 }
        assertEquals("Stopping.", mouth.said[1])
        mouth.finish(); idle(MegController.LINGER_MS + 1)
        thinking!!.countDown()
        settle("the run's last words") { mouth.said.size >= 3 }
        assertTrue(mouth.said[2], mouth.said[2].startsWith("Okay, stopped."))
        assertTrue("nothing was done after the stop", hands!!.acts.isEmpty())
    }

    /** Night M48: a message or a title made her chat start a run nobody asked for. */
    @Test fun aScreenTaskNobodyAskedForWaitsForAYesAndThenRuns() {
        hands = whatsApp()
        chatSends("in WhatsApp: reply to Rahul saying running late")
        meg.inject("tell me something about this singer yaar")
        settle("her question") { mouth.said.isNotEmpty() }
        assertEquals("In WhatsApp: reply to Rahul saying running late? You didn't ask for that.", mouth.said[0])
        assertTrue(hands!!.acts.isEmpty())
        mouth.finish(); idle()
        ears.hear("yes"); idle()
        settle("on it") { mouth.said.size >= 2 }
        assertTrue(mouth.said[1], mouth.said[1].contains("WhatsApp"))
        mouth.finish()
        settle("the run's own question") { hands!!.acts.size == 2 && mouth.said.size >= 3 }
        assertEquals("Send 'running late' to Rahul?", mouth.said[2])
    }

    /** Night M31: the overlay's Stop only set a flag, and the run waited out the 20 s of her question. */
    @Test fun theStopButtonDuringHerQuestionEndsItAtOnce() {
        hands = whatsApp()
        chatSends("in WhatsApp: reply to Rahul saying running late")
        meg.inject("reply to Rahul on whatsapp saying running late")
        settle("on it") { mouth.said.isNotEmpty() }
        mouth.finish()
        settle("her question") { mouth.said.size >= 2 }
        mouth.finish(); idle()
        assertTrue("she listens for the answer", ears.open)
        val t0 = System.nanoTime()
        ScreenRuns.stop()
        settle("the run's last words") { mouth.said.size >= 3 }
        assertTrue("within a second or two, not after the question's 20 s", (System.nanoTime() - t0) / 1_000_000_000 < 5)
        assertTrue(mouth.said[2], mouth.said[2].startsWith("Okay, stopped."))
        assertFalse("the question's microphone is closed", ears.open)
        assertEquals("nothing sent", 2, hands!!.acts.size)
        assertNull("nothing left to stop", ScreenRuns.onStop)
    }

    @Test fun withNoAccessibilityServiceSheSaysScreenControlIsOff() {
        hands = null
        chatSends("on screen: play the next video")
        meg.inject("next video chala do screen pe")
        settle("her answer") { mouth.said.isNotEmpty() }
        assertTrue(mouth.said[0], mouth.said[0].contains("Screen control"))
    }

    @Test fun parkedOnlyWhileMovingIsRefusedInOneLine() {
        hands = whatsApp()
        prefs = ScreenPrefs(whileMoving = false)
        host.speed = 40.0
        chatSends("in WhatsApp: reply to Rahul saying running late")
        meg.inject("reply to Rahul on whatsapp saying running late")
        settle("on it") { mouth.said.isNotEmpty() }
        mouth.finish()
        settle("the refusal") { mouth.said.size >= 2 }
        assertEquals("I only work the screen when we're parked. You can change that in my settings.", mouth.said[1])
        assertTrue(hands!!.acts.isEmpty())
    }

    @Test fun readTheScreenGoesBackToTheChatWithWhatTheScreenShows() {
        hands = FakeHands(maps)
        chatSends("read the screen")
        brain.retold = { BrainReply(Mood.Warm, "About 18 minutes left, 7.2 km to go.") }
        meg.inject("kitna time bacha hai maps mein")
        settle("her answer") { mouth.said.isNotEmpty() }
        assertEquals("About 18 minutes left, 7.2 km to go.", mouth.said[0])
        assertTrue(brain.happened.last().contains("18 min"))
        assertTrue(hands!!.acts.isEmpty())
    }

    /** A look waited behind the run for minutes, and its answer came over whatever the driver was doing then. */
    @Test fun askedAboutTheScreenDuringARunSheSaysSheIsBusyAtOnce() {
        hands = whatsApp()
        chatSends("in WhatsApp: reply to Rahul saying running late")
        thinking = CountDownLatch(1)
        meg.inject("reply to Rahul on whatsapp saying running late")
        settle("on it") { mouth.said.isNotEmpty() }
        mouth.finish(); idle(MegController.LINGER_MS + 1)
        chatSends("read the screen")
        meg.inject("what's on the screen")
        settle("her answer") { mouth.said.size >= 2 }
        assertEquals("I'm still on the last one. Say stop first.", mouth.said[1])
        mouth.finish(); idle(MegController.LINGER_MS + 1)
        thinking!!.countDown()
        settle("the run's own question") { mouth.said.size >= 3 }
        assertEquals("Send 'running late' to Rahul?", mouth.said[2])
        assertTrue("${brain.happened}", brain.happened.none { it.startsWith("The screen shows") })
    }

    @Test fun aLookThatEndsAfterSheWasClosedIsToldToNobody() {
        val gate = CountDownLatch(1)
        val looking = CountDownLatch(1)
        val real = FakeHands(maps)
        slow = object : dev.kuntal.cockpit.voice.core.ScreenHands by real {
            override fun look(): dev.kuntal.cockpit.voice.core.ScreenLook? { looking.countDown(); gate.await(WAIT_S, TimeUnit.SECONDS); return real.look() }
        }
        chatSends("read the screen")
        brain.retold = { BrainReply(Mood.Warm, "About 18 minutes left.") }
        meg.inject("kitna time bacha hai maps mein")
        settle("the look") { looking.count == 0L }
        meg.cancel(); idle()
        gate.countDown()
        val end = System.currentTimeMillis() + 500
        while (System.currentTimeMillis() < end) { Thread.sleep(POLL_MS); idle() }
        assertEquals(MegUi.Idle, meg.ui.value)
        assertTrue("${mouth.said} ${brain.happened}", mouth.said.isEmpty() && brain.happened.isEmpty())
    }

    @Test fun cockpitsOwnScreenAndSettingsAreInHerFacts() {
        host.front = true
        brain.answer = { BrainAnswer.Said(BrainTurn(BrainReply(Mood.Warm, "Midnight."), emptyList()), emptyList()) }
        meg.inject("do you like how my screen looks")         // "which theme is on" is answered without the chat now (ThemeTalk)
        settle("her answer") { mouth.said.isNotEmpty() }
        val facts = brain.facts!!
        assertTrue(facts.cockpit, facts.cockpit.contains("Drive screen"))
        assertTrue(facts.cockpit.contains("theme Midnight"))
        assertTrue(MegHarness.facts(facts).contains("theme Midnight"))
    }

    @Test fun cockpitsScreenIsLeftOutWhenTheAppIsBehind() {
        host.front = false
        brain.answer = { BrainAnswer.Said(BrainTurn(BrainReply(Mood.Warm, "Hi."), emptyList()), emptyList()) }
        meg.inject("hello there how are you")
        settle("her answer") { mouth.said.isNotEmpty() }
        assertFalse(brain.facts!!.cockpit.contains("Drive screen"))
    }

    private companion object {
        const val WAIT_S = 10L
        const val MS_PER_S = 1000L
        const val POLL_MS = 20L
    }
}
