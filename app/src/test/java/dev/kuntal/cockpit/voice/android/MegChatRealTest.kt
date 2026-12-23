package dev.kuntal.cockpit.voice.android

import android.app.Application
import android.content.Intent
import android.os.Looper
import android.provider.MediaStore
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.voice.core.BrainAnswer
import dev.kuntal.cockpit.voice.core.BrainFacts
import dev.kuntal.cockpit.voice.core.BrainReply
import dev.kuntal.cockpit.voice.core.CarFacts
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.MediaCtl
import dev.kuntal.cockpit.voice.core.MediaOp
import dev.kuntal.cockpit.voice.core.MegBrain
import dev.kuntal.cockpit.voice.core.MegClaims
import dev.kuntal.cockpit.voice.core.MegHarness
import dev.kuntal.cockpit.voice.core.MegUi
import dev.kuntal.cockpit.voice.core.Replies
import dev.kuntal.cockpit.voice.core.TurnDeadline
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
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
 * Whole Meg turns replayed from real answers of her chat model (test resources meg/fixtures, recorded by MegChatRecordTest): what
 * she SAYS at the end of a turn must match what HAPPENED in the car (the host's calls, the map, the apps started, her notes). The
 * owner heard her answer "Done, destination set" while nothing was set; every fixture here is checked for that, and the fabricated
 * claim_dest fixture is exactly that answer.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class MegChatRealTest {
    /**
     * The chat as it answered when recorded: `<id>.json` for the first round, `<id>.again.json` for the round after a claim with no
     * act, `<id>.report.json` for the second round. The messages it "sent" are built for real, as the car builds them.
     */
    class FixtureBrain(private val id: String) : Brain {
        override var hasKey = true
        var gate: CountDownLatch? = null
        var reportGate: CountDownLatch? = null
        var againOff = false
        val asked = mutableListOf<String>()
        val happened = mutableListOf<String>()
        @Volatile var agains = 0
        override fun ask(facts: BrainFacts, said: String, nowMs: Long): BrainAnswer {
            gate?.await(WAIT_S, TimeUnit.SECONDS)
            asked += said
            val sent = MegHarness.messages(RECORDED.copy(seed = id.hashCode()), emptyList(), said)
            return fixture("$id.json")?.let { BrainWire.parse(it) }?.let { BrainAnswer.Said(it, sent) } ?: BrainAnswer.Empty
        }
        override fun again(first: BrainAnswer.Said): BrainAnswer {
            agains++
            if (againOff) return BrainAnswer.Unreachable
            val t = fixture("$id.again.json")?.let { BrainWire.parse(it) } ?: return BrainAnswer.Empty
            return BrainAnswer.Said(t, MegClaims.unclaim(first.sent))
        }
        override fun report(first: BrainAnswer.Said, happened: String): BrainReply? {
            this.happened += happened
            reportGate?.await(WAIT_S, TimeUnit.SECONDS)
            return fixture("$id.report.json")?.let { BrainWire.parse(it) }?.reply
        }
        override fun remember(said: String, meg: String, nowMs: Long) = Unit
        override fun cancel() = Unit

        companion object {
            /** The facts the fixtures were recorded with ([MegChatRecordTest]). */
            val RECORDED = BrainFacts(time = MegChatRecordTest.FIXED_TIME, car = MegChatRecordTest.CAR)
            fun fixture(name: String): String? = FixtureBrain::class.java.classLoader!!.getResource("meg/fixtures/$name")?.readText()
        }
    }

    /** Everything the car side was asked to do, in one list: the host's calls, the map's, and the apps started. */
    private class Car : MegHost, MegNavigator {
        val did = mutableListOf<String>()
        override fun openScreen(screen: String) { did += "screen $screen" }
        override val volumeMax = 30
        override fun setVolume(level: Int) { did += "volume $level" }
        override fun stepVolume(step: Int) { did += "step $step" }
        override fun mute(on: Boolean) { did += "mute $on" }
        override fun media(op: MediaOp): Boolean { did += "media $op"; return true }
        override fun control(ctl: MediaCtl): Boolean { did += "control $ctl"; return true }
        override fun car(): CarFacts = MegChatRecordTest.CAR
        override val navigator: MegNavigator get() = this
        var routing = false
        override fun navigate(destination: String, stops: List<String>, answer: (Boolean) -> Unit): Boolean {
            did += "route $destination"; routing = true; answer(true); return true
        }
        override fun search(query: String): Boolean { did += "search $query"; return true }
        override fun stop() { did += "stop"; routing = false }
        override val active: Boolean get() = routing
    }

    private val app: Application = ApplicationProvider.getApplicationContext()
    private val ears = MegTurnTest.FakeEars()
    private val mouth = MegTurnTest.FakeMouth()
    private val wake = MegTurnTest.FakeWake()
    private val car = Car()
    private var meg: MegController? = null

    private fun start(brain: Brain): MegController =
        MegController(app, MegParts(ears, mouth, wake, brain) { false }).also { it.host = car; meg = it }

    @After fun end() { meg?.shutdown() }

    private fun idle(ms: Long = 0) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    private fun settle(m: MegController, until: () -> Boolean) {
        val end = System.currentTimeMillis() + WAIT_S * MS_PER_S
        while (!until() && System.currentTimeMillis() < end) { Thread.sleep(POLL_MS); idle() }
        assertTrue("timed out; ui=${m.ui.value} said=${mouth.said}", until())
    }

    private fun talking(m: MegController) = m.ui.value.let { it is MegUi.Speaking || it is MegUi.Asking }

    /** The apps she started (a song search, Maps), as "play <query>" or the intent's data. */
    private fun started(): List<String> = generateSequence { shadowOf(app).nextStartedActivity }.toList()
        .filter { it.component?.packageName != app.packageName }
        .map { i -> if (i.action == MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH) "play ${i.getStringExtra("query")}" else "${i.action} ${i.dataString}" }

    /** One turn: the driver says [said], the fixture [id] answers; what she said last and everything that happened. */
    private data class Turn(val says: String, val did: List<String>, val notes: List<String>, val ui: MegUi, val brain: FixtureBrain)

    private fun turn(id: String, said: String = said(id), setup: (FixtureBrain) -> Unit = {}): Turn {
        val brain = FixtureBrain(id).also(setup)
        val m = start(brain)
        val notes = m.memos.all().size
        m.begin()
        ears.hear(said)
        settle(m) { talking(m) }
        return Turn(mouth.said.last(), car.did + started(), m.memos.all().drop(notes).map { it.text }, m.ui.value, brain)
    }

    private fun said(id: String): String =
        FixtureBrain.fixture("index.tsv")!!.lines().drop(1).first { it.startsWith("$id\t") }.substringAfter('\t')

    // ---- every recorded answer: what she says is what happened ----

    @Test fun everyRecordedAnswerDoesWhatSheSaysItDid() {
        val ids = FixtureBrain.fixture("index.tsv")!!.lines().drop(1).filter { it.isNotBlank() }.map { it.substringBefore('\t') }
        assertTrue(ids.size >= MIN_FIXTURES)
        val wrong = ids.mapNotNull { id ->
            car.did.clear(); mouth.said.clear()
            val t = turn(id)
            meg?.shutdown()
            when {
                t.says.isBlank() -> "$id: silent"
                // A claim ("I've turned it down", "daal diya") with nothing done in the car is the bug the owner heard.
                MegClaims.claims(t.says) && t.did.isEmpty() && t.notes.isEmpty() -> "$id: says \"${t.says}\" but nothing happened"
                t.says.any { Character.isLetter(it) && Character.UnicodeScript.of(it.code) != Character.UnicodeScript.LATIN } -> "$id: non-Latin \"${t.says}\""
                else -> null
            }
        }
        assertEquals(emptyList<String>(), wrong)
    }

    // ---- the claim without an act ----

    @Test fun doneDestinationSetWithNoActIsNeverSaidAndTheRouteReallyStarts() {
        val t = turn("claim_dest")
        assertEquals(1, t.brain.agains)
        assertEquals(listOf("route airport", "screen split"), t.did)
        assertNotEquals("Done, destination set to the airport!", t.says)
        assertFalse(mouth.said.any { "Done, destination set" in it })
        assertTrue(t.says, "airport" in t.says.lowercase())
    }

    @Test fun aClaimTheChatCannotBeAskedAgainAboutIsTakenBackNotSpoken() {
        val t = turn("claim_dest") { it.againOff = true }
        assertTrue(t.did.isEmpty())
        assertEquals(MegBrain.didNotDo(Lang.En), t.says)
        assertEquals(listOf(MegBrain.didNotDo(Lang.En)), mouth.said)
    }

    @Test fun aClaimRepeatedWhenAskedAgainIsTakenBackNotSpoken() {
        // The round after the note answers with the same claim and still no act: asked once, then she says she did not do it.
        val brain = object : Brain by FixtureBrain("claim_dest") {
            override fun again(first: BrainAnswer.Said): BrainAnswer = BrainAnswer.Said(BrainWire.parse(FixtureBrain.fixture("claim_dest.json")!!)!!, first.sent)
        }
        val m = start(brain)
        m.begin(); ears.hear(said("claim_dest"))
        settle(m) { talking(m) }
        assertTrue(car.did.isEmpty())
        assertEquals(MegBrain.didNotDo(Lang.En), mouth.said.single())
    }

    @Test fun hinglishClaimWithoutActIsAskedAgainToo() {
        // "maine apni playlist do baar complete kar di": a made-up deed; asked again, she just answers.
        val t = turn("chat_hi")
        assertEquals(1, t.brain.agains)
        assertTrue(t.did.isEmpty())
        assertTrue(t.says, "octopus" in t.says)
    }

    // ---- what she did, fixture by fixture ----

    @Test fun putTheAirportInTheMapsRoutesThere() {
        val t = turn("dest_put")
        assertEquals(listOf("route airport", "screen split"), t.did)
        assertEquals("Putting the airport into maps and starting navigation.", t.says)
        assertTrue(t.brain.happened.isEmpty())
    }

    @Test fun destinationDaalDoRoutesAndSheSaysItInHinglish() {
        val t = turn("dest_hi")
        assertEquals(listOf("route airport", "screen split"), t.did)
        assertTrue(t.says, "daal diya" in t.says)
    }

    @Test fun hungryAndCoffeeSearchNearby() {
        assertEquals(listOf("search food", "screen split"), turn("hungry_en").did)
        car.did.clear()
        meg?.shutdown()
        val coffee = turn("coffee")
        assertEquals(listOf("search coffee", "screen split"), coffee.did)
        assertTrue(coffee.says, "coffee" in coffee.says.lowercase())
    }

    @Test fun tooLoudTurnsItDownAndCantHearTurnsItUp() {
        val down = turn("too_loud")
        assertTrue(down.did.toString(), down.did.single().startsWith("step -"))
        assertTrue(down.brain.happened.single(), "Done." in down.brain.happened.single())
        car.did.clear(); meg?.shutdown()
        val up = turn("cant_hear")
        assertTrue(up.did.toString(), up.did.single().matches(Regex("step [1-9]\\d*")))
    }

    /**
     * The model's own note: "remind me to buy milk" is the grammar's now (a timed reminder, "When?", ReminderTalkTest), so the recorded
     * answer is replayed for words only the chat takes.
     */
    @Test fun remindMeToBuyMilkKeepsANoteAndPromisesNoReminder() {
        val t = turn("milk", said = "don't let me forget the milk")
        assertEquals(listOf("buy milk"), t.notes)
        assertTrue(t.brain.happened.single(), "nothing will remind" in t.brain.happened.single())
        assertFalse(t.says, Regex("(?i)i'?ll remind|remind you (later|when)").containsMatchIn(t.says))
    }

    @Test fun whatTheCarCannotDoIsSaidAndNothingHappens() {
        listOf("ac_on", "windows").forEach { id ->
            car.did.clear(); meg?.shutdown()
            val t = turn(id)
            assertTrue(id, t.did.isEmpty())
            assertTrue(t.says, "can’t" in t.says || "can't" in t.says)
        }
    }

    @Test fun acAndMusicPlaysTheMusicOnlyAndHerQuestionWaitsForTheAnswer() {
        val t = turn("ac_music")
        assertEquals(listOf("play relaxing music"), t.did)
        assertTrue(t.ui is MegUi.Asking)
        mouth.finish(); idle()
        assertTrue((meg!!.ui.value as MegUi.Listening).answering)
    }

    @Test fun aMessageToSomeoneNotInTheContactsIsNotSent() {
        val t = turn("late_wife")
        assertTrue(t.did.isEmpty())
        assertTrue(t.says, "couldn't" in t.says || "couldn’t" in t.says)
        assertTrue("her question waits for the answer", t.ui is MegUi.Asking)
    }

    @Test fun aRangeQuestionChecksTheCarAndGoesNowhere() {
        val t = turn("mysore")
        assertTrue(t.did.isEmpty())
        assertTrue(t.says, "140" in t.says)
    }

    @Test fun somethingRomanticPlaysAndHerOwnWordsAreSpoken() {
        val t = turn("romantic")
        assertEquals(listOf("play romantic mood"), t.did)
        assertEquals("I’ll put on something soft and romantic for the drive.", t.says)
    }

    @Test fun jokesAreToldAndNothingIsDone() {
        listOf("joke_en", "joke_hi").forEach { id ->
            car.did.clear(); meg?.shutdown()
            val t = turn(id)
            assertTrue(id, t.did.isEmpty())
            assertTrue(t.says, "coffee" in t.says.lowercase() || "chai" in t.says.lowercase())
            assertFalse("no emoji is spoken: ${t.says}", "☕" in t.says)
        }
    }

    // ---- her questions: the "your turn" state ----

    @Test fun herQuestionEntersYourTurnAndTheAnswerGoesBackToHer() {
        val t = turn("somewhere_nice")
        assertTrue(t.did.isEmpty())
        assertTrue(t.ui is MegUi.Asking)
        mouth.finish(); idle()
        val l = meg!!.ui.value as MegUi.Listening
        assertTrue(l.answering)
        assertEquals(t.says, l.asked)
        ears.hear("a quiet cafe")
        settle(meg!!) { t.brain.asked.size == 2 }
        assertEquals("a quiet cafe", t.brain.asked.last())
    }

    @Test fun anAskingTagAtTheEndStillWaitsForTheAnswer() {
        listOf("stressed", "traffic_hi").forEach { id ->
            meg?.shutdown()
            val t = turn(id)
            assertTrue("$id: ${t.ui}", t.ui is MegUi.Asking)
            assertFalse(t.says, "[asking]" in t.says)
        }
    }

    // ---- no key, no network, a slow answer ----

    @Test fun noKeyIsSaidAtOnceAndTheChatIsNeverAsked() {
        val t = turn("joke_en") { it.hasKey = false }
        assertEquals(MegBrain.NEEDS_KEY, t.says)
        assertTrue(t.brain.asked.isEmpty())
    }

    @Test fun offlineIsSaidAtOnce() {
        val m = start(object : Brain by FixtureBrain("joke_en") {
            override fun ask(facts: BrainFacts, said: String, nowMs: Long) = BrainAnswer.Unreachable
            override fun ask(facts: BrainFacts, said: String, nowMs: Long, early: (BrainReply) -> Unit) = BrainAnswer.Unreachable
        })
        m.begin(); ears.hear("tell me a joke")
        settle(m) { talking(m) }
        assertEquals(MegBrain.offline(Lang.En), mouth.said.single())
    }

    @Test fun anAnswerSlowerThanTheTurnsDeadlineEndsWithWordsNotStuck() {
        val gate = CountDownLatch(1)
        val brain = FixtureBrain("dest_put").also { it.gate = gate }
        val m = start(brain)
        m.begin(); ears.hear(said("dest_put"))
        idle()
        assertTrue(m.ui.value is MegUi.Working)
        idle(TurnDeadline.WORK_MS + 1)
        assertEquals(Replies(Lang.En).somethingWentWrong(), mouth.said.single())
        gate.countDown()                                     // the late answer arrives: dropped, nothing is done
        Thread.sleep(SLOW_MS); idle()
        assertTrue(car.did.isEmpty())
        mouth.finish(); idle(MegController.LINGER_MS + 1)
        assertEquals(MegUi.Idle, m.ui.value)
        assertTrue(wake.listening)
    }

    @Test fun aSlowSecondRoundSaysWhatThePlannerSaidAfterTheEffectsRan() {
        val gate = CountDownLatch(1)
        val brain = FixtureBrain("too_loud").also { it.reportGate = gate }
        val m = start(brain)
        m.begin(); ears.hear(said("too_loud"))
        settle(m) { brain.happened.isNotEmpty() }
        idle(TurnDeadline.WORK_MS + 1)
        assertTrue(car.did.single().startsWith("step -"))
        assertEquals("the planner's own line, not \"something went wrong\"", "Quieter.", mouth.said.single())
        gate.countDown()
        mouth.finish(); idle(MegController.LINGER_MS + 1)
        assertEquals(MegUi.Idle, m.ui.value)
    }

    private companion object {
        const val WAIT_S = 5L
        const val MS_PER_S = 1_000L
        const val POLL_MS = 10L
        const val SLOW_MS = 100L
        const val MIN_FIXTURES = 20
    }
}
