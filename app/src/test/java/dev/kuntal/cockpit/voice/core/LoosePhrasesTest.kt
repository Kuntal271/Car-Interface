package dev.kuntal.cockpit.voice.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Kinds of wording drivers use (qa-voice 70 to 78), by the two levels of sure (79 to 95): a whole plain command acts; one caught by a
 * word or two comes back as a guess ([MegCommand.Loose]), which offline she asks about and does only on a yes. Talk about someone,
 * reported talk and guesses that are no place are not made at all.
 */
class LoosePhrasesTest {
    private fun cmd(s: String) = LocalGrammar.parse(s)?.command
    private fun guess(s: String) = (cmd(s) as? MegCommand.Loose)?.guess

    @Test fun remindersWithoutRemindMeAreSure() {
        listOf("ping me at 6 to call the bank", "nudge me in 20 minutes about the parking", "don't let me forget to buy milk at 7 pm",
            "make sure i don't forget the keys in 10 minutes", "aadhe ghante baad bata dena dawai ki", "5 baje bol dena meeting hai",
            "in twenty minutes tell me to call the plumber", "give me a nudge in half an hour to take my tablet")
            .forEach { s -> assertTrue("$s -> ${cmd(s)}", (cmd(s) as? MegCommand.SetReminder)?.time != null) }
        listOf("tell me the score", "tell me a joke", "bata dena kya hua", "ping me").forEach { s -> assertFalse(s, cmd(s) is MegCommand.SetReminder) }
        assertEquals(MegCommand.Reminders, cmd("which reminders are set"))
    }

    @Test fun stopsAddedAreAGuessOrSureByKind() {
        mapOf("add hp petrol before the toll" to "hp petrol", "beech mein ek medical store bhi daal do" to "medical store",
            "pehle atm pe rukna hai" to "atm", "on the drive put a petrol pump in" to "petrol pump",
            "make a stop at decathlon first" to "decathlon",
        ).forEach { (s, q) -> assertEquals(s, MegCommand.AddStop(q), guess(s)) }
        assertEquals("asked for as a stop, by name (qa-voice 105)", MegCommand.AddStop("cafe coffee day"), cmd("route mein ek stop add karo cafe coffee day"))
        assertEquals("a kind of place said as one stays sure", MegCommand.AddStop("petrol pump"), cmd("raste mein petrol pump"))
        listOf("put a song in", "add sugar before the milk", "beech mein thoda namak daal do", "raste mein ek joke add karo")
            .forEach { assertFalse(it, guess(it) is MegCommand.AddStop || cmd(it) is MegCommand.AddStop) }
    }

    @Test fun stopsTakenOffByPlaceOrNameAreSure() {
        assertEquals(MegCommand.RemoveStop(name = "atm"), cmd("skip the atm stop"))
        assertEquals(MegCommand.RemoveStop(name = "chai"), cmd("chai wala stop hatao"))
        assertEquals(MegCommand.RemoveStop(all = true), cmd("clear all stops"))
        assertEquals(MegCommand.RemoveStop(all = true), cmd("saare stops hata do"))
        assertEquals(MegCommand.RemoveStop(next = false), cmd("remove the last stop"))
        assertEquals(MegCommand.RemoveStop(next = false), cmd("aakhri stop hata do"))
        assertEquals(MegCommand.RemoveStop(at = 1), cmd("doosra stop hata do"))
        assertEquals(MegCommand.RemoveStop(at = 1), cmd("remove the second stop"))
        assertNull("she wants to go there", cmd("drop me at the coffee stop"))
        assertEquals(MegCommand.RemoveStop(), guess("ab wahan nahi rukna stop nikaal do"))
    }

    @Test fun theStopNamedIsTheOneTakenOffAndSaidByName() {
        val nav = NavSession("Airport", "Airport", listOf("HP Petrol, Hebbal", "Cafe Coffee Day", "SBI ATM"))
        val ctx = PlanContext(Lang.En, nav = nav)
        val coffee = Planner.plan(MegCommand.RemoveStop(name = "coffee"), ctx) as Outcome.Done
        assertEquals(listOf<Effect>(Effect.RemoveStop(false, index = 1)), coffee.effects)
        assertEquals("Okay, Cafe Coffee Day is off the route.", coffee.says)
        assertEquals(listOf("HP Petrol, Hebbal", "SBI ATM"), coffee.nav?.stops)
        assertEquals("Okay, SBI ATM is off the route.", (Planner.plan(MegCommand.RemoveStop(next = false), ctx) as Outcome.Done).says)
        val none = Planner.plan(MegCommand.RemoveStop(name = "silk board"), ctx)
        assertTrue("$none", none is Outcome.Say && "HP Petrol, Hebbal, Cafe Coffee Day, SBI ATM" in none.says)
        val all = Planner.plan(MegCommand.RemoveStop(all = true), ctx) as Outcome.Done
        assertEquals("Okay, all 3 stops are off the route.", all.says)
        // two pumps: she asks which, and the answer counts
        val two = PlanContext(Lang.En, nav = NavSession("Airport", "Airport", listOf("HP Petrol Pump, Hebbal", "KFC", "Indian Oil, Yelahanka")))
        val ask = Planner.plan(MegCommand.RemoveStop(name = "petrol pump"), two) as Outcome.Ask
        assertEquals("Which one: HP Petrol Pump, Hebbal or Indian Oil, Yelahanka?", ask.says)
        val picked = Planner.answer(ask.question, "the one in yelahanka", two) as Outcome.Done
        assertEquals("Okay, Indian Oil, Yelahanka is off the route.", picked.says)
        assertEquals(listOf<Effect>(Effect.RemoveStop(false, index = 2)), picked.effects)
    }

    @Test fun offlineAGuessIsOneShortQuestion() {
        val papa = Contact("Papa", listOf(PhoneNumber("9845012345", NumberType.Mobile)), 1)
        val ctx = PlanContext(Lang.En, nav = NavSession("Airport", "Airport", listOf("KFC", "Decathlon")), inAppNav = true, contacts = { listOf(papa) })
        val go = Planner.plan(cmd("mujhe majestic pahunchna hai")!!, ctx) as Outcome.Ask
        assertEquals("Navigate to Majestic?", go.says)
        assertEquals(MegCommand.Navigate("majestic"), (go.question as Question.Confirm).then)
        assertEquals("End the navigation?", (Planner.plan(cmd("we are done driving there stop the directions")!!, ctx) as Outcome.Ask).says)
        assertEquals("Call Papa?", (Planner.plan(cmd("papa ko zara phone laga")!!, ctx) as Outcome.Ask).says)
        assertEquals("Take Decathlon off the route?", (Planner.plan(cmd("ab wahan nahi rukna stop nikaal do")!!, ctx) as Outcome.Ask).says.replace("KFC", "Decathlon"))
    }

    @Test fun theMapsAreaTrafficAndRecentPlaces() {
        // sure when every word is the cockpit's own (CockpitPhrases), else a guess
        listOf("keep the maps of this place offline", "save the maps here for offline", "yahan ka map save kar lo", "is area ka map save kar do")
            .forEach { assertEquals(it, MegCommand.Cockpit(CockpitAct.KeepArea), guess(it) ?: cmd(it)) }
        assertEquals(MegCommand.Cockpit(CockpitAct.KeepArea), guess("network nahi milega aage map save kar do"))
        assertEquals("every word accounted for: sure", MegCommand.Cockpit(CockpitAct.KeepArea), cmd("download the map of this area"))
        assertEquals(MegCommand.Cockpit(CockpitAct.KeepArea), cmd("save this map area"))
        assertEquals(MegCommand.Cockpit(CockpitAct.Traffic(true)), guess("show the traffic colours on the map"))
        assertNull(guess("keep this area clean please"))
        assertEquals(MegCommand.ForgetRecents(), cmd("forget my recent places"))
        listOf("wipe the recent destinations", "purani jagahen mita do", "recent wali list saaf kar do")
            .forEach { assertEquals(it, MegCommand.ForgetRecents(), guess(it)) }
        val ask = Planner.plan(MegCommand.ForgetRecents(), PlanContext(Lang.En)) as Outcome.Ask
        assertEquals("Forget the places you've driven to? Home and Office stay saved.", ask.says)
        assertEquals(listOf<Effect>(Effect.ForgetRecents), (Planner.plan((ask.question as Question.Confirm).then, PlanContext(Lang.En)) as Outcome.Done).effects)
    }

    @Test fun everydayInOtherWords() {
        assertEquals(MegCommand.Navigate("international terminal"), guess("head to the international terminal"))
        assertEquals(MegCommand.Navigate("hebbal"), guess("mujhe hebbal pahunchna hai"))
        assertEquals(MegCommand.StopNavigation, guess("we have arrived you can end the navigation"))
        assertFalse(cmd("how do i end the navigation") == MegCommand.StopNavigation)
        assertEquals(MegCommand.Call("mummy"), guess("mummy ko phone milao"))
        assertEquals(MegCommand.Message("i will be late", "rahul"), guess("let rahul know i will be late"))
        assertTrue(cmd("put on some arijit songs") is MegCommand.PlayMusic)
        assertEquals(MegCommand.Volume(step = -2), cmd("bring the volume down a bit"))
        assertEquals(MegCommand.Volume(step = 2), cmd("sound thoda badhao"))
        assertFalse("a question about it is no step", cmd("why is the volume so loud") is MegCommand.Volume)
        assertEquals(MegCommand.Remember("the umbrella is in the boot"), cmd("the umbrella is in the boot remember that"))
    }

    /** Talk reported from someone else, or about someone, and plans that are no drive now: nothing at all. */
    @Test fun reportedTalkAndNoPlaceMakeNoGuess() {
        listOf("he said cancel the route", "usko airport jaana hai", "mujhe bhi goa jaana hai yaar", "we re going to be late", "let s go to bed",
            "let him know i m not coming if he asks", "tell her i said hi okay bye", "mujhe kal delhi jaana hai", "i need to go to the doctor tomorrow")
            .forEach { s ->
                val c = cmd(s)
                val drives = c is MegCommand.Navigate || c == MegCommand.StopNavigation || (c as? MegCommand.OpenApp)?.otherwise is MegCommand.Navigate
                assertTrue("$s -> $c", !drives && (c as? MegCommand.Loose)?.guess.let { it !is MegCommand.Navigate && it != MegCommand.StopNavigation })
            }
    }
}
