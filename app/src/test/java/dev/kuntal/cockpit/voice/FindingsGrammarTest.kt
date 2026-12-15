package dev.kuntal.cockpit.voice

import dev.kuntal.cockpit.voice.core.Contact
import dev.kuntal.cockpit.voice.core.Effect
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.LocalGrammar
import dev.kuntal.cockpit.voice.core.MegCommand
import dev.kuntal.cockpit.voice.core.NumberType
import dev.kuntal.cockpit.voice.core.Outcome
import dev.kuntal.cockpit.voice.core.PhoneNumber
import dev.kuntal.cockpit.voice.core.PlanContext
import dev.kuntal.cockpit.voice.core.Planner
import dev.kuntal.cockpit.voice.core.Question
import dev.kuntal.cockpit.voice.core.ServiceItems
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The grammar and planner findings of docs/teams/FINDINGS.md (## meg): each one as it was reported, and the phrases it must not break. */
class FindingsGrammarTest {
    private fun cmd(s: String) = LocalGrammar.parse(s)?.command

    @Test fun tellMomIGotTheOilChangedIsAMessageNotAServiceLog() {
        assertTrue(cmd("Tell Mom I got the oil changed") is MegCommand.Message)
        assertTrue(cmd("message Rahul that the brakes were checked") is MegCommand.Message)
        assertTrue(cmd("mom ko bolo ki oil change ho gaya") is MegCommand.Message)
        assertTrue(cmd("remember I got the tyres rotated at Sharma Motors") is MegCommand.Remember)
        assertFalse(cmd("what did I tell you about the oil") is MegCommand.MarkServiced)
        // still logs when the driver says it of the car
        assertEquals(MegCommand.MarkServiced(ServiceItems.OIL), cmd("I got the oil changed"))
        assertEquals(MegCommand.MarkServiced(ServiceItems.OIL), cmd("oil change done"))
    }

    @Test fun aQuestionAboutTheOilDoesNotLogAnOilChange() {
        for (s in listOf("Did you check the oil?", "did i get the oil changed", "do I need to change the oil", "have I done the oil change",
            "is the oil done", "can you check the tyres")) {
            assertFalse(s, cmd(s) is MegCommand.MarkServiced)
        }
        assertEquals(MegCommand.MarkServiced(ServiceItems.BRAKES), cmd("had the brakes checked"))
        assertEquals(MegCommand.MarkServiced(ServiceItems.OIL), cmd("I did the oil change"))
    }

    @Test fun findATyreShopIGotAPunctureDoesNotLogATyreRotation() {
        for (s in listOf("I got a puncture, find a tyre shop", "find a tyre shop I got a puncture", "got a flat tyre", "tyre puncture ho gaya")) {
            assertFalse(s, cmd(s) is MegCommand.MarkServiced)
        }
        assertEquals(MegCommand.MarkServiced(ServiceItems.TYRES), cmd("got the tyres rotated"))
    }

    @Test fun tellRahulToFillPetrolIsAMessageNotAFillUp() {
        assertTrue(cmd("Tell Rahul to fill 20 litres of petrol") is MegCommand.Message)
        assertTrue(cmd("text Rahul filled 30 litres") is MegCommand.Message)
        assertEquals(MegCommand.LogFuel(30.0, 3200), cmd("filled 30 litres for 3,200"))
    }

    @Test fun aFillUpAndThenNavigationKeepsTheNavigation() {
        val m = cmd("filled 30 litres for 3200 and then navigate to the office") as MegCommand.Multi
        assertEquals(MegCommand.LogFuel(30.0, 3200), m.parts[0])
        assertTrue(m.parts[1] is MegCommand.Navigate)
        val s = cmd("oil change done and navigate home") as MegCommand.Multi
        assertEquals(MegCommand.MarkServiced(ServiceItems.OIL), s.parts[0])
    }

    private val aarav = Contact("Aarav Mehta", listOf(PhoneNumber("+91 98450 12345", NumberType.Mobile), PhoneNumber("080-4123 4567", NumberType.Work)))
    private val ctx = PlanContext(Lang.Hinglish, { listOf(aarav) }, null)

    private fun answer(text: String): Outcome = Planner.answer(Question.PickNumber(aarav), text, ctx)

    @Test fun mobileNahiOfficeCallsTheOffice() {
        assertEquals(Effect.Call("080-4123 4567"), (answer("mobile nahi, office") as Outcome.Done).effects.single())
        assertEquals(Effect.Call("080-4123 4567"), (answer("not the mobile, the office one") as Outcome.Done).effects.single())
        assertEquals(Effect.Call("+91 98450 12345"), (answer("office nahi mobile pe") as Outcome.Done).effects.single())
        assertEquals(Effect.Call("+91 98450 12345"), (answer("mobile") as Outcome.Done).effects.single())
        assertEquals(Effect.Call("080-4123 4567"), (answer("office") as Outcome.Done).effects.single())
    }

    @Test fun openTwoAppsSideBySideNamesTheApps() {
        assertEquals(MegCommand.Split("maps", "spotify"), cmd("Open Maps and open Spotify side by side"))
        assertEquals(MegCommand.Split("maps", "spotify"), cmd("Open Maps and Spotify side by side"))
    }

    @Test fun playRightNowPlaysTheSong() {
        assertEquals(MegCommand.PlayMusic("right now"), cmd("Play Right Now"))
        assertEquals(MegCommand.PlayMusic("believer"), cmd("play believer please"))
        assertEquals(MegCommand.PlayMusic("believer"), cmd("play believer meg"))
        assertEquals(MegCommand.Media(dev.kuntal.cockpit.voice.core.MediaOp.Next), cmd("next song now"))
    }

    @Test fun okayMegIsAYes() {
        assertEquals(MegCommand.Yes, LocalGrammar.parseAnswer("Okay Meg"))
        assertEquals(MegCommand.Yes, LocalGrammar.parseAnswer("ok meg"))
        assertEquals(MegCommand.Yes, LocalGrammar.parseAnswer("yes Meg"))
        assertEquals(null, LocalGrammar.parseAnswer("hey meg"))
    }
}
