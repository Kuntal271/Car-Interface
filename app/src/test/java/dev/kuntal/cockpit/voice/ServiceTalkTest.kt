package dev.kuntal.cockpit.voice

import dev.kuntal.cockpit.voice.core.DueState
import dev.kuntal.cockpit.voice.core.Effect
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.LocalGrammar
import dev.kuntal.cockpit.voice.core.MarkServicedOn
import dev.kuntal.cockpit.voice.core.MegCommand
import dev.kuntal.cockpit.voice.core.Outcome
import dev.kuntal.cockpit.voice.core.PlanContext
import dev.kuntal.cockpit.voice.core.Planner
import dev.kuntal.cockpit.voice.core.SaidDate
import dev.kuntal.cockpit.voice.core.ServiceItems
import dev.kuntal.cockpit.voice.core.ServiceLine
import dev.kuntal.cockpit.voice.core.ServiceReplies
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** "Oil change done", "insurance renewed", "what's due?", and the start-up reminder. */
class ServiceTalkTest {
    private fun cmd(text: String) = LocalGrammar.parse(text)?.command

    @Test fun recordingWhatWasDone() {
        assertEquals(MegCommand.MarkServiced(ServiceItems.OIL), cmd("Oil change done"))
        assertEquals(MegCommand.MarkServiced(ServiceItems.OIL), cmd("I got the oil changed"))
        assertEquals(MegCommand.MarkServiced(ServiceItems.OIL), cmd("oil change ho gaya"))
        assertEquals(MegCommand.MarkServiced(ServiceItems.TYRES), cmd("tyres rotated"))
        assertEquals(MegCommand.MarkServiced(ServiceItems.AIR_FILTER), cmd("air filter replaced"))
        assertEquals(MegCommand.MarkServiced(ServiceItems.INSURANCE), cmd("insurance renewed"))
        assertEquals(MegCommand.MarkServiced(ServiceItems.PUC), cmd("PUC karwa liya"))
        assertEquals(MegCommand.MarkServiced(ServiceItems.BRAKES), cmd("had the brakes checked"))
        assertEquals(MegCommand.MarkServiced(ServiceItems.BRAKES), cmd("brakes checked"))
        assertEquals(MegCommand.MarkServiced(ServiceItems.OIL), cmd("changed the oil"))
        assertEquals(MegCommand.MarkServiced(ServiceItems.PUC), cmd("got the PUC"))
        assertEquals(MegCommand.MarkServiced(ServiceItems.INSURANCE), cmd("paid the insurance"))
    }

    /** Still to be done: recorded as done today, it silenced the reminder for a year. */
    @Test fun plansAreNotRecords() {
        val plans = listOf("I need to get the oil changed", "I want to get the insurance renewed", "I have to get the oil changed", "get the oil changed tomorrow",
            "insurance renew karwa do", "mujhe oil change karwa lena hai", "kal oil change karwa dena", "we have to get the brakes checked", "I must get the oil changed",
            "can you get the oil changed", "oil change ho jayega kal", "I'll get the tyres rotated", "I've got to get the PUC done")
        val kept = plans.filter { s -> cmd(s).let { it is MegCommand.MarkServiced || it is MarkServicedOn } }
        assertEquals(emptyList<String>(), kept)
        assertEquals(MegCommand.MarkServiced(ServiceItems.PUC), cmd("PUC karwa diya"))
        assertEquals("a duty done", MegCommand.MarkServiced(ServiceItems.OIL), cmd("I had to get the oil changed"))
    }

    /** "Get" and the words of a plan, wherever they stand; a report that has "get" in it is still kept. */
    @Test fun aPlanInOtherWordsIsNotARecordEither() {
        for (s in listOf("I am planning to get the oil changed", "let me get the oil changed", "time to get the oil changed", "I was thinking to get the oil changed",
            "maybe get the oil changed this weekend", "I plan to have the oil changed", "I'm thinking of getting the oil changed", "it's time to have the brakes checked",
            "I forgot to get the oil changed", "I'm getting the tyres rotated")) assertNull(s, cmd(s))
        for (s in listOf("I managed to get the oil changed", "I went to the workshop to get the oil changed", "I paid 3000 to get the oil changed",
            "I finally had time to get the oil changed", "oil change done, get well soon")) assertEquals(s, MegCommand.MarkServiced(ServiceItems.OIL), cmd(s))
        assertEquals(MarkServicedOn(ServiceItems.OIL, SaidDate.DaysAgo(14)), cmd("got the oil changed maybe two weeks ago"))
    }

    /** Insurance is "karwa li", brakes are "karwa diye": as done as "karwa liya". */
    @Test fun doneInEveryHindiForm() {
        val done = mapOf("insurance karwa li" to ServiceItems.INSURANCE, "insurance renew karwa li" to ServiceItems.INSURANCE, "PUC karwa li hai" to ServiceItems.PUC,
            "brakes check karwa diye" to ServiceItems.BRAKES, "tyres rotate karwa diye" to ServiceItems.TYRES, "oil change karwa ke aaye" to ServiceItems.OIL,
            "oil change karwa chuke hain" to ServiceItems.OIL)
        for ((s, item) in done) assertEquals(s, MegCommand.MarkServiced(item), cmd(s))
        assertEquals(MarkServicedOn(ServiceItems.INSURANCE, SaidDate.DaysAgo(1)), cmd("kal insurance karwa li thi"))
        assertEquals(MarkServicedOn(ServiceItems.INSURANCE, SaidDate.MonthsAgo(1)), cmd("pichhle mahine insurance karwa li"))
        for (s in listOf("insurance karwa lena", "insurance karwa li jaye", "brakes check karwa dijiye")) assertTrue(s, cmd(s) !is MegCommand.MarkServiced)
    }

    @Test fun questionsAreNotRecords() {
        assertEquals(MegCommand.ServiceReport, cmd("What's due?"))
        assertEquals(MegCommand.ServiceReport, cmd("when is my next service"))
        assertEquals(MegCommand.ServiceReport, cmd("service kab hai"))
        assertTrue(cmd("when is the oil change due") !is MegCommand.MarkServiced)
        assertTrue(cmd("change the oil") !is MegCommand.MarkServiced)
    }

    @Test fun markingSaysWhenTheNextOneIs() {
        val out = Planner.plan(MegCommand.MarkServiced(ServiceItems.OIL), PlanContext(Lang.En)) as Outcome.Done
        assertEquals(listOf(Effect.MarkServiced(ServiceItems.OIL)), out.effects)
        assertEquals("Noted: oil change done today. The next one is due in 10,000 km or 1 year.", out.says)
        assertEquals("Noted: PUC renewal done today. The next one is due in 6 months.", ServiceReplies(Lang.En).marked(ServiceItems.PUC, null, 6))
    }

    private val demo = listOf(
        ServiceLine(ServiceItems.OIL, DueState.Soon, kmLeft = 286, daysLeft = 65),
        ServiceLine(ServiceItems.TYRES, DueState.Ok, kmLeft = 5_786),
        ServiceLine(ServiceItems.INSURANCE, DueState.Soon, daysLeft = 14),
        ServiceLine(ServiceItems.PUC, DueState.Due, daysLeft = -30),
    )

    @Test fun reportPutsOverdueFirst() {
        assertEquals("PUC certificate overdue by 30 days. Oil change due in 286 km. Insurance due in 14 days.", ServiceReplies(Lang.En).report(demo))
        val fine = listOf(ServiceLine(ServiceItems.OIL, DueState.Ok, 4_000, 200), ServiceLine(ServiceItems.PUC, DueState.Ok, daysLeft = 90))
        assertEquals("Nothing is due. Next: PUC certificate due in 3 months.", ServiceReplies(Lang.En).report(fine))
    }

    @Test fun startUpReminderOnlyWhenSomethingIsClose() {
        val said = ServiceReplies(Lang.En).reminder(demo)!!
        assertEquals("Service reminder: PUC certificate overdue by 30 days, oil change due in 286 km, and 1 more on the Service page.", said)
        assertNull(ServiceReplies(Lang.En).reminder(listOf(ServiceLine(ServiceItems.OIL, DueState.Ok, 4_000))))
    }
}
