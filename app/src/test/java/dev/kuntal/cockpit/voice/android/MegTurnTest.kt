package dev.kuntal.cockpit.voice.android

import android.os.Looper
import android.speech.SpeechRecognizer
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.voice.core.BrainAnswer
import dev.kuntal.cockpit.voice.core.BrainFacts
import dev.kuntal.cockpit.voice.core.BrainMessage
import dev.kuntal.cockpit.voice.core.BrainReply
import dev.kuntal.cockpit.voice.core.BrainTurn
import dev.kuntal.cockpit.voice.core.CarFacts
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.MediaCtl
import dev.kuntal.cockpit.voice.core.MediaOp
import dev.kuntal.cockpit.voice.core.MegCommand
import dev.kuntal.cockpit.voice.core.MegUi
import dev.kuntal.cockpit.voice.core.Mood
import dev.kuntal.cockpit.voice.core.Question
import dev.kuntal.cockpit.voice.core.TurnDeadline
import dev.kuntal.cockpit.voice.core.WakeCheck
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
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
 * Whole Meg turns with fake ears, voice, wake word and brain: every way a turn used to get stuck (a recogniser or voice that never
 * calls back), race (a barge-in during a slow chat answer, a call mid-turn) or disagree with what is shown (cards gone while she
 * waits for "the second one") is replayed here, and must end with the layer gone and "Hey Meg" listening.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class MegTurnTest {
    class FakeEars : Ears {
        init { dev.kuntal.cockpit.data.DriverLang.last = null }          // kept for the process: no test starts in another's language
        override var available = true
        var listens = 0
        private var final: ((String) -> Unit)? = null
        private var error: ((Int) -> Unit)? = null
        override fun listen(onPartial: (String) -> Unit, onFinal: (String) -> Unit, onError: (Int) -> Unit) {
            listens++; final = onFinal; error = onError
        }
        override fun stop() { final = null; error = null }
        fun hear(text: String) { val f = final; stop(); f!!(text) }
        fun fail(code: Int) { val e = error; stop(); e!!(code) }
        val open get() = final != null
    }

    class FakeMouth : Mouth {
        override var hinglish = true
        val said = mutableListOf<String>()
        private var pending: (() -> Unit)? = null
        override fun prepare() = Unit
        override fun speak(text: String, lang: Lang, mood: Mood?, onDone: () -> Unit) { finish(); said += text; pending = onDone }
        override fun stop() = finish()
        override fun shutdown() = finish()
        /** She finished saying it. */
        fun finish() { pending?.let { pending = null; it() } }
        val talking get() = pending != null
    }

    class FakeWake : WakeEar {
        var starts = 0
        var listening = false
        override val check: StateFlow<WakeCheck> = MutableStateFlow(WakeCheck())
        override fun start(now: Boolean) { starts++; listening = true }
        override fun pause() { listening = false }
        override fun shutdown() { listening = false }
    }

    class FakeBrain : Brain {
        override var hasKey = true
        var answer: (String) -> BrainAnswer = { BrainAnswer.Unreachable }
        var retold: (String) -> BrainReply? = { null }
        var gate: CountDownLatch? = null
        val remembered = mutableListOf<Pair<String, String>>()
        val happened = mutableListOf<String>()
        @Volatile var cancels = 0
        override fun ask(facts: BrainFacts, said: String, nowMs: Long): BrainAnswer {
            gate?.await(WAIT_S, TimeUnit.SECONDS)
            return answer(said)
        }
        override fun report(first: BrainAnswer.Said, happened: String): BrainReply? { this.happened += happened; return retold(happened) }
        override fun remember(said: String, meg: String, nowMs: Long) { remembered += said to meg }
        override fun cancel() { cancels++ }
        var gaveUps = 0
        override fun gaveUp() { gaveUps++; cancel() }
    }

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

    private val ears = FakeEars()
    private val mouth = FakeMouth()
    private val wake = FakeWake()
    private val brain = FakeBrain()
    private var calling = false
    private val host = Host()
    private val meg = MegController(ApplicationProvider.getApplicationContext(), MegParts(ears, mouth, wake, brain) { calling }).also { it.host = host }

    @After fun end() = meg.shutdown()

    private fun idle(ms: Long = 0) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    /** Lets the planning and brain threads finish and their answers reach the main thread. */
    private fun settle(until: () -> Boolean) {
        val end = System.currentTimeMillis() + WAIT_S * MS_PER_S
        while (!until() && System.currentTimeMillis() < end) { Thread.sleep(POLL_MS); idle() }
        assertTrue("timed out; ui=${meg.ui.value} said=${mouth.said}", until())
    }

    private val ui get() = meg.ui.value

    @Test fun aRecogniserThatNeverAnswersEndsTheTurnAndHeyMegListensAgain() {
        meg.begin(byVoice = true)
        assertTrue(ui is MegUi.Listening)
        assertFalse(wake.listening)
        idle(TurnDeadline.LISTEN_MS + 1)
        assertEquals(MegUi.Idle, ui)
        assertTrue(wake.listening)
        assertTrue("a voice wake that heard nothing says nothing", mouth.said.isEmpty())
    }

    @Test fun aTapThatHearsNothingAsksOnceThenGivesUp() {
        meg.begin()
        idle(TurnDeadline.LISTEN_MS + 1)
        assertEquals(1, mouth.said.size)                    // "didn't catch that"
        mouth.finish(); idle()
        assertTrue(ui is MegUi.Listening)
        ears.fail(SpeechRecognizer.ERROR_NO_MATCH); idle()
        assertEquals(MegUi.Idle, ui)
        assertEquals(1, mouth.said.size)
    }

    @Test fun aVoiceThatNeverFinishesStillEndsTheTurn() {
        meg.begin()
        ears.hear("volume ten")
        settle { ui is MegUi.Speaking }
        assertTrue(mouth.talking)
        idle(TurnDeadline.ms(ui)!! + 1)
        assertFalse(mouth.talking)
        idle(MegController.LINGER_MS + 1)
        assertEquals(MegUi.Idle, ui)
        assertTrue(wake.listening)
    }

    @Test fun heyMegListensAgainAsSoonAsSheStopsTalkingNotAfterTheCaption() {
        meg.begin()
        ears.hear("volume ten")
        settle { ui is MegUi.Speaking }
        assertFalse(wake.listening)
        mouth.finish(); idle()
        assertTrue("caption still up", ui is MegUi.Speaking)
        assertTrue(wake.listening)
        idle(MegController.LINGER_MS + 1)
        assertEquals(MegUi.Idle, ui)
    }

    @Test fun aSlowChatAnswerNeverHoldsUpTheNextCommand() {
        brain.gate = CountDownLatch(1)
        meg.begin()
        ears.hear("tell me something about the moon")
        idle()
        meg.begin()                                          // barge-in with the key
        assertTrue(brain.cancels > 0)
        ears.hear("volume ten")
        settle { host.did.isNotEmpty() }
        assertEquals(listOf("volume 10"), host.did)
        brain.gate!!.countDown()
    }

    @Test fun aWakeByVoiceWithNoChatKeyStaysQuiet() {
        brain.hasKey = false
        meg.begin(byVoice = true)
        ears.hear("what time is the match tonight")
        idle()
        assertEquals(MegUi.Idle, ui)
        assertTrue(mouth.said.isEmpty())
    }

    @Test fun aWakeByVoiceWhoseRecogniserFailsStaysQuiet() {
        meg.begin(byVoice = true)
        ears.fail(SpeechRecognizer.ERROR_NETWORK); idle()
        assertEquals(MegUi.Idle, ui)
        assertTrue(mouth.said.isEmpty())
    }

    @Test fun theCardsStayWhileSheWaitsForTheAnswer() {
        assertTrue(meg.offer("Navigate to the office?", Question.Confirm(MegCommand.Navigate("office"), "Office", "Not now")))
        mouth.finish(); idle()
        val l = ui as MegUi.Listening
        assertTrue(l.answering)
        assertEquals(2, l.options.size)
        assertEquals("Navigate to the office?", l.asked)
    }

    @Test fun talkThatIsNoAnswerDoesNotLoopTheQuestion() {
        meg.offer("Navigate to the office?", Question.Confirm(MegCommand.Navigate("office"), "Office", "Not now"))
        repeat(MegController.MAX_REASKS + 1) {
            mouth.finish(); idle()
            assertTrue("round $it: $ui", ui is MegUi.Listening)
            ears.hear("pass me the water bottle")
            settle { ui is MegUi.Asking || ui is MegUi.Speaking }
        }
        assertTrue(ui is MegUi.Speaking)                     // "okay, left it"
        mouth.finish(); idle(MegController.LINGER_MS + 1)
        assertEquals(MegUi.Idle, ui)
        assertEquals(MegController.MAX_REASKS + 2, mouth.said.size)
    }

    @Test fun aCallMidTurnEndsItAndHeyMegWaitsForTheCallToEnd() {
        meg.begin()
        calling = true
        idle(CALL_TICK_MS)
        assertEquals(MegUi.Idle, ui)
        assertFalse(ears.open)
        assertFalse("the wake mic stays off during the call", wake.listening)
        calling = false
        idle(MegController.CALL_POLL_MS + 1)
        assertTrue(wake.listening)
    }

    @Test fun afterShutdownTheServiceCanArmHerAgain() {
        meg.begin()
        meg.shutdown()
        assertEquals(MegUi.Idle, ui)
        val starts = wake.starts
        meg.arm()
        assertEquals(starts + 1, wake.starts)
    }

    @Test fun herChatWordsAreSpokenAndSheListensForMore() {
        brain.answer = { said(BrainTurn(BrainReply(Mood.Playful, "The moon is drifting away, like my patience in this traffic."), emptyList())) }
        meg.begin()
        ears.hear("tell me about the moon")
        settle { ui is MegUi.Speaking }
        mouth.finish(); idle()
        assertTrue(ui is MegUi.Listening)
        assertEquals("tell me about the moon" to mouth.said.last(), brain.remembered.last())
    }

    @Test fun aReportGoesBackToHerSoSheSaysWhatReallyHappened() {
        brain.answer = { said(BrainTurn(BrainReply(Mood.Warm, "Let me check."), listOf("check the car"))) }
        brain.retold = { BrainReply(Mood.Concerned, "Only 140 km left, fill up before Mysore.") }
        meg.begin()
        ears.hear("can I make it to Mysore without filling up")
        settle { ui is MegUi.Speaking }
        assertTrue(brain.happened.single(), "140 km" in brain.happened.single())
        assertEquals("Only 140 km left, fill up before Mysore.", mouth.said.last())
        assertEquals("can I make it to Mysore without filling up" to mouth.said.last(), brain.remembered.last())
    }

    @Test fun whatTheCarCannotDoIsSaidNotPretended() {
        brain.answer = { said(BrainTurn(BrainReply(Mood.Cheerful, "AC on!"), listOf("turn on the AC"))) }
        brain.retold = { BrainReply(Mood.Sorry, "I can't control the AC from here, sorry.") }
        meg.begin()
        ears.hear("it's so hot, AC chala do")
        settle { ui is MegUi.Speaking }
        assertTrue("turn on the AC" in brain.happened.single())
        assertEquals("I can't control the AC from here, sorry.", mouth.said.last())
        assertTrue(host.did.isEmpty())
    }

    @Test fun herWordsAreSpokenWhenWhatSheDidWorked() {
        brain.answer = { said(BrainTurn(BrainReply(Mood.Cheerful, "Next one coming up!"), listOf("next song"))) }
        meg.begin()
        ears.hear("ugh I hate this song")
        settle { ui is MegUi.Speaking }
        assertEquals(listOf("media Next"), host.did)
        assertEquals("Next one coming up!", mouth.said.last())
        assertTrue(brain.happened.isEmpty())
    }

    @Test fun noNetworkIsSaidAtOnce() {
        meg.begin()
        ears.hear("tell me a joke about traffic")
        settle { ui is MegUi.Speaking }
        assertTrue(mouth.said.last(), "quick commands" in mouth.said.last())
    }

    @Test fun anAnswerThatNeverComesEndsTheTurn() {
        brain.gate = CountDownLatch(1)
        meg.begin()
        ears.hear("tell me a joke about traffic")
        idle()
        assertTrue(ui is MegUi.Working)
        idle(TurnDeadline.WORK_MS + 1)
        assertTrue(ui is MegUi.Speaking)
        assertEquals("her chat is told nobody chose it, so a dead line rests", 1, brain.gaveUps)
        brain.gate!!.countDown()
        mouth.finish(); idle(MegController.LINGER_MS + 1)
        assertEquals(MegUi.Idle, ui)
    }

    @Test fun tappingACardAnswersWithIt() {
        meg.offer("Navigate to the office?", Question.Confirm(MegCommand.Navigate("office"), "Office", "Not now"))
        mouth.finish(); idle()
        meg.pick(1)                                          // "Not now"
        settle { ui is MegUi.Speaking }
        assertTrue(host.did.isEmpty())
        assertFalse(ears.open)
    }

    /** The cards show while she reads the question: a tap then stops her and is the answer, with no mic opened for another one. */
    @Test fun tappingACardWhileSheStillAsksAnswersAtOnce() {
        meg.offer("Navigate to the office?", Question.Confirm(MegCommand.Navigate("office"), "Office", "Not now"))
        assertTrue("still asking: $ui", ui is MegUi.Asking)
        meg.pick(1)                                          // "Not now"
        assertFalse("her voice stops", mouth.talking)
        settle { ui is MegUi.Speaking }
        mouth.finish(); idle()
        assertTrue(host.did.isEmpty())
        assertFalse("no mic for a question already answered", ears.open)
    }

    @Test fun chatFollowUpsStopAfterAFew() {
        brain.answer = { said(BrainTurn(BrainReply(Mood.Playful, "Ha, tell me more."), emptyList())) }
        meg.begin()
        repeat(MegController.MAX_FOLLOW_UPS + 1) {
            ears.hear("radio host talking about the weather $it")
            settle { ui is MegUi.Speaking }
            mouth.finish(); idle()
        }
        assertTrue("no mic after the last follow-up: $ui", ui is MegUi.Speaking && !ears.open)
        idle(MegController.LINGER_MS + 1)
        assertEquals(MegUi.Idle, ui)
    }

    @Test fun aCommandTheGrammarDoesNotKnowIsToldEvenWhenAnotherWorked() {
        brain.answer = { said(BrainTurn(BrainReply(Mood.Cheerful, "AC on and next song!"), listOf("turn on the AC", "next song"))) }
        brain.retold = { BrainReply(Mood.Sorry, "Skipped the song, but I can't touch the AC.") }
        meg.begin()
        ears.hear("garmi hai aur ye gaana bekaar hai")
        settle { ui is MegUi.Speaking }
        assertEquals(listOf("media Next"), host.did)
        assertTrue(brain.happened.single(), "turn on the AC" in brain.happened.single())
        assertEquals("Skipped the song, but I can't touch the AC.", mouth.said.last())
    }

    @Test fun aCallWhileSheIsIdleTakesTheWakeMicAndGivesItBack() {
        meg.arm()
        assertTrue(wake.listening)
        calling = true
        idle(MegController.CALL_POLL_MS + 1)
        assertFalse(wake.listening)
        calling = false
        idle(MegController.CALL_POLL_MS + 1)
        assertTrue(wake.listening)
    }

    @Test fun herStockLinesAreNotTakenForHerOwnWords() {
        meg.begin()
        ears.hear("tell me a joke about traffic")
        settle { ui is MegUi.Speaking }
        assertTrue(brain.remembered.isEmpty())
    }

    @Test fun herChatQuestionWaitsForTheAnswerAndAShortHaanIsNotDropped() {
        val asked = mutableListOf<String>()
        brain.answer = { q ->
            asked += q
            if (asked.size == 1) said(BrainTurn(BrainReply(Mood.Warm, "Coffee or chai?", asks = true), emptyList()))
            else said(BrainTurn(BrainReply(Mood.Cheerful, "Chai it is."), emptyList()))
        }
        meg.begin(byVoice = true)
        ears.hear("I'm sleepy yaar")
        settle { ui is MegUi.Asking }
        mouth.finish(); idle()
        val l = ui as MegUi.Listening
        assertTrue("your turn", l.answering)
        assertEquals("Coffee or chai?", l.asked)
        ears.hear("chai")
        settle { asked.size == 2 }
        assertEquals("chai", asked.last())
    }

    /** Night M13: "say that again" to her chat's question repeated it and closed the mic. */
    @Test fun sayThatAgainToHerChatsQuestionStillWaitsForTheAnswer() {
        val asked = mutableListOf<String>()
        brain.answer = { q ->
            asked += q
            said(BrainTurn(BrainReply(Mood.Warm, if (asked.size == 1) "Coffee or chai?" else "Chai it is.", asks = asked.size == 1), emptyList()))
        }
        meg.begin(byVoice = true)
        ears.hear("I'm sleepy yaar")
        settle { ui is MegUi.Asking }
        mouth.finish(); idle()
        ears.hear("say that again")
        settle { mouth.said.size == 2 }
        assertEquals("Coffee or chai?", mouth.said.last())
        mouth.finish(); idle()
        assertTrue("$ui", (ui as MegUi.Listening).answering)
        ears.hear("chai")
        settle { asked.size == 2 }
        assertEquals("chai", asked.last())
    }

    @Test fun silenceAfterHerQuestionGetsOneGentleRepromptThenAQuietClose() {
        brain.answer = { said(BrainTurn(BrainReply(Mood.Warm, "Want some music?", asks = true), emptyList())) }
        meg.begin(byVoice = true)
        ears.hear("so bored")
        settle { ui is MegUi.Asking }
        mouth.finish(); idle()
        ears.fail(SpeechRecognizer.ERROR_SPEECH_TIMEOUT); idle()
        assertEquals(2, mouth.said.size)                     // the question, then "didn't catch that"
        mouth.finish(); idle()
        assertTrue((ui as MegUi.Listening).answering)
        ears.fail(SpeechRecognizer.ERROR_SPEECH_TIMEOUT); idle()
        assertEquals(MegUi.Idle, ui)
        assertEquals(2, mouth.said.size)
    }

    @Test fun whereToKeepsAskingUntilAPlaceIsClearThenNavigates() {
        assertTrue(meg.askDestination())
        assertEquals("Where to?", (ui as MegUi.Asking).says)
        mouth.finish(); idle()
        assertTrue((ui as MegUi.Listening).answering)
        ears.hear("umm")
        settle { ui is MegUi.Asking }
        mouth.finish(); idle()
        ears.hear("Indiranagar metro")
        settle { ui is MegUi.Speaking }
        assertTrue(mouth.said.last(), "Indiranagar Metro" in mouth.said.last())
        assertFalse(meg.askDestination())                    // not while a turn is going on
    }

    @Test fun whatsTheWeatherGoesToTheChatNotToAStockLine() {
        val asked = mutableListOf<String>()
        brain.answer = { q -> asked += q; said(BrainTurn(BrainReply(Mood.Warm, "Looks cloudy, carry an umbrella."), emptyList())) }
        meg.begin()
        ears.hear("what's the weather like")
        settle { ui is MegUi.Speaking }
        assertEquals(listOf("what's the weather like"), asked)
        meg.cancel()
        meg.begin()
        ears.hear("what's the time")
        settle { ui is MegUi.Speaking }
        assertEquals(1, asked.size)
        assertTrue(mouth.said.last(), mouth.said.last().startsWith("It's "))
    }

    @Test fun aChainOfHerQuestionsAlwaysEnds() {
        brain.answer = { said(BrainTurn(BrainReply(Mood.Playful, "And then what?", asks = true), emptyList())) }
        meg.begin()
        var rounds = 0
        while (rounds < MegController.MAX_CHAT_TURNS + 3) {
            ears.hear("blah blah radio talk $rounds")
            settle { ui is MegUi.Asking || ui is MegUi.Speaking }
            mouth.finish(); idle()
            rounds++
            if (!ears.open) break
        }
        assertTrue("rounds=$rounds", rounds <= MegController.MAX_CHAT_TURNS + 1)
        idle(MegController.LINGER_MS + 1)
        assertEquals(MegUi.Idle, ui)
    }

    private class Map(var routing: Boolean? = false, val takes: Boolean = true) : MegNavigator {
        val did = mutableListOf<String>()
        override fun navigate(destination: String, stops: List<String>, answer: (Boolean) -> Unit): Boolean {
            did += "route $destination $stops"
            if (takes) { routing = true; answer(true) }
            return takes
        }
        override fun search(query: String): Boolean { did += "search $query"; return takes }
        override fun stop() { did += "stop"; routing = false }
        override val active: Boolean? get() = routing
    }

    private class MapHost(val map: Map) : MegHost by Host() {
        val screens = mutableListOf<String>()
        override fun openScreen(screen: String) { screens += screen }
        override val navigator: MegNavigator get() = map
    }

    @Test fun routesGoToTheCockpitsOwnMapAndTheSplitScreenOpens() {
        val h = MapHost(Map())
        meg.host = h
        meg.begin()
        ears.hear("navigate to Indiranagar")
        settle { ui is MegUi.Speaking }
        assertEquals(listOf("route indiranagar []"), h.map.did)
        assertEquals(listOf("split"), h.screens)
        mouth.finish(); idle(MegController.LINGER_MS + 1)
        meg.begin()
        ears.hear("find petrol pump nearby")                 // on the route: a stop on the way
        settle { ui is MegUi.Speaking }
        assertEquals("route indiranagar [petrol pump]", h.map.did.last())
        mouth.finish(); idle(MegController.LINGER_MS + 1)
        h.map.routing = false                                // arrived: the map says no route
        meg.begin()
        ears.hear("find petrol pump nearby")
        settle { ui is MegUi.Speaking }
        assertEquals("search petrol pump", h.map.did.last())
    }

    @Test fun stopNavigationReallyStopsTheOwnMap() {
        val h = MapHost(Map(routing = true))
        meg.host = h
        meg.begin()
        ears.hear("stop navigation")
        settle { ui is MegUi.Speaking }
        assertEquals(listOf("stop"), h.map.did)
        assertEquals("Navigation stopped.", mouth.said.last())
    }

    @Test fun whereToAnswersRouteInTheOwnMap() {
        val h = MapHost(Map())
        meg.host = h
        meg.askDestination()
        mouth.finish(); idle()
        ears.hear("the airport")
        settle { ui is MegUi.Speaking }
        assertEquals(listOf("route airport []"), h.map.did)
    }

    @Test fun aRouteThatEndedInTheMapIsNoTripForAddAStop() {
        val h = MapHost(Map())
        meg.host = h
        meg.begin(); ears.hear("navigate to Indiranagar"); settle { ui is MegUi.Speaking }
        mouth.finish(); idle(MegController.LINGER_MS + 1)
        h.map.routing = false                                // the driver ended it on the map
        meg.begin(); ears.hear("add a stop at Starbucks"); settle { ui is MegUi.Speaking }
        assertEquals(1, h.map.did.size)                      // no route rebuilt on a trip that is over
    }

    @Test fun offlineAFuelQuestionIsStillAnsweredFromTheReadings() {
        meg.begin()
        ears.hear("how much fuel is left")                   // the chat's on purpose; the chat is unreachable here
        settle { ui is MegUi.Speaking }
        assertTrue(mouth.said.last(), "23 percent" in mouth.said.last())
    }

    private fun said(t: BrainTurn) = BrainAnswer.Said(t, listOf(BrainMessage("user", "x")))

    private companion object {
        const val WAIT_S = 5L
        const val MS_PER_S = 1_000L
        const val POLL_MS = 10L
        const val CALL_TICK_MS = 600L
    }

    /** Its hundreds of patterns were built on the main thread by the driver's first words. */
    @Test fun theGrammarIsBuiltSoonAfterTheStartAndOffTheMainThread() {
        val on = java.util.concurrent.LinkedBlockingQueue<String>()
        val m = MegController(ApplicationProvider.getApplicationContext(), MegParts(FakeEars(), FakeMouth(), FakeWake(), FakeBrain(),
            warm = { on += Thread.currentThread().name }))
        assertTrue("not during the start itself", on.isEmpty())
        idle(MegTurnLife.WARM_AFTER_MS)
        assertEquals("meg-warm", on.poll(WAIT_S, TimeUnit.SECONDS))
        m.shutdown()
        dev.kuntal.cockpit.voice.core.GrammarWarm.run()
    }
}
