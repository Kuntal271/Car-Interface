package dev.kuntal.cockpit.voice

import dev.kuntal.cockpit.voice.core.DueState
import dev.kuntal.cockpit.voice.core.Effect
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.LocalGrammar
import dev.kuntal.cockpit.voice.core.MegCommand
import dev.kuntal.cockpit.voice.core.Outcome
import dev.kuntal.cockpit.voice.core.PlanContext
import dev.kuntal.cockpit.voice.core.Planner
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
        assertEquals("PUC certificate overdue by 30 days; oil change due in 286 km; insurance due in 14 days.", ServiceReplies(Lang.En).report(demo))
        val fine = listOf(ServiceLine(ServiceItems.OIL, DueState.Ok, 4_000, 200), ServiceLine(ServiceItems.PUC, DueState.Ok, daysLeft = 90))
        assertEquals("Nothing is due. Next: PUC certificate due in 3 months.", ServiceReplies(Lang.En).report(fine))
    }

    @Test fun startUpReminderOnlyWhenSomethingIsClose() {
        val said = ServiceReplies(Lang.En).reminder(demo)!!
        assertTrue(said, said.startsWith("Service reminder: PUC certificate overdue by 30 days, oil change due in 286 km, and insurance due in 14 days."))
        assertNull(ServiceReplies(Lang.En).reminder(listOf(ServiceLine(ServiceItems.OIL, DueState.Ok, 4_000))))
    }
}
