package dev.kuntal.cockpit.voice.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Night M12: the answers people give when she got it wrong, or when they point instead of naming. */
class AnswerTalkTest {
    private fun num(n: String, t: NumberType = NumberType.Mobile) = PhoneNumber(n, t)
    private val ankit = Contact("Ankit", listOf(num("1")))
    private val rohit = Contact("Rohit", listOf(num("2")))
    private val sharma = Contact("Rahul Sharma", listOf(num("3")))
    private val verma = Contact("Rahul Verma", listOf(num("4")))
    private val mom = Contact("Mom", listOf(num("5"), num("6", NumberType.Work)))
    private val ctx = PlanContext(Lang.En, contacts = { listOf(ankit, rohit, sharma, verma, mom) })
    private fun answer(q: Question, s: String) = Planner.answer(q, s, ctx)
    private fun dialled(o: Outcome) = ((o as? Outcome.Done)?.effects?.singleOrNull() as? Effect.Call)?.number

    private val sure = Question.Confirm(MegCommand.Call("Ankit"), "Ankit", "Someone else")

    @Test fun `no, Rohit calls Rohit`() {
        listOf("no Rohit", "no, I meant Rohit", "Rohit", "nahi Rohit").forEach { assertEquals(it, "2", dialled(answer(sure, it))) }
        assertTrue("which Rahul", (answer(sure, "no Rahul") as Outcome.Ask).question is Question.PickContact)
        assertTrue("which number", (answer(sure, "no, Mom") as Outcome.Ask).question is Question.PickNumber)
        assertEquals("talk is asked again", sure, (answer(sure, "the blue one") as Outcome.Ask).question)
    }

    @Test fun `yes and no in more words`() {
        listOf("correct", "that's right", "exactly", "yes please call him", "wahi").forEach { assertEquals(it, "1", dialled(answer(sure, it))) }
        listOf("wrong", "galat", "not him", "wrong person").forEach { assertTrue(it, answer(sure, it) is Outcome.Say) }
    }

    @Test fun `a trip offered is changed to another place`() {
        val q = Question.Confirm(MegCommand.Navigate("Office"), "Start navigation", "Not now")
        assertEquals("airport", (answer(q, "no, the airport") as Outcome.Done).nav?.destination?.lowercase())
        assertEquals("talk goes nowhere", q, (answer(q, "no leave me alone") as? Outcome.Ask)?.question ?: q)
        assertTrue((answer(q, "no leave me alone") as? Outcome.Done)?.nav == null)
    }

    /** Night M13: it said "What should the message say?" and closed the mic. */
    @Test fun `text Rahul with two of them asks which, then what`() {
        val which = Planner.plan(LocalGrammar.parse("text rahul")!!.command, ctx) as Outcome.Ask
        val what = answer(which.question, "Verma") as Outcome.Ask
        assertEquals(Question.WriteMessage(verma), what.question)
        assertEquals("I am late.", ((answer(what.question, "I am late") as Outcome.Done).effects.single() as Effect.Message).body)
    }

    @Test fun `the other one, the last one and not this one`() {
        val two = Question.PickContact(listOf(sharma, verma))
        listOf("not Sharma", "the last one", "the other one", "no the other one", "aakhri wala", "no Verma").forEach { assertEquals(it, "4", dialled(answer(two, it))) }
        assertEquals("5 or 6, a new command", Question.PickNumber(mom), (answer(two, "actually call Mom") as Outcome.Ask).question)
        val three = Question.PickContact(listOf(ankit, sharma, verma))
        assertEquals("of three, the other one is not clear", three, (answer(three, "the other one") as Outcome.Ask).question)
        assertEquals("4", dialled(answer(three, "the last one")))
        val number = Question.PickNumber(mom)
        listOf("no the other one", "not the mobile", "the last one").forEach { assertEquals(it, "6", dialled(answer(number, it))) }
        val nav = NavSession("Pune", "Pune", stops = listOf("Indian Oil", "Shell"))
        val stops = Question.PickStop(listOf(0 to "Indian Oil", 1 to "Shell"))
        listOf("the other one", "not Indian Oil", "the last one").forEach { s ->
            assertEquals(s, listOf("Indian Oil"), (Planner.answer(stops, s, ctx.copy(nav = nav)) as Outcome.Done).nav?.stops)
        }
    }

    /** The car reached a stop while she asked, so the ones asked about moved up a place. */
    @Test fun `the stop named comes off, wherever it stands by then`() {
        val q = Question.PickStop(listOf(1 to "Cafe Noir", 2 to "Cafe Max"))
        val now = ctx.copy(nav = NavSession("Pune", "Pune", stops = listOf("Cafe Noir", "Cafe Max")))
        listOf("Cafe Noir", "the first one").forEach { assertEquals(it, listOf("Cafe Max"), (Planner.answer(q, it, now) as Outcome.Done).nav?.stops) }
        listOf("Cafe Max", "the second one").forEach { assertEquals(it, listOf("Cafe Noir"), (Planner.answer(q, it, now) as Outcome.Done).nav?.stops) }
        val gone = Planner.answer(q, "Cafe Noir", ctx.copy(nav = NavSession("Pune", "Pune", stops = listOf("Cafe Max"))))
        assertEquals(Outcome.Say("Cafe Noir is no longer on the route."), gone)
        val twins = ctx.copy(nav = NavSession("Pune", "Pune", stops = listOf("Shell", "Cafe", "Shell")))
        val second = Planner.answer(Question.PickStop(listOf(0 to "Shell", 2 to "Shell")), "the second one", twins) as Outcome.Done
        assertEquals(listOf<Effect>(Effect.RemoveStop(false, index = 2)), second.effects)
    }

    @Test fun `an accent in a stop's name is no matter`() {
        listOf("cafe", "coffee", "third wave cafe", "café").forEach { assertEquals(it, listOf(0), StopPick.hits(it, listOf("Third Wave Café", "Shell"))) }
        assertEquals(listOf(0), StopPick.hits("nandini", listOf("नंदिनी मिल्क पार्लर")))
    }
}
