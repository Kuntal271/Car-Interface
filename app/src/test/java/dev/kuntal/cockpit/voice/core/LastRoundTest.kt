package dev.kuntal.cockpit.voice.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** qa-voice 96 to 107 from the other side: what the fixes must not take away, and the traps beside each of them. */
class LastRoundTest {
    private fun cmd(s: String) = LocalGrammar.parse(s)?.command

    @Test fun placesAfterGoToStillStartADrive() {
        fun drives(s: String, q: String) = assertEquals(s, MegCommand.Navigate(q), cmd(s).let { (it as? MegCommand.OpenApp)?.otherwise ?: it })
        drives("go to the airport", "airport")
        drives("go to my office", "my office")
        drives("i want to go to phoenix marketcity", "phoenix marketcity")
        drives("go to 100 feet road indiranagar", "100 feet road indiranagar")
        drives("yaar zara airport chalo", "airport")
        drives("bhai ghar chalo", "home")
        assertEquals(MegCommand.Loose(MegCommand.FindNearby("toilet")), cmd("i want to go to the toilet"))
    }

    /** The verb is not in the name, and a sentence that had one is only a guess. */
    @Test fun aStopIsOnlyThePlace() {
        assertEquals(MegCommand.Loose(MegCommand.AddStop("shell petrol pump")), cmd("put shell petrol pump on the way"))
        assertEquals(MegCommand.Loose(MegCommand.AddStop("chai")), cmd("raste mein kahin chai pilwa do"))
        assertEquals(MegCommand.AddStop("petrol pump"), cmd("raste mein kahin petrol pump"))
        assertEquals(MegCommand.AddStop("shell petrol pump"), cmd("shell petrol pump on the way"))
        assertEquals("said whole, nothing left over", MegCommand.AddStop("petrol pump"), cmd("add a petrol pump on the way"))
        assertEquals(MegCommand.AddStop("coffee shop"), cmd("add a coffee shop on the way"))
    }

    @Test fun forgettingAReminderTakesThatOneAndANoteIsStillANote() {
        val two = listOf(Reminder(1, 9_000_000L, "call mom", 0L), Reminder(2, 9_900_000L, "call the bank", 0L))
        val out = Planner.plan(cmd("forget the reminder to call mom")!!, PlanContext(Lang.En, reminders = { two })) as Outcome.Done
        assertEquals(listOf<Effect>(Effect.Unremind(listOf(1L))), out.effects)
        assertEquals("\"all\" inside the words is not every reminder", MegCommand.CancelReminder("all the bills"), cmd("forget the reminder about the all the bills"))
        assertEquals(MegCommand.Forget("locker code"), cmd("forget about locker code"))
    }

    @Test fun plainWordsAndTheirTraps() {
        assertEquals(MegCommand.RemoveStop(next = true), cmd("take the next stop off"))
        assertEquals(MegCommand.RemoveStop(name = "kfc"), cmd("get rid of the kfc stop"))
        assertEquals(MegCommand.StopNavigation, cmd("end the navigation we're here"))
        assertEquals(MegCommand.Volume(level = 8), cmd("awaaz aath pe rakho"))
        assertEquals(MegCommand.LogFuel(40.0, 4000), cmd("aaj petrol bharwaya chalis litre chaar hazaar ka"))
        assertEquals(MegCommand.SetPref("speedReminder", "100", asked = 100), cmd("alert me above a hundred"))
        assertEquals(MegCommand.SetPref("breakReminder", "3", asked = 3), cmd("teen ghante mein ek baar break ka bolna"))
        assertNull(cmd("remind me why we married"))
        assertNull(cmd("call me when you get home"))
    }
}
