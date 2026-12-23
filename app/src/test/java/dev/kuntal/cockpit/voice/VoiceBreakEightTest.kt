package dev.kuntal.cockpit.voice

import dev.kuntal.cockpit.voice.core.CockpitAct
import dev.kuntal.cockpit.voice.core.Contact
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.LocalGrammar
import dev.kuntal.cockpit.voice.core.MegCommand
import dev.kuntal.cockpit.voice.core.NumberType
import dev.kuntal.cockpit.voice.core.Outcome
import dev.kuntal.cockpit.voice.core.PhoneNumber
import dev.kuntal.cockpit.voice.core.PlanContext
import dev.kuntal.cockpit.voice.core.Planner
import dev.kuntal.cockpit.voice.core.ReminderWhen
import dev.kuntal.cockpit.voice.core.speech.HinglishScript
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The voice tester's eighth round, on the fifth set at b1c172c (docs/teams/findings/voice.md, 96 to 107), written as [VoiceBreakTest]
 * is. 96 to 98 change the route on a sentence she was not sure of, and come first.
 */
class VoiceBreakEightTest {
    private fun cmd(s: String) = LocalGrammar.parse(HinglishScript.forMeg(s))?.command

    private fun check(said: List<String>, ok: (MegCommand?) -> Boolean) {
        val bad = said.filterNot { ok(cmd(it)) }.map { "\"$it\" -> ${cmd(it)}" }
        assertTrue(bad.joinToString("\n", "${bad.size} of ${said.size}:\n"), bad.isEmpty())
    }

    /** What she would do at once; null for a guess, which acts on nothing by itself. */
    private fun acts(c: MegCommand?): MegCommand? = when (c) {
        is MegCommand.Loose -> null
        is MegCommand.OpenApp -> c.otherwise ?: c
        else -> c
    }

    // ---- the route changes on a sentence she was not sure of ----

    /** "I want to" is dropped as politeness, and what is left, "go to sleep", is a sure command. */
    @Test fun v96_iWantToGoToIsAsOftenTalk() = check(
        listOf("i want to go to the toilet", "i want to go to bed", "i want to go to sleep", "i want to go to the beach with her"),
    ) { acts(it) !is MegCommand.Navigate }

    /** The verb and the small words became part of the stop's name. */
    @Test fun v97_aStopIsAddedByItsNameAlone() = check(listOf("put shell petrol pump on the way", "raste mein kahin chai pilwa do")) {
        val c = acts(it) as? MegCommand.AddStop
        c == null || c.query.split(' ').none { w -> w in setOf("put", "kahin", "pilwa", "do") }
    }

    @Test fun v98_bhaiZaraIsNotPartOfThePlace() = check(listOf("भाई ज़रा हेब्बल ले चलो", "bhai zara hebbal le chalo")) {
        val c = acts(it) as? MegCommand.Navigate
        c == null || c.query == "hebbal"
    }

    // ---- wrong, with nothing on the road ----

    @Test fun v99_everyThreeHoursIsTheBreakReminder() = check(listOf("teen ghante mein ek baar break ka bolna")) { it !is MegCommand.SetReminder }

    @Test fun v100_forgetTheReminderIsNotANote() = check(listOf("forget the reminder about the gas")) { it is MegCommand.CancelReminder }

    @Test fun v101_ringUpMyWifeCallsHer() {
        val wife = Contact("Wife", listOf(PhoneNumber("+91 90000 00009", NumberType.Mobile)), 9)
        val out = cmd("ring up my wife")?.let { Planner.plan(it, PlanContext(Lang.En, contacts = { listOf(wife) })) }
        assertTrue("$out", (out as? Outcome.Done)?.says?.contains("Wife") == true || out is Outcome.Ask)
    }

    @Test fun v102_paintaalisIsFortyFive() {
        val c = cmd("paintaalis minute baad yaad dilana washing machine") as? MegCommand.SetReminder
        assertEquals("$c", ReminderWhen.In(45), c?.time)
    }

    /** She answers "When?", "I couldn't find Me When You Get", "I don't have a note about it he s never going to change". */
    @Test fun v103_talkGetsNoQuestionBack() =
        check(listOf("remind me why we married", "call me when you get home", "forget it he's never going to change")) { it == null }

    // ---- pinned, and what the chat had to take ----

    /** The rule for reported speech knows one name, Rahul, from an earlier test. Any other name still gets "End the navigation?" */
    @Test fun v104_whoeverSaidItIsNotTheDriver() = check(
        listOf("rahul said we should cancel the route", "amit said we should cancel the route", "my boss said cancel the route", "sunita asked me to stop the directions"),
    ) { it == null }

    /** Plain and complete, and nothing here can go wrong on the road: these should act at once. Today they are guesses. */
    @Test fun v105_plainOnesNeedNoQuestion() {
        check(listOf("turn the traffic layer on")) { it == MegCommand.Cockpit(CockpitAct.Traffic(true)) }
        check(listOf("hide the traffic colours", "traffic wali lines hata do")) { it == MegCommand.Cockpit(CockpitAct.Traffic(false)) }
        check(listOf("Route में एक stop add करो, Nandini milk parlour.")) { it == MegCommand.AddStop("nandini milk parlour") }
    }

    @Test fun v106_plainCommandsLeftToTheChat() = check(
        listOf("take the next stop off", "get rid of the kfc stop", "end the navigation we're here", "at nine tonight remind me to charge the phone",
            "bhai ko phone lagao jaldi se", "दीपिका को call करना।", "Cubbon Park जाना है मुझे।", "seedha ghar chalo ab", "a bit softer please",
            "awaaz aath pe rakho", "alert me above a hundred", "aaj petrol bharwaya chalis litre chaar hazaar ka", "delete the trip i just finished"),
    ) { it != null && it !is MegCommand.Close }

    /** The question is spoken: "Send Priya a message: i m ten minutes out?" */
    @Test fun v107_theMessageIsReadBackAsItWillBeSent() {
        val priya = Contact("Priya", listOf(PhoneNumber("+91 90000 00008", NumberType.Mobile)), 8)
        val out = Planner.plan(cmd("let priya know i'm ten minutes out")!!, PlanContext(Lang.En, contacts = { listOf(priya) }))
        assertTrue("$out", (out as? Outcome.Ask)?.says?.contains("I'm ten minutes out") == true)
    }
}
