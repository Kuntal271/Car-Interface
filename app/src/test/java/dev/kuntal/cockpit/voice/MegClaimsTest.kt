package dev.kuntal.cockpit.voice

import dev.kuntal.cockpit.voice.core.BrainFacts
import dev.kuntal.cockpit.voice.core.BrainMessage
import dev.kuntal.cockpit.voice.core.BrainReply
import dev.kuntal.cockpit.voice.core.BrainTurn
import dev.kuntal.cockpit.voice.core.Effect
import dev.kuntal.cockpit.voice.core.MegBrain
import dev.kuntal.cockpit.voice.core.MegClaims
import dev.kuntal.cockpit.voice.core.MegHarness
import dev.kuntal.cockpit.voice.core.Mood
import dev.kuntal.cockpit.voice.core.Outcome
import dev.kuntal.cockpit.voice.core.Telling
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Meg answering without doing: the chat model can say "Done, destination set" and call no act. These are the harness rules that
 * keep what she says and what the car did in step (MegChatRealTest replays them on real answers).
 */
class MegClaimsTest {
    /** Said live with no command sent: a deed that never happened, on the road the worst kind. */
    @Test fun aDeedUnderWayWithNoCommandIsAClaim() {
        listOf("Removing the last stop from your route now.", "Adding a Shell stop to your route now.", "Taking you to Hebbal now.",
            "Sure! Cancelling that for you.").forEach { assertTrue(it, MegClaims.claims(it)) }
        listOf("Taking a break sounds lovely.", "I love adding songs to a road trip.", "Kal ka plan mast hai!")
            .forEach { assertFalse(it, MegClaims.claims(it)) }
    }

    @Test fun aClaimOfAnActionIsSeen() {
        listOf(
            "Done, destination set to the airport!", "I've turned the volume down.", "Playing some jazz now.", "I'll put on something soft.",
            "Setting Indiranagar as the destination now.", "Okay. Starting navigation to the airport.", "I'll message your wife that you're late.",
            "Let me find some food nearby.", "I've noted it.", "Airport ka destination daal rahi hoon.", "Gaana laga diya!",
            "Traffic lights wala uncle itna slow tha ki maine apni playlist do baar complete kar di.", "Music chalata hoon.",
            "Theek hai, laga dungi.", "Volume lowered, enjoy.",
        ).forEach { assertTrue(it, MegClaims.claims(it)) }
    }

    @Test fun talkAndOffersAreNoClaim() {
        listOf(
            "I can't control the AC from here.", "Want me to find a coffee place nearby?", "I can put some music on. What mood are you in?",
            "Traffic ne humein hostage kar liya hai.", "Chalo, thoda saath baat karti hoon.", "Main yahin hoon.", "I'm not sure about that one.",
            "Two kids were playing cricket on the highway divider.", "Batao kya gaana chalaoon?", "Thoda music chala doon?",
            "I'm Meg, your co-driver in the car.", "That sounds heavy. Let's take a calm breath.", "Somewhere nice, but where?",
        ).forEach { assertFalse(it, MegClaims.claims(it)) }
    }

    @Test fun askedAgainTheDriversWordsCarryANoteAndNothingElseChanges() {
        val first = MegHarness.messages(BrainFacts(time = "Monday"), emptyList(), "make the airport my destination")
        val again = MegClaims.unclaim(first)
        assertEquals(first.size, again.size)
        assertEquals(first.dropLast(1), again.dropLast(1))
        assertTrue(again.last().content.startsWith("make the airport my destination\n\n(A note from the car"))
        assertEquals("user", again.last().role)
    }

    @Test fun theSecondRoundIsToldTheDriversLanguageEvenAfterTheNote() {
        val turn = BrainTurn(null, listOf("navigate to airport"))
        fun rule(said: String, note: Boolean): String {
            val first = MegHarness.messages(BrainFacts(time = "Monday"), emptyList(), said).let { if (note) MegClaims.unclaim(it) else it }
            return MegHarness.report(first, turn, "Done. Starting navigation to Airport.").last().content
        }
        assertTrue(rule("put the airport in the maps", note = false).contains("answer in plain English only"))
        assertTrue(rule("make the airport my destination", note = true).contains("answer in plain English only"))
        assertTrue(rule("airport ka destination daal do", note = true).contains("answer in Hinglish"))
    }

    @Test fun aNoteIsToldAsANoteSoNoReminderIsPromised() {
        val out = Outcome.Done(listOf(Effect.Remember("buy milk")), "Got it: buy milk.")
        val t = MegHarness.telling(null, out, null) as Telling.Retell
        assertTrue(t.happened, "nothing will remind the driver later" in t.happened)
        assertEquals("Got it: buy milk.", t.fallback)
    }

    @Test fun herJokeAngleSentAsACommandIsNotTheDrivers() {
        val sent = MegHarness.messages(BrainFacts(time = "Monday", seed = 0), emptyList(), "ek joke sunao")
        val topic = Regex("about (.+?)\\. Never").find(sent.first().content)!!.groupValues[1]
        assertEquals(listOf("play $topic pun joke"), MegClaims.leaked(listOf("play $topic pun joke", "volume down"), sent, "ek joke sunao"))
        assertEquals(listOf("play joke songs"), MegClaims.leaked(listOf("play joke songs"), sent, "play something fun"))
        // The driver's own topic is theirs to ask for.
        val asked = "play some $topic songs"
        assertEquals(emptyList<String>(), MegClaims.leaked(listOf("play $topic songs"), sent, asked))
        assertTrue(MegClaims.jokeNotCommand(listOf("play x")).contains("tell it now in words"))
    }

    @Test fun anAskingTagAtTheEndStillMeansSheWaits() {
        assertTrue(MegBrain.reply("[gently] Want me to put on something soothing? [asking]")!!.asks)
        assertTrue(MegBrain.reply("[warmly] Tell me where you're headed. [asking]")!!.asks)
        assertEquals("Tell me where you're headed.", MegBrain.reply("[warmly] Tell me where you're headed. [asking]")!!.text)
        assertFalse(MegBrain.reply("[warmly] Have a lovely drive.")!!.asks)
    }

    @Test fun herOwnWordsWithAQuestionAfterActingStillCount() {
        val words = BrainReply(Mood.Warm, "Turned it down. Better?", asks = true)
        val out = Outcome.Done(listOf(Effect.StepVolume(-3)), "Quieter.")
        assertEquals(Telling.Words(words), MegHarness.telling(words, out, null))
    }

    @Test fun theMessagesSentToTheModelAreUnchangedByTheNote() {
        // The system prompt stays the first message, and the history is not touched: only the driver's last words carry the note.
        val first = listOf(BrainMessage("system", "s"), BrainMessage("user", "a"), BrainMessage("assistant", "b"), BrainMessage("user", "c"))
        assertEquals(listOf("s", "a", "b"), MegClaims.unclaim(first).dropLast(1).map { it.content })
        // No driver's words last (never the case in a turn): nothing to ask again, the messages go as they are.
        assertEquals(first.dropLast(1), MegClaims.unclaim(first.dropLast(1)))
    }
}
