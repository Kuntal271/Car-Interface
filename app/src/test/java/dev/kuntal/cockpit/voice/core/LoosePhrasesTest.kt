package dev.kuntal.cockpit.voice.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Kinds of wording drivers use (qa-voice 70 to 78), each by phrasings of my own beside qa-voice's, and the sentences each kind must
 * leave to the chat. Removing a stop by name or all at once, and forgetting recent places, are planned here too.
 */
class LoosePhrasesTest {
    private fun cmd(s: String) = LocalGrammar.parse(s)?.command

    @Test fun remindersWithoutRemindMe() {
        listOf("ping me at 6 to call the bank", "nudge me in 20 minutes about the parking", "don't let me forget to buy milk at 7 pm",
            "make sure i don't forget the keys in 10 minutes", "aadhe ghante baad bata dena dawai ki", "5 baje bol dena meeting hai")
            .forEach { s -> assertTrue("$s -> ${cmd(s)}", (cmd(s) as? MegCommand.SetReminder)?.time != null) }
        listOf("tell me the score", "tell me a joke", "bata dena kya hua", "ping me").forEach { s -> assertFalse(s, cmd(s) is MegCommand.SetReminder) }
        assertEquals(MegCommand.Reminders, cmd("which reminders are set"))
    }

    @Test fun stopsWithoutStopAt() {
        mapOf("add hp petrol before the toll" to "hp petrol", "beech mein ek medical store bhi daal do" to "medical store",
            "raste mein chai ki dukaan pe rukna hai" to "chai ki dukaan", "pehle atm pe rukna hai" to "atm",
            "on the drive put a petrol pump in" to "petrol pump", "route mein ek stop add karo cafe coffee day" to "cafe coffee day",
        ).forEach { (s, q) -> assertEquals(s, MegCommand.AddStop(q), cmd(s)) }
        assertFalse(cmd("put a song in") is MegCommand.AddStop)
    }

    @Test fun stopsTakenOutByNameOrAll() {
        assertEquals(MegCommand.RemoveStop(name = "atm"), cmd("skip the atm stop"))
        assertEquals(MegCommand.RemoveStop(name = "chai"), cmd("chai wala stop hatao"))
        assertEquals(MegCommand.RemoveStop(all = true), cmd("clear all stops"))
        assertEquals(MegCommand.RemoveStop(all = true), cmd("saare stops hata do"))
        assertEquals(MegCommand.RemoveStop(next = false), cmd("remove the last stop"))
    }

    @Test fun theStopNamedIsTheOneTakenOff() {
        val nav = NavSession("Airport", "Airport", listOf("HP Petrol, Hebbal", "Cafe Coffee Day", "SBI ATM"))
        val ctx = PlanContext(Lang.En, nav = nav)
        val coffee = Planner.plan(MegCommand.RemoveStop(name = "coffee"), ctx) as Outcome.Done
        assertEquals(listOf<Effect>(Effect.RemoveStop(false, index = 1)), coffee.effects)
        assertEquals("Okay, Cafe Coffee Day is off the route.", coffee.says)
        assertEquals(listOf("HP Petrol, Hebbal", "SBI ATM"), coffee.nav?.stops)
        val pump = Planner.plan(MegCommand.RemoveStop(name = "petrol pump"), ctx) as Outcome.Done
        assertEquals(listOf<Effect>(Effect.RemoveStop(true, index = 0)), pump.effects)
        val none = Planner.plan(MegCommand.RemoveStop(name = "silk board"), ctx)
        assertTrue("$none", none is Outcome.Say && "HP Petrol, Hebbal, Cafe Coffee Day, SBI ATM" in none.says)
        val all = Planner.plan(MegCommand.RemoveStop(all = true), ctx) as Outcome.Done
        assertEquals("Okay, all 3 stops are off the route.", all.says)
        assertEquals(emptyList<String>(), all.nav?.stops)
    }

    @Test fun theMapsAreaTrafficAndRecentPlaces() {
        listOf("download the map of this area", "is area ka map save kar do", "save the maps here for offline")
            .forEach { assertEquals(it, MegCommand.Cockpit(CockpitAct.KeepArea), cmd(it)) }
        assertEquals(MegCommand.Cockpit(CockpitAct.Traffic(true)), cmd("show the traffic colours on the map"))
        assertEquals(MegCommand.Cockpit(CockpitAct.Traffic(false)), cmd("traffic layer off"))
        listOf("forget my recent places", "wipe the recent destinations", "purani jagahen mita do")
            .forEach { assertEquals(it, MegCommand.ForgetRecents(), cmd(it)) }
        val ask = Planner.plan(MegCommand.ForgetRecents(), PlanContext(Lang.En)) as Outcome.Ask
        assertEquals("Forget the places you've driven to? Home and Office stay saved.", ask.says)
        assertEquals(listOf<Effect>(Effect.ForgetRecents), (Planner.plan((ask.question as Question.Confirm).then, PlanContext(Lang.En)) as Outcome.Done).effects)
    }

    @Test fun everydayInOtherWords() {
        assertEquals(MegCommand.Navigate("international terminal"), cmd("head to the international terminal"))
        assertEquals(MegCommand.Navigate("hebbal"), cmd("mujhe hebbal pahunchna hai"))
        assertEquals(MegCommand.StopNavigation, cmd("we have arrived you can end the navigation"))
        assertFalse(cmd("how do i end the navigation") == MegCommand.StopNavigation)
        assertEquals(MegCommand.Call("mummy"), cmd("mummy ko phone milao"))
        assertEquals(MegCommand.Message("i will be late", "rahul"), cmd("let rahul know i will be late"))
        assertTrue(cmd("put on some arijit songs") is MegCommand.PlayMusic)
        assertEquals(MegCommand.Volume(step = -2), cmd("bring the volume down a bit"))
        assertEquals(MegCommand.Volume(step = 2), cmd("sound thoda badhao"))
        assertFalse("a question about it is no step", cmd("why is the volume so loud") is MegCommand.Volume)
        assertEquals(MegCommand.Remember("the umbrella is in the boot"), cmd("the umbrella is in the boot remember that"))
    }
}
