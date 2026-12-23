package dev.kuntal.cockpit.voice

import dev.kuntal.cockpit.voice.core.CockpitAct
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.LocalGrammar
import dev.kuntal.cockpit.voice.core.MegCommand
import dev.kuntal.cockpit.voice.core.NavSession
import dev.kuntal.cockpit.voice.core.Outcome
import dev.kuntal.cockpit.voice.core.PlanContext
import dev.kuntal.cockpit.voice.core.Planner
import dev.kuntal.cockpit.voice.core.ReminderWhen
import dev.kuntal.cockpit.voice.core.speech.HinglishScript
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The voice tester's seventh round, at 20b70b1 (docs/teams/findings/voice.md, 79 to 95), written as [VoiceBreakTest] is: talk in the
 * car that the looser wording now takes for a command, and a stop taken out by its name. The worst on the road come first.
 */
class VoiceBreakSevenTest {
    private fun cmd(s: String) = LocalGrammar.parse(HinglishScript.forMeg(s))?.command

    private fun check(said: List<String>, ok: (MegCommand?) -> Boolean) {
        val bad = said.filterNot { ok(cmd(it)) }.map { "\"$it\" -> ${cmd(it)}" }
        assertTrue(bad.joinToString("\n", "${bad.size} of ${said.size}:\n"), bad.isEmpty())
    }

    private fun plan(said: String, stops: List<String>): Outcome? =
        cmd(said)?.let { Planner.plan(it, PlanContext(Lang.En, nav = NavSession("airport", "Airport", stops), inAppNav = true)) }

    /** The stops [said] takes off a route through [stops]. */
    private fun gone(said: String, stops: List<String>): List<String> =
        (plan(said, stops) as? Outcome.Done)?.nav?.stops?.let { left -> stops.filterNot { it in left } }.orEmpty()

    private val three = listOf("Decathlon", "Shiv Sagar", "KFC")

    // ---- the route changes, and nobody asked ----

    /** She takes off the first one and says "that stop is off the route". */
    @Test fun v79_theLastOrSecondStopIsNotTheFirst() {
        val bad = mapOf("aakhri stop hata do" to "KFC", "आखिरी stop हटा दो।" to "KFC", "doosra stop hata do" to "Shiv Sagar")
            .filter { (s, want) -> gone(s, three).let { it.isNotEmpty() && it != listOf(want) } }.map { (s, _) -> s to gone(s, three) }
        assertTrue("took off: $bad", bad.isEmpty())
    }

    @Test fun v80_aRouteTalkedAboutIsNotEnded() = check(
        listOf("he said cancel the route", "rahul told them to stop the navigation", "the driver before me had to end the trip and cancel the route"),
    ) { it != MegCommand.StopNavigation }

    @Test fun v81_goingToIsNotAlwaysAPlace() = check(
        listOf("we're going to be late", "we're going to have a baby", "head to head they are equal", "let's go to bed", "let's go to the movies tomorrow",
            "i need to go to the doctor tomorrow", "mujhe bhi goa jaana hai yaar", "usko airport jaana hai", "mujhe sone jaana hai", "mujhe kal delhi jaana hai"),
    ) { it !is MegCommand.Navigate && (it as? MegCommand.OpenApp)?.otherwise !is MegCommand.Navigate }

    @Test fun v82_aReminderIsNotAPlace() =
        check(listOf("get me to rest every two hours", "aadhe ghante baad yaad karana bank jaana hai")) { it !is MegCommand.Navigate }

    /** The driver wants to go there. */
    @Test fun v83_dropMeAtTheStopKeepsTheStop() = assertEquals(emptyList<String>(), gone("drop me at the coffee stop", listOf("Cafe Coffee Day", "KFC")))

    @Test fun v84_talkOfAddingIsNotAStop() = check(
        listOf("add my name to the list before friday", "put in a good word before the meeting", "add sugar before the milk", "beech mein thoda namak daal do",
            "pehle thoda paani daal do", "pehle do minute pe rukna", "raste mein ek joke add karo"),
    ) { it !is MegCommand.AddStop }

    // ---- a stop by its name ----

    /** One shared word is enough today, whatever the other words say. */
    @Test fun v85_coffeeBoardIsNotCafeCoffeeDay() = assertEquals(emptyList<String>(), gone("drop the coffee board stop", listOf("Cafe Coffee Day", "KFC")))

    @Test fun v86_aPieceOfAWordIsNotAName() {
        assertEquals(emptyList<String>(), gone("skip the ice stop", listOf("Service Road Dhaba", "KFC")))
        assertEquals(emptyList<String>(), gone("remove the bar stop", listOf("Malabar Gold", "KFC")))
    }

    @Test fun v87_theFullNameWinsOverASharedWord() =
        assertEquals(listOf("Coffee Board"), gone("drop the coffee board stop", listOf("Coffee", "Coffee Board", "KFC")))

    /** The names come from the map or from an earlier "रास्ते में ... रुकना है", in Hindi letters. */
    @Test fun v88_aStopWrittenInHindiIsFound() {
        val stops = listOf("नंदिनी मिल्क पार्लर", "KFC", "मिठाई की दुकान")
        assertEquals(listOf(stops[0]), gone("nandini wala stop hata do", stops))
        assertEquals(listOf(stops[2]), gone("मिठाई वाला stop हटा दो", stops))
    }

    /** Taking neither off is right; but she only lists them, so "the one in Hebbal" is a new sentence she does not follow. */
    @Test fun v89_twoPumpsAreAQuestion() {
        val out = plan("remove the petrol pump stop", listOf("HP Petrol Pump, Hebbal", "KFC", "Indian Oil, Yelahanka"))
        assertTrue("$out", out is Outcome.Ask)
    }

    // ---- smaller ----

    @Test fun v90_aDontIsNoReminder() = check(listOf("Reminder मत लगाना अभी।")) { it !is MegCommand.SetReminder }

    @Test fun v91_eightTonightIsATime() {
        val c = cmd("set a reminder for eight tonight pay the driver") as? MegCommand.SetReminder
        assertEquals("$c", 8, (c?.time as? ReminderWhen.At)?.hour)
    }

    @Test fun v92_thisAreaIsNotAlwaysAMap() =
        check(listOf("keep this area clean please", "this area is under repair keep left", "save this for the map lesson")) { it != MegCommand.Cockpit(CockpitAct.KeepArea) }

    @Test fun v93_theSoundTalkedAboutIsNotTheVolume() =
        check(listOf("the sound is up to the mark", "make a sound louder than that")) { it !is MegCommand.Volume }

    /** "I couldn't find Him in your contacts." */
    @Test fun v94_himAndHerAreNotContacts() =
        check(listOf("let him know i'm not coming if he asks", "tell her i said hi okay bye")) { it !is MegCommand.Message }

    /** The held-back phrases still left to the chat. */
    @Test fun v95_heldBackPhrasesLeftToTheChat() = check(
        listOf("in twenty minutes tell me to call the plumber", "give me a nudge in half an hour to take my tablet", "make a stop at decathlon first",
            "is ilaake ka naksha download karo", "let me see where it's jammed", "wipe the places i've searched", "purani jagah sab mita do map se",
            "recent wali list saaf kar do", "bhookh lagi hai koi dhaba dhoondh", "hawa kahan bharwa sakte hain", "get my sister on the phone",
            "rohan ko likh do traffic mein phasa hoon", "ye wala nahi agla"),
    ) { it != null }
}
