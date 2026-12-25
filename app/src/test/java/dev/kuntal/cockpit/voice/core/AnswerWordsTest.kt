package dev.kuntal.cockpit.voice.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Answers in everyday words to her questions: a yes with its verb, a no with a reason, a place at "Where to?", one of many Rahuls. */
class AnswerWordsTest {
    private fun one(name: String, n: String, vararg more: PhoneNumber) = Contact(name, listOf(PhoneNumber(n, NumberType.Mobile)) + more)
    private val aarav = one("Aarav Mehta", "1")
    private val mom = one("Mom", "2")
    private val sharma = one("Rahul Sharma", "11")
    private val verma = one("Rahul Verma", "12", PhoneNumber("13", NumberType.Work))
    private val rahuls = listOf(sharma, verma, one("Rahul Khan", "14"), one("Rahul Nair", "15"))
    private fun ctx(vararg c: Contact) = PlanContext(Lang.En, contacts = { c.toList() })
    private val ctx = ctx(aarav, mom, sharma, verma)

    private val trip = Question.Confirm(MegCommand.Navigate("office"), "Start navigation", "Not now")
    private val call = Question.Confirm(MegCommand.Call("Aarav Mehta"), "Aarav Mehta", "Someone else")
    private val delete = Question.Confirm(MegCommand.ResetTrip(confirmed = true), "Reset", "Keep it")

    private fun answer(q: Question, s: String, c: PlanContext = ctx) = Planner.answer(q, s, c)
    private fun to(o: Outcome) = (o as? Outcome.Done)?.nav?.destination
    private fun dialled(o: Outcome) = (o as? Outcome.Done)?.effects?.filterIsInstance<Effect.Call>()?.singleOrNull()?.number
    private fun plan(s: String, c: PlanContext = ctx) = Planner.plan(LocalGrammar.parse(s)!!.command, c)

    /** [said] and then the answers [replies], as the controller runs them; what the last one came to. */
    private fun talk(said: String, c: PlanContext, vararg replies: String): Outcome = replies.fold(plan(said, c)) { o, s ->
        val ask = o as Outcome.Ask
        Compound.then(Planner.answer(ask.question, s, c), ask.after, c, Answered(ask.question, s))
    }

    // ---- a no ----

    @Test fun `a refusal with a word more is not a place to go`() {
        for (s in listOf("nahi abhi nahi", "nahi baad mein", "no not today", "no later", "no holiday today", "nahi zaroorat nahi", "no good", "nahi bhai",
            "nahi jaana hai", "no not going", "nahi yaar aaj nahi", "no leave me alone", "no we are not", "of course not")) {
            assertEquals(s, Outcome.Say("Okay, leaving it."), answer(trip, s))
        }
    }

    @Test fun `a no with a place or a person still changes it`() {
        assertEquals("airport", to(answer(trip, "no, the airport")))
        assertEquals("holiday inn", to(answer(trip, "no, the Holiday Inn")))
        assertEquals("good shepherd hospital", to(answer(trip, "no, Good Shepherd Hospital")))
        assertEquals("airport", to(answer(trip, "nahi airport chalo")))
        assertEquals("2", dialled(answer(call, "no Mom")))
        assertEquals("a no and a yes at once is asked again", trip, (answer(trip, "no yes") as Outcome.Ask).question)
    }

    // ---- a yes ----

    @Test fun `a yes with the question's own verb is a yes`() {
        for (s in listOf("haan chalo", "haan ji chalo", "theek hai chalo", "yes chalo", "haan chalte hain", "yes navigate", "yes start",
            "yes let's go", "haan bhai", "of course", "absolutely", "haan bhai chalo", "ok go ahead", "start navigation")) assertEquals(s, "office", to(answer(trip, s)))
        for (s in listOf("haan lagao", "haan laga do", "yes call aarav", "ok call him", "yes call him", "haan aarav ko call karo", "haan call karo")) {
            assertEquals(s, "1", dialled(answer(call, s)))
        }
        for (s in listOf("haan uda do", "haan hata do", "yes delete it", "haan delete karo", "yes reset it", "yes reset", "reset")) {
            assertEquals(s, listOf(Effect.ResetTrip), (answer(delete, s) as Outcome.Done).effects)
        }
        assertEquals(MegCommand.Yes, LocalGrammar.parseAnswer("haan navigation band kar do"))
    }

    @Test fun `a yes that waits, stops or begins something else is not one`() {
        for (s in listOf("yes stop", "haan ruko", "okay wait", "yes later", "yes but change it", "of course not", "ok call", "ok navigate",
            "yes bank", "chalo ghar")) {
            assertTrue(s, LocalGrammar.parseAnswer(s) != MegCommand.Yes)
        }
        assertEquals("another place", "airport", to(answer(trip, "haan airport chalo")))
    }

    @Test fun `the cards' own words answer the question they stand under`() {
        for (s in listOf("keep it", "yes keep it", "haan rakho", "haan rakh lo")) assertEquals(s, Outcome.Say("Okay, leaving it."), answer(delete, s))
        val area = Question.Confirm(MegCommand.ResetTrip(confirmed = true), "Keep it", "Not now")
        for (s in listOf("keep it", "yes keep it", "haan rakh lo")) assertTrue(s, answer(area, s) is Outcome.Done)
        assertEquals(Outcome.Say("Okay, leaving it."), answer(area, "not now"))
    }

    // ---- "Where to?" ----

    @Test fun `home is a destination`() {
        for (s in listOf("home", "ghar", "go home", "chalo ghar", "haan ghar", "take me home", "Home.")) {
            assertEquals(s, "home", to(answer(Question.Destination, s)))
        }
        assertEquals("airport", to(answer(Question.Destination, "chalo airport")))
        assertEquals("airport", to(answer(Question.Destination, "no, the airport")))
        assertEquals("5 church street", to(answer(Question.Destination, "5 church street")))
        assertEquals("said on its own it is Cockpit's Home screen", MegCommand.OpenScreen("home"), LocalGrammar.parse("go home")?.command)
    }

    @Test fun `a whole address is a destination, refusals and thinking aloud are not`() {
        val address = "phoenix marketcity whitefield main road mahadevapura bengaluru"
        assertEquals(address, to(answer(Question.Destination, address)))
        for (s in listOf("nahi rehne do", "no later", "no not today", "no forget it", "nahi jaana hai")) {
            assertEquals(s, Outcome.Say("Okay, leaving it."), answer(Question.Destination, s))
        }
        for (s in listOf("i'm not sure", "let me see", "mujhe nahi pata", "pata nahi", "haan", "haan chalo", "wait let me think",
            "yaar kal wali movie bahut achhi thi na", "i told you we are not going there today")) {
            assertEquals(s, Question.Destination, (answer(Question.Destination, s) as? Outcome.Ask)?.question)
        }
    }

    // ---- one of several ----

    @Test fun `number one and option two pick`() {
        mapOf("number one" to 0, "option one" to 0, "option two" to 1, "second option" to 1, "the first one" to 0, "number 2" to 1, "doosra wala" to 1,
            "the second one" to 1, "one" to 0, "first" to 0, "option number three" to 2, "पहला वाला" to 0).forEach { (s, i) ->
            assertEquals(s, MegCommand.Pick(i), LocalGrammar.parseAnswer(s))
        }
    }

    @Test fun `the fourth Rahul can be named and nobody unseen is dialled by place`() {
        val c = ctx(*rahuls.toTypedArray())
        val ask = plan("call rahul", c) as Outcome.Ask
        assertTrue(ask.says, "4 people" in ask.says && "full name" in ask.says)
        assertEquals(3, ask.question.options.size)
        assertEquals("15", dialled(answer(ask.question, "rahul nair", c)))
        assertEquals("15", dialled(answer(ask.question, "no, Rahul Nair", c)))
        assertEquals("the last card", "14", dialled(answer(ask.question, "the last one", c)))
        for (s in listOf("not the first one", "the other one", "not nair")) assertTrue(s, answer(ask.question, s, c) is Outcome.Ask)
        val text = plan("tell rahul i am late", c) as Outcome.Ask
        assertTrue(text.says, "4 people" in text.says)
        assertEquals("15", ((answer(text.question, "rahul nair", c) as Outcome.Done).effects.single() as Effect.Message).number)
        assertTrue("I found 2 people called Rahul. Which one?" == (plan("call rahul") as Outcome.Ask).says)
    }

    // ---- the rest of the request ----

    @Test fun `the Rahul chosen for the call is the one written to`() {
        val done = talk("call rahul and tell him i am late", ctx, "first") as Outcome.Done
        assertEquals(listOf(Effect.Call("11"), Effect.Message("11", "I am late.")), done.effects)
        val typed = talk("call rahul and tell him i am late", ctx, "verma", "office") as Outcome.Done
        assertEquals(listOf(Effect.Call("13"), Effect.Message("12", "I am late.")), typed.effects)
        val twins = ctx(Contact("Rahul", listOf(PhoneNumber("21", NumberType.Mobile)), 1), Contact("Rahul", listOf(PhoneNumber("22", NumberType.Mobile)), 2))
        val twin = talk("call rahul and tell him i am late", twins, "second") as Outcome.Done
        assertEquals(listOf(Effect.Call("22"), Effect.Message("22", "I am late.")), twin.effects)
        val both = talk("call rahul and tell mom i am late", ctx, "first") as Outcome.Done
        assertEquals("somebody else's message is theirs", Effect.Message("2", "I am late."), both.effects[1])
    }

    @Test fun `no to one part leaves the others and cancel drops them`() {
        val no = talk("reset trip and navigate to office", ctx, "no") as Outcome.Done
        assertEquals("office", no.nav?.destination)
        assertTrue(no.says, no.says.startsWith("Okay, leaving it. "))
        assertFalse(no.effects.any { it is Effect.ResetTrip })
        assertEquals("airport", to(talk("call rahul and navigate to the airport", ctx, "no")))
        for (s in listOf("cancel", "cancel that")) assertEquals(s, Outcome.Say("Okay, leaving it."), talk("reset trip and navigate to office", ctx, s))
        assertEquals("he is not written to either", Outcome.Say("Okay, leaving it."), talk("call rahul and tell him i am late", ctx, "no"))
        assertEquals(Outcome.Say("Okay, leaving it."), talk("call rahul and tell him i am late", ctx, "verma", "no"))
    }

    // ---- the people called by what they do ----

    @Test fun `the doctor is saved as Doctor`() {
        val c = ctx(one("Doctor", "31"), one("The Cake Shop", "32"), one("Office", "33"), one("Plumber Raju", "34"))
        mapOf("call the doctor" to "31", "call the cake shop" to "32", "call the office" to "33", "call the plumber" to "34", "call my office" to "33")
            .forEach { (s, n) -> assertEquals(s, n, dialled(plan(s, c))) }
        assertEquals(MegCommand.Call("112"), ((plan("call the police", c) as Outcome.Ask).question as Question.Confirm).then)
    }
}
