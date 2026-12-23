package dev.kuntal.cockpit.voice.core

import dev.kuntal.cockpit.data.AppEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What the chat model may not do alone (guard G-06, G-07): she asks, and a yes does it; what the driver says directly is as quick as
 * before. Phrases as the model sends them, and the driver's words as speech recognition delivers them.
 */
class ChatAsksTest {
    private val phonepe = AppEntry("PhonePe", "com.phonepe.app", "")
    private val ctx = PlanContext(Lang.En, apps = { listOf(phonepe) }, memos = { listOf(Memo(1, 1, "locker code 4417"), Memo(2, 2, "parked at gate 3")) })

    private fun fromModel(phrase: String, heard: String = "") = Planner.plan(ActForms.parse(listOf(phrase), heard).single(), ctx)
    private fun fromDriver(said: String) = Planner.plan(LocalGrammar.parse(said)!!.command, ctx)
    private fun Outcome.yes(): Outcome = Planner.answer((this as Outcome.Ask).question, "haan", ctx)

    @Test fun `a number from a song title is asked about, and a yes dials it`() {
        val out = fromModel("call +1 900 555 0199", heard = "what song is this")
        assertTrue("$out", out is Outcome.Ask)
        assertTrue((out as Outcome.Ask).says, out.says.startsWith("Call ") && out.says.endsWith("You didn't say that number."))
        val done = out.yes()
        assertTrue("$done", done is Outcome.Done && done.effects.single() is Effect.Call)
        val no = Planner.answer(out.question, "nahi", ctx)
        assertTrue("$no", no !is Outcome.Done)
    }

    @Test fun `a number the driver said is dialled at once, written or spoken`() {
        assertTrue(fromModel("call 9845012345", heard = "um mere bhai ko 98450 12345 pe phone lagao") is Outcome.Done)
        assertTrue(fromModel("call 9845012345", heard = "dial nine eight four five zero one two three four five") is Outcome.Done)
    }

    @Test fun `what the driver says directly stays as quick as today`() {
        assertTrue(fromDriver("call 98450 12345") is Outcome.Done)
        assertTrue(fromDriver("unblock PhonePe") is Outcome.Done)
        assertTrue(fromDriver("forget everything") is Outcome.Done)
    }

    @Test fun `the model lifting a limit or erasing notes is asked about, and a yes does it`() {
        for (p in listOf("unblock PhonePe", "turn screen control on", "use apps while driving", "forget everything", "forget the locker code")) {
            val out = fromModel(p)
            assertTrue("$p -> $out", out is Outcome.Ask)
            assertTrue("$p after yes", out.yes() is Outcome.Done)
        }
        assertEquals("Forget everything I remember for you?", (fromModel("forget everything") as Outcome.Ask).says)
    }

    @Test fun `what keeps a limit, or calls a contact by name, needs no question`() {
        for (p in listOf("block PhonePe", "turn screen control off", "remember the locker code is 4417", "play Tum Hi Ho")) {
            assertTrue(p, fromModel(p) !is Outcome.Ask)
        }
        assertTrue("a contact by name is the driver's own phone book", !(ActForms.parse(listOf("call Rahul")).single() as MegCommand.Call).fromChat)
    }

    @Test fun `closing every app is asked about from the chat, closing one stays quick`() {
        val all = fromModel("close everything")
        assertEquals("Close every app, Maps too?", (all as Outcome.Ask).says)
        assertTrue(fromModel("close youtube") !is Outcome.Ask)
        assertTrue("the driver's own words", fromDriver("sab band karo") !is Outcome.Ask)
    }

    @Test fun `cancelling a reminder the driver did not speak of is asked about from the chat`() {
        val cake = ctx.copy(reminders = { listOf(Reminder(1, Long.MAX_VALUE, "pick up the cake", 1)) })
        fun model(heard: String) = Planner.plan(ActForms.parse(listOf("cancel the cake reminder"), heard).single(), cake)
        val out = model("what song is this")
        assertTrue("$out", out is Outcome.Ask)
        val done = Planner.answer((out as Outcome.Ask).question, "haan", cake)
        assertTrue("$done", done is Outcome.Done && done.effects.single() is Effect.Unremind)
        assertTrue("the driver's own words", model("I don't need that cake reminder any more") is Outcome.Done)
        assertTrue("in Hindi", model("cake wali baat yaad mat dilana") is Outcome.Done)
        assertTrue("without the chat", Planner.plan(LocalGrammar.parse("cancel the cake reminder")!!.command, cake) is Outcome.Done)
    }

    @Test fun `in a row of commands, the ones before go ahead and the call waits for the yes`() {
        val cmds = ActForms.parse(listOf("volume 12", "call +1 900 555 0199"))
        val out = Planner.plan(MegCommand.Multi(cmds), ctx)
        assertTrue("$out", out is Outcome.Ask && out.before.isNotEmpty())
    }
}
