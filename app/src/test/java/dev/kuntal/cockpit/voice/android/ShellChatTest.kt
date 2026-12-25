package dev.kuntal.cockpit.voice.android

import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.SettingsStore
import dev.kuntal.cockpit.voice.core.BrainAnswer
import dev.kuntal.cockpit.voice.core.BrainMessage
import dev.kuntal.cockpit.voice.core.BrainReply
import dev.kuntal.cockpit.voice.core.BrainTurn
import dev.kuntal.cockpit.voice.core.CarFacts
import dev.kuntal.cockpit.voice.core.MediaCtl
import dev.kuntal.cockpit.voice.core.MediaOp
import dev.kuntal.cockpit.voice.core.MegBrain
import dev.kuntal.cockpit.voice.core.MegUi
import dev.kuntal.cockpit.voice.core.Mood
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

/**
 * Shell requests (screens, volume, home) the local grammar does not take, walked through the real [MegController] to the cockpit
 * host: where they go (the chat model, with its `act` tool), what the driver hears in every state of the chat (no key, off,
 * offline, slow, acting, only claiming), and what really changed in the shell. The rule under all of it: she never says she did
 * something the shell did not do.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class ShellChatTest {
    /** The cockpit as Meg drives it: records every change; [missing] screens open nothing (a unit with no radio app). */
    private class ShellHost(val missing: Set<String> = emptySet()) : MegHost {
        val did = mutableListOf<String>()
        private var last: String? = null
        override fun openScreen(screen: String) { last = screen; did += "screen $screen" }
        override val opened: Boolean get() = last !in missing
        override val volumeMax = 30
        override fun setVolume(level: Int) { did += "volume $level" }
        override fun stepVolume(step: Int) { did += "step $step" }
        override fun mute(on: Boolean) { did += "mute $on" }
        override fun media(op: MediaOp): Boolean { did += "media $op"; return true }
        override fun control(ctl: MediaCtl) = true
        override fun car() = CarFacts(running = true, fuelPct = 40.0, rangeKm = 300.0)
    }

    private val ears = MegTurnTest.FakeEars()
    private val mouth = MegTurnTest.FakeMouth()
    private val wake = MegTurnTest.FakeWake()
    private val brain = MegTurnTest.FakeBrain()
    private val asked = mutableListOf<String>()
    private var host = ShellHost()
    private val meg = MegController(ApplicationProvider.getApplicationContext(), MegParts(ears, mouth, wake, brain) { false })
        .also { it.host = host }

    @After fun end() = meg.shutdown()

    private fun idle(ms: Long = 0) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    private fun settle(until: () -> Boolean) {
        val end = System.currentTimeMillis() + WAIT_MS
        while (!until() && System.currentTimeMillis() < end) { Thread.sleep(POLL_MS); idle() }
        assertTrue("timed out; ui=${meg.ui.value} said=${mouth.said}", until())
    }

    private val ui get() = meg.ui.value
    private val last get() = mouth.said.last()

    /** The brain answers [words] and calls act with [act] (none: words alone). */
    private fun replies(words: String, vararg act: String, mood: Mood = Mood.Cheerful) {
        brain.answer = { q -> asked += q; said(BrainTurn(BrainReply(mood, words), act.toList())) }
    }

    private fun say(text: String, byVoice: Boolean = false) {
        meg.begin(byVoice = byVoice)
        ears.hear(text)
        settle { ui is MegUi.Speaking || ui is MegUi.Idle }
    }

    private fun next() { mouth.finish(); meg.cancel(); idle(MegController.LINGER_MS + 1) }

    private fun chatOn(on: Boolean) {
        val s = SettingsStore.get(ApplicationProvider.getApplicationContext())
        s.update { it.copy(megChat = on) }
    }

    // --- Where the misses go, and what the shell does about them ---

    /**
     * Each phrase, with the chat model sending the command it means: the shell ends up doing it, whichever of the grammar or the
     * chat took it. (Today none of them is the grammar's: every one is asked of the model; see the report for the gaps.)
     */
    @Test fun everyShellPhraseNowEndsWithTheShellDoingIt() {
        val cases = listOf(
            Triple("back to home", "open home", "screen home"),
            Triple("home screen", "open home", "screen home"),
            Triple("car status", "open car", "screen car"),
            Triple("make it louder", "volume up", "step 2"),
            Triple("half volume", "volume 15", "volume 15"),
            Triple("show speed", "open drive", "screen drive"),
            Triple("open settings menu", "open settings", "screen settings"),
            Triple("parking sensors", "open parking", "screen parking"),
        )
        cases.forEach { (phrase, act, done) ->
            host.did.clear()
            replies("On it.", act)
            say(phrase)
            assertEquals(phrase, listOf(done), host.did)
            assertTrue(phrase, last.isNotBlank())
            next()
        }
        // These were the grammar's gaps (core's and car's reports): the grammar takes every one now, offline and at once.
        assertTrue("none goes to the chat any more: $asked", asked.isEmpty())
    }

    @Test fun mapsAndMusicOpensTheSplitScreen() {
        replies("Maps and music, coming up.", "open maps and music")
        say("maps and music")
        assertEquals(listOf("screen split"), host.did)
        assertEquals("Opening Maps and music.", last)
        assertTrue(asked.isEmpty())
    }

    // --- The chat's states ---

    @Test fun noKeyByTapSaysSoAndDoesNothing() {
        brain.hasKey = false
        say("can you pull up my settings")
        assertEquals(MegBrain.NEEDS_KEY, last)
        assertTrue(host.did.isEmpty())
        assertTrue(asked.isEmpty())
    }

    @Test fun noKeyByVoiceStaysQuietAndDoesNothing() {
        brain.hasKey = false
        say("can you pull up my settings", byVoice = true)
        assertEquals(MegUi.Idle, ui)
        assertTrue(mouth.said.isEmpty())
        assertTrue(host.did.isEmpty())
    }

    @Test fun chatOffSaysOnlyQuickCommandsWorkAndNeverAsksTheModel() {
        chatOn(false)
        try {
            replies("Opening settings.", "open settings")
            say("can you pull up my settings")
            assertTrue(last, "quick commands" in last)
            assertTrue(asked.isEmpty())
            assertTrue(host.did.isEmpty())
        } finally { chatOn(true) }
    }

    @Test fun offlineSaysSoAndDoesNothing() {
        say("put the volume somewhere in the middle")                                // the fake brain is unreachable by default
        assertEquals(MegBrain.offline(dev.kuntal.cockpit.voice.core.Lang.En), last)
        assertTrue(host.did.isEmpty())
    }

    @Test fun aBrainThatThrowsIsTakenAsOffline() {
        brain.answer = { error("socket closed") }
        say("put the volume somewhere in the middle")
        assertTrue(last, "can't reach my chat" in last)
        assertTrue(host.did.isEmpty())
    }

    @Test fun aRefusedKeyIsSaidAndNothingHappens() {
        brain.answer = { BrainAnswer.KeyRefused }
        say("show me how fast i'm going")
        assertTrue(last, "key" in last)
        assertTrue(host.did.isEmpty())
    }

    @Test fun usedUpCreditIsSaidAsItIsAndTheCarStillAnswers() {
        brain.answer = { BrainAnswer.NoCredit }
        say("tell me a long story about dragons")
        assertTrue(last, "credit is used up" in last && "rebuilt" !in last)
        for (a in listOf(BrainAnswer.NoCredit, BrainAnswer.KeyRefused)) {
            brain.answer = { a }
            say("do i have enough petrol to reach pune")
            assertTrue("$a: $last", "km" in last && "credit" !in last && "key" !in last)
        }
    }

    @Test fun aSlowAnswerOvertakenByABargeInNeverActsLate() {
        brain.gate = CountDownLatch(1)
        replies("Opening settings.", "open settings")
        meg.begin()
        ears.hear("can you pull up my settings")
        idle()
        assertTrue(ui is MegUi.Working)
        meg.begin()                                          // barge-in: the driver says something else
        ears.hear("volume ten")
        settle { host.did.isNotEmpty() }
        brain.gate!!.countDown()                             // the old answer arrives now
        settle { asked.isNotEmpty() }
        Thread.sleep(POLL_MS * 5); idle()
        assertEquals(listOf("volume 10"), host.did)
        assertFalse(mouth.said.toString(), mouth.said.any { "settings" in it.lowercase() })
    }

    @Test fun aSlowAnswerAfterACancelNeverActsOrSpeaks() {
        brain.gate = CountDownLatch(1)
        replies("Opening settings.", "open settings")
        meg.begin()
        ears.hear("can you pull up my settings")
        idle()
        meg.cancel()
        brain.gate!!.countDown()
        settle { asked.isNotEmpty() }
        Thread.sleep(POLL_MS * 5); idle()
        assertTrue(host.did.isEmpty())
        assertTrue(mouth.said.isEmpty())
        assertEquals(MegUi.Idle, ui)
    }

    @Test fun aReplyThatActsOpensTheScreenAndSaysSo() {
        replies("Settings, here you go.", "open settings")
        say("can you pull up my settings")
        assertEquals(listOf("screen settings"), host.did)
        assertEquals("Settings, here you go.", last)
    }

    // --- Claims without act: the bug ---

    @Test fun aClaimToHaveOpenedAScreenWithoutActIsNeverSpoken() {
        replies("I've opened the settings for you.")
        say("can you pull up my settings")
        assertTrue(host.did.isEmpty())
        assertFalse("she claimed what did not happen: $last", "opened" in last.lowercase())
    }

    @Test fun aClaimToHaveSetTheVolumeWithoutActIsNeverSpoken() {
        replies("Volume set to 10.")
        say("put the volume somewhere in the middle")
        assertTrue(host.did.isEmpty())
        assertFalse("she claimed what did not happen: $last", "set to 10" in last.lowercase())
    }

    @Test fun aHinglishClaimWithoutActIsNeverSpoken() {
        replies("Radio chala diya!")
        say("i want the radio")
        assertTrue(host.did.isEmpty())
        assertFalse(last, "diya" in last)
    }

    @Test fun aSecondRoundThatClaimsAgainIsNotSpokenEither() {
        brain.retold = { BrainReply(Mood.Cheerful, "Done, settings are open!") }
        replies("Opening settings now.")
        say("can you pull up my settings")
        assertTrue(host.did.isEmpty())
        assertFalse(last, "open" in last.lowercase())
    }

    @Test fun plainChatThatClaimsNothingIsStillSpoken() {
        replies("Ha, the home screen is my favourite too.")
        say("home screen pe kya hai")
        assertEquals("Ha, the home screen is my favourite too.", last)
        assertTrue(brain.happened.isEmpty())
    }

    @Test fun everydayChatIsNotTakenForAClaim() {
        listOf(
            "I'll take that as a compliment.", "Arre, tumne toh kamaal kar diya!", "I remember that song from college.",
            "Music on a long drive is the best, isn't it.", "Traffic is brutal today, hang in there.",
        ).forEach { line ->
            replies(line)
            say("blah blah radio talk")
            assertEquals(line, line, last)
            next()
        }
        assertTrue(brain.happened.isEmpty())
    }

    @Test fun anOfferIsNoClaim() {
        replies("Want me to open the settings?", mood = Mood.Warm)
        say("settings menu kahan hai")
        assertEquals("Want me to open the settings?", last)
    }

    // --- The shell could not do it ---

    @Test fun radioWithNoAppFromTheChatIsNeverOpening() {
        host = ShellHost(missing = setOf("radio")); meg.host = host
        replies("Radio chalu kar diya!", "open radio")
        say("i want the radio")
        assertEquals(listOf("screen radio"), host.did)
        assertFalse(last, "Opening" in last || "diya" in last || "khol" in last)
        assertTrue(brain.happened.single(), "Not everything went to plan" in brain.happened.single())
    }

    @Test fun radioWithNoAppFromTheGrammarIsNeverOpening() {
        host = ShellHost(missing = setOf("radio")); meg.host = host
        say("open radio")
        assertFalse(last, "Opening" in last)
        assertTrue(asked.isEmpty())
    }

    private fun said(t: BrainTurn) = BrainAnswer.Said(t, listOf(BrainMessage("user", "x")))

    private companion object {
        const val WAIT_MS = 5_000L
        const val POLL_MS = 10L
    }
}
