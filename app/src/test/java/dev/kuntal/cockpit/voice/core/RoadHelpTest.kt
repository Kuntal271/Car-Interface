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
            assertEquals(s, RoadHelpAsked(RoadHelp.Mechanic), (ask.question as Question.Confirm).then)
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

    /** A cloud recogniser writes Hindi in Devanagari: "pulis" and "briged" were nobody's name in the phone book. */
    @Test fun thePoliceInHindiLettersIsTheSameOffer() {
        for (s in listOf("पुलिस को कॉल करो", "call पुलिस", "पुलिस को फोन लगाओ", "पुलिस को बुलाओ", "पुलिस बुलाओ", "फायर ब्रिगेड को कॉल करो",
            "फायर ब्रिगेड को बुलाओ", "fire brigade bulao", "अम्बुलेंस बुलाओ", "ऐम्बुलेंस को कॉल करो", "ऐक्सिडेंट हो गया", "call the police")) {
            val ask = plan(s) as? Outcome.Ask ?: throw AssertionError("$s: ${plan(s)}")
            assertEquals(s, MegCommand.Call("112"), (ask.question as Question.Confirm).then)
        }
    }

    /** With a trip running it added "mechanic" as a stop on the way: the car cannot move, and there was nobody to phone. */
    @Test fun onATripTheMechanicIsStillLookedForNearby() {
        val trip = PlanContext(Lang.En, nav = NavSession("mysore", "Mysore"))
        val yes = Planner.answer((plan("my car broke down", trip) as Outcome.Ask).question, "yes", trip) as Outcome.Done
        val url = yes.effects.single() as Effect.OpenUrl
        assertEquals("mechanic", url.nearby)
        assertEquals(null, url.nav)
        assertTrue("the trip is kept", yes.nav == null && !yes.clearNav)
    }

    /** The card says "Find a mechanic": read out, it added the mechanic as a stop where a yes did not. */
    @Test fun theCardsOwnWordsLookNearbyToo() {
        val trip = PlanContext(Lang.En, nav = NavSession("mysore", "Mysore"))
        val q = (plan("my car broke down", trip) as Outcome.Ask).question
        fun said(s: String) = Planner.answer(q, HinglishScript.forMeg(s), trip)
        for (s in listOf("find a mechanic", "Find a mechanic.", "ok find a mechanic", "yes, find a mechanic", "mechanic dhoondho", "haan mechanic dhoondho",
            "haan ji mechanic dhoondho", "find a mechanic nearby", "find the nearest mechanic", "I need a mechanic", "mechanic", "हां मैकेनिक ढूंढो",
            "paas mein mechanic dhoondho", "mechanic near me", "yes please find a mechanic", "look for a mechanic", "puncture shop dhoondho")) {
            val done = said(s) as? Outcome.Done ?: throw AssertionError("$s: ${said(s)}")
            val url = done.effects.single() as? Effect.OpenUrl ?: throw AssertionError("$s: $done")
            assertTrue("$s: $url", url.nav == null && done.nav == null && Regex("mechanic|puncture shop") in url.nearby.orEmpty())
        }
        assertEquals("another command is still its own", MegCommand.Media(MediaOp.Next).op, ((said("next song") as Outcome.Done).effects.single() as Effect.Media).op)
        assertTrue("another place is still a stop", (said("find a petrol pump") as Outcome.Done).nav != null)
    }
}
