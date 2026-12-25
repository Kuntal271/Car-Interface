package dev.kuntal.cockpit.voice

import dev.kuntal.cockpit.voice.core.Contact
import dev.kuntal.cockpit.voice.core.Effect
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.LocalGrammar
import dev.kuntal.cockpit.voice.core.MediaOp
import dev.kuntal.cockpit.voice.core.MegCommand
import dev.kuntal.cockpit.voice.core.Memo
import dev.kuntal.cockpit.voice.core.Memory
import dev.kuntal.cockpit.voice.core.MemoryReplies
import dev.kuntal.cockpit.voice.core.NumberType
import dev.kuntal.cockpit.voice.core.Outcome
import dev.kuntal.cockpit.voice.core.PhoneNumber
import dev.kuntal.cockpit.voice.core.PlanContext
import dev.kuntal.cockpit.voice.core.Compound
import dev.kuntal.cockpit.voice.core.Planner
import dev.kuntal.cockpit.voice.core.Question
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Meg's memory, messages and several commands in one breath. */
class MegMemoryTest {
    private fun cmd(text: String) = LocalGrammar.parse(text)?.command
    private val hour = 3_600_000L
    private val now = 1_765_000_000_000L
    private val memos = listOf(
        Memo(1, now - 2 * hour, "i parked on level 3 pillar b12"),
        Memo(2, now - 30 * 24 * hour, "the locker code is 4521"),
    )
    private val mom = Contact("Mom", listOf(PhoneNumber("+91 98450 11111", NumberType.Home), PhoneNumber("+91 98450 22222", NumberType.Mobile)))
    private val rahuls = listOf(
        Contact("Rahul Sharma", listOf(PhoneNumber("+91 90000 00001", NumberType.Mobile)), 1),
        Contact("Rahul Verma", listOf(PhoneNumber("+91 90000 00002", NumberType.Mobile)), 2),
    )
    private val ctx = PlanContext(Lang.En, contacts = { listOf(mom) + rahuls }, memos = { memos }, nowMs = { now })
    private fun plan(text: String, c: PlanContext = ctx) = Planner.plan(cmd(text)!!, c)

    @Test fun rememberPhrases() {
        assertEquals(MegCommand.Remember("i parked on level 3"), cmd("Remember I parked on level 3"))
        assertEquals(MegCommand.Remember("the locker code is 42"), cmd("Hey Meg, remember that the locker code is 42"))
        assertEquals(MegCommand.Remember("gaadi level 3 pe hai"), cmd("gaadi level 3 pe hai yaad rakhna"))
        assertEquals(MegCommand.Recall("park"), cmd("Where did I park?"))
        assertEquals(MegCommand.Recall("park"), cmd("gaadi kahan park ki"))
        assertEquals(MegCommand.Recall(null), cmd("What do you remember?"))
        assertEquals(MegCommand.Forget(null), cmd("forget that"))
        assertEquals(MegCommand.Forget(null, all = true), cmd("forget everything"))
        assertEquals(MegCommand.Forget("the locker code"), cmd("forget about the locker code"))
        assertEquals(MegCommand.Recall("locker code", loose = true), cmd("What's the locker code?"))
    }

    @Test fun recallingNotes() {
        assertEquals("You told me 2 hours ago: you parked on level 3 pillar b12.", (plan("where did I park") as Outcome.Say).says)
        assertEquals("You told me 30 days ago: the locker code is 4521.", (plan("what's the locker code") as Outcome.Say).says)
        // a general question with no note is not hers
        // A "what's the ..." with no note is not a note question: the chat answers it (it used to be "quick commands only").
        assertEquals(Outcome.Pass(dev.kuntal.cockpit.voice.core.Replies(Lang.En).offlineOnly()), plan("what's the weather"))
        val none = ctx.copy(memos = { emptyList() })
        assertTrue((plan("where did I park", none) as Outcome.Say).says.startsWith("You haven't told me where you parked"))
        assertTrue((plan("what do you remember") as Outcome.Say).says.startsWith("2 notes. You parked on level 3"))
    }

    @Test fun rememberingReplacesTheSameSubject() {
        val o = plan("remember I parked at B2 near the lift") as Outcome.Done
        assertEquals(listOf(Effect.Remember("i parked at b2 near the lift")), o.effects)
        assertEquals("Updated: you parked at b2 near the lift.", o.says)
        assertEquals(1, Memory.replaced(memos, "the locker code is 77").size)
        assertTrue(Memory.replaced(memos, "my gym bag is in the boot").isEmpty())
        assertEquals("Got it: your gym bag is in the boot.", (plan("remember my gym bag is in the boot") as Outcome.Done).says)
    }

    @Test fun forgetting() {
        assertEquals(listOf(Effect.Forget(setOf(1L))), (plan("forget that") as Outcome.Done).effects)
        assertEquals(listOf(Effect.Forget(setOf(2L))), (plan("forget the locker code") as Outcome.Done).effects)
        assertEquals(listOf(Effect.Forget(setOf(1L, 2L))), (plan("forget everything") as Outcome.Done).effects)
    }

    /** "Forget the last one" was taken for a reminder called "last"; "the cake one" still is a reminder. */
    @Test fun theLastOneIsANoteTheCakeOneAReminder() {
        assertEquals(MegCommand.Forget(null), cmd("forget the last one"))
        assertEquals(MegCommand.CancelReminder("cake"), cmd("forget the cake one"))
    }

    /** One word shared with another note is not enough to delete it or read it out. */
    @Test fun aNoteAboutSomethingElseIsLeftAlone() {
        val locker = ctx.copy(memos = { listOf(Memo(2, now - 22 * 24 * hour, "the locker code is 42")) })
        assertTrue("${plan("forget the gym code", locker)}", plan("forget the gym code", locker) is Outcome.Say)
        assertTrue(plan("what's the wifi code", locker) is Outcome.Pass)
        assertTrue((plan("what is the locker number", locker) as Outcome.Say).says.contains("42"))
        assertTrue((plan("what's the code", locker) as Outcome.Say).says.contains("42"))
        val ask = plan("forget the gym locker code", locker) as Outcome.Ask
        assertEquals("Forget this one: the locker code is 42?", ask.says)
        assertEquals(listOf(Effect.Forget(setOf(2L))), (Planner.answer(ask.question, "yes", locker) as Outcome.Done).effects)
        assertEquals(listOf(Effect.Forget(setOf(2L))), (plan("forget the note about the locker", locker) as Outcome.Done).effects)
    }

    /** "Again" and "I told you" are how she is asked, not what the note is about. */
    @Test fun theCodeAgainIsTheCode() {
        val locker = ctx.copy(memos = { listOf(Memo(2, now - 22 * 24 * hour, "the locker code is 42")) })
        for (s in listOf("what's the code again", "what was the code again", "what's that code i told you", "do you remember the code i told you", "what was the code i gave you",
            "what was the locker code i told you yesterday")) assertTrue(s, (plan(s, locker) as Outcome.Say).says.contains("42"))
        assertEquals(listOf(Effect.Forget(setOf(2L))), (plan("forget the code i told you", locker) as Outcome.Done).effects)
        assertTrue("which one is not sure", plan("forget the old code", locker) is Outcome.Ask)
        assertTrue(plan("what was the gym code i told you", locker) is Outcome.Say && !(plan("what was the gym code i told you", locker) as Outcome.Say).says.contains("42"))
        assertEquals("the chat gets it too", 1, Memory.find(locker.memos(), "can you tell me the code please").size)
        val two = listOf(Memo(4, now, "call the bank again"), Memo(2, now - hour, "the locker code is 42"))
        assertEquals(listOf(2L), Memory.find(two, "code again").map { it.id })
    }

    @Test fun aParkingSpotSaidByItsNumberIsASpot() {
        for (n in listOf("my parking spot number is 45", "my parking number is 45", "parking is on level 3 near the ticket counter", "my parking bay is b 12")) {
            val c = ctx.copy(memos = { listOf(Memo(5, now, n)) })
            assertEquals(n, "You told me just now: ${Memory.toYou(n, Lang.En)}.", (plan("where did I park", c) as Outcome.Say).says)
            assertTrue(n, Effect.Forget(setOf(5L)) in (plan("forget where I parked", c) as Outcome.Done).effects)
            assertEquals(n, listOf(5L), Memory.replaced(c.memos(), "i parked on level 9").map { it.id })
        }
        for (n in listOf("the parking pass number is 4521", "the parking spot rent is 2000", "parking pass for level 3 is 4521", "the parking level 3 pass is 4521",
            "the parking attendant's number is 98450 11111", "parking number is 9845011111")) assertTrue(n, !Memory.spot(n))
    }

    @Test fun aParkingSpotReplacesOnlyAParkingSpot() {
        val pass = Memo(3, now - hour, "the parking pass code is 4521")
        assertEquals(listOf(1L), Memory.replaced(memos + pass, "i parked on level 5").map { it.id })
        assertEquals(listOf(1L), Memory.replaced(memos + pass, "my parking spot is b12").map { it.id })
        assertEquals("near a ticket counter is a spot too", listOf(1L), Memory.replaced(memos + pass, "i parked by the ticket counter").map { it.id })
        assertTrue((plan("where did I park", ctx.copy(memos = { memos + pass })) as Outcome.Say).says.contains("level 3"))
        assertTrue((plan("where did I park", ctx.copy(memos = { listOf(pass) })) as Outcome.Say).says.startsWith("You haven't told me"))
        assertEquals(listOf(Effect.Forget(setOf(3L))), (plan("forget the parking pass code", ctx.copy(memos = { memos + pass })) as Outcome.Done).effects)
    }

    @Test fun messages() {
        val o = plan("Tell Mom we'll be late") as Outcome.Done
        assertEquals(listOf(Effect.Message("+91 98450 22222", "We'll be late.")), o.effects)       // the mobile, not the home line
        assertEquals("Message to Mom is ready: “We'll be late.” Tap send.", o.says)
        assertEquals(MegCommand.Message("hum late honge", name = "mom"), cmd("mom ko bolo ki hum late honge"))
        val ask = plan("message rahul I'm on my way") as Outcome.Ask
        assertEquals("I'm on my way.", (ask.question as Question.PickContact).message)
        val picked = Planner.answer(ask.question, "second", ctx) as Outcome.Done
        assertEquals(listOf(Effect.Message("+91 90000 00002", "I'm on my way.")), picked.effects)
        assertTrue((plan("tell priya hello there") as Outcome.Say).says.contains("Priya"))
        assertNull(cmd("tell me a joke")?.let { it as? MegCommand.Message })
    }

    @Test fun severalCommandsInOneBreath() {
        assertEquals(
            MegCommand.Multi(listOf(MegCommand.Navigate("airport"), MegCommand.Media(MediaOp.Next))),
            cmd("navigate to the airport and next song"),
        )
        // a song title with "and" in it stays one song
        assertTrue(cmd("play rock and roll") is MegCommand.PlayMusic)
        val o = plan("navigate to the airport and tell mom I'm on my way") as Outcome.Done
        assertEquals(2, o.effects.size)
        assertTrue(o.effects[1] is Effect.Message)
        assertEquals("airport", o.nav?.destination)
        // "her" is the person named before
        val her = plan("call mom and then tell her we'll be late") as Outcome.Ask          // Mom has two numbers: which one?
        val done = Compound.then(Planner.answer(her.question, "mobile", ctx), her.after, ctx) as Outcome.Done
        assertEquals(listOf(Effect.Call("+91 98450 22222"), Effect.Message("+91 98450 22222", "We'll be late.")), done.effects)
    }

    @Test fun aQuestionInTheMiddleKeepsTheRest() {
        val ask = plan("call rahul and then next song") as Outcome.Ask
        assertEquals(listOf(MegCommand.Media(MediaOp.Next)), ask.after)
        val done = Compound.then(Planner.answer(ask.question, "first", ctx), ask.after, ctx) as Outcome.Done
        assertEquals(listOf(Effect.Call("+91 90000 00001"), Effect.Media(MediaOp.Next)), done.effects)
    }

    @Test fun confirmQuestion() {
        val q = Question.Confirm(MegCommand.Navigate("office"), "Start navigation", "Not now")
        assertTrue((Planner.answer(q, "yes", ctx) as Outcome.Done).effects.single() is Effect.OpenUrl)
        assertEquals("Okay, leaving it.", (Planner.answer(q, "no", ctx) as Outcome.Say).says)
        assertTrue(Planner.answer(q, "blah blah", ctx) is Outcome.Ask)
    }

    @Test fun sayingNotesBack() {
        assertEquals("you're at the gate", Memory.toYou("i m at the gate", Lang.En))
        assertEquals("aapne gaadi level 3 pe park ki", Memory.toYou("maine gaadi level 3 pe park ki", Lang.Hinglish))
        assertEquals("just now", MemoryReplies(Lang.En).ago(30_000))
        assertEquals("yesterday", MemoryReplies(Lang.En).ago(30 * hour))
    }
}
