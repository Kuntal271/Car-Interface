package dev.kuntal.cockpit.voice.core

import dev.kuntal.cockpit.voice.core.speech.HinglishScript
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** An accident, a breakdown, and where the car is, with no connection (night M32). */
class RoadHelpTest {
    private fun cmd(s: String) = LocalGrammar.parse(HinglishScript.forMeg(s))
    private fun plan(s: String, ctx: PlanContext = PlanContext(Lang.En)) = cmd(s)?.let { Planner.plan(it.command, ctx.copy(lang = it.lang)) }

    @Test fun anAccidentOffersTheEmergencyNumber() {
        for (s in listOf("accident ho gaya", "I had an accident", "एक्सीडेंट हो गया", "ambulance bulao", "I need an ambulance", "gaadi ka accident ho gaya hai", "emergency")) {
            val ask = plan(s) as? Outcome.Ask ?: throw AssertionError("$s: ${plan(s)}")
            assertEquals(s, MegCommand.Call("112"), (ask.question as Question.Confirm).then)
            assertTrue(ask.says, "112" in ask.says)
            assertTrue("offers only", ask.before.isEmpty())
        }
        listOf("accident insurance", "is there an accident on the road", "play accident", "search for emergency lights")
            .forEach { s -> assertTrue(s, ((plan(s) as? Outcome.Ask)?.question as? Question.Confirm)?.then != MegCommand.Call("112")) }
    }

    /** "Madad chahiye" and "bachao" went to the chat, which nobody reaches offline (the everyday tester). */
    @Test fun aCryForHelpIsTheSameOffer() {
        for (s in listOf("madad chahiye", "mujhe madad chahiye", "bachao", "bachao bachao", "koi bachao", "Meg, bachao", "मदद चाहिए", "बचाओ")) {
            val ask = plan(s) as? Outcome.Ask ?: throw AssertionError("$s: ${plan(s)}")
            assertEquals(s, MegCommand.Call("112"), (ask.question as Question.Confirm).then)
            assertTrue("$s: ${ask.says}", ask.says.startsWith("Hazard lights on kijiye.") && ask.before.isEmpty())
        }
        listOf("paise bachao", "petrol bachao tips", "play bachao", "madad").forEach { s ->
            assertTrue(s, ((plan(s) as? Outcome.Ask)?.question as? Question.Confirm)?.then != MegCommand.Call("112"))
        }
    }

    @Test fun aBreakdownOffersAMechanic() {
        for (s in listOf("gaadi kharab ho gayi", "gaadi kharab ho gayi hai", "my car broke down", "गाड़ी खराब हो गई", "gaadi start nahi ho rahi", "the car won't start")) {
            val ask = plan(s) as? Outcome.Ask ?: throw AssertionError("$s: ${plan(s)}")
            assertEquals(s, MegCommand.FindNearby("mechanic"), (ask.question as Question.Confirm).then)
        }
        val yes = Planner.answer((plan("gaadi kharab ho gayi") as Outcome.Ask).question, "haan", PlanContext(Lang.Hinglish)) as Outcome.Done
        assertEquals("mechanic", (yes.effects.single() as Effect.OpenUrl).nearby)
    }

    @Test fun whereAmIWithoutAFixSaysSo() {
        for (s in listOf("main kahan hoon", "मैं कहां हूं", "hum kahan hain", "where am I", "where are we"))
            assertTrue("$s: ${plan(s)}", (plan(s) as? Outcome.Say)?.says.orEmpty().contains("GPS"))
    }

    @Test fun whereAmIGivesThePlace() {
        val at = HereFacts(12.97161, 77.59462)
        fun says(here: HereFacts, lang: Lang) = (Planner.plan(RoadHelpAsked(RoadHelp.WhereAmI), PlanContext(lang, here = { here })) as Outcome.Say).says
        assertEquals("You're in Indiranagar, Bengaluru. Position 12.9716, 77.5946.", says(at.copy(area = "Indiranagar, Bengaluru"), Lang.En))
        assertEquals("Is jagah ka naam nahi pata. Position 12.9716, 77.5946 hai.", says(at, Lang.Hinglish))
    }
}
