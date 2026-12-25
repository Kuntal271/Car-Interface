package dev.kuntal.cockpit.voice

import dev.kuntal.cockpit.voice.core.DriveFacts
import dev.kuntal.cockpit.voice.core.DriveHabit
import dev.kuntal.cockpit.voice.core.DriveReplies
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.LocalGrammar
import dev.kuntal.cockpit.voice.core.MegCommand
import dev.kuntal.cockpit.voice.core.Outcome
import dev.kuntal.cockpit.voice.core.PlanContext
import dev.kuntal.cockpit.voice.core.Planner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** "How was my drive?", "drive score", "meri driving kaisi thi". */
class DriveTalkTest {
    private fun cmd(text: String) = LocalGrammar.parse(text)?.command

    @Test fun phrases() {
        assertEquals(MegCommand.DriveReport, cmd("How was my drive?"))
        assertEquals(MegCommand.DriveReport, cmd("Hey Meg, what's my drive score"))
        assertEquals(MegCommand.DriveReport, cmd("meri driving kaisi thi"))
        // the screen stays a screen
        assertFalse(cmd("open drive") == MegCommand.DriveReport)
    }

    @Test fun reportInEnglish() {
        val ctx = PlanContext(Lang.En, drive = { DriveFacts(84, DriveHabit.Braking, 3, 81, 5) })
        assertEquals(
            "Your last drive scored 84, good. 3 hard stops cost the most, so brake a little earlier. This week you average 81 over 5 drives.",
            (Planner.plan(MegCommand.DriveReport, ctx) as Outcome.Say).says,
        )
    }

    @Test fun reportEdges() {
        val r = DriveReplies(Lang.En)
        assertTrue(r.report(null).startsWith("No scored drives yet"))
        assertEquals("Your last drive scored 100, smooth.", r.report(DriveFacts(100, weekAverage = 100, weekDrives = 1)))
        assertEquals("Your last drive scored 100, smooth.", r.report(DriveFacts(250)))
        assertTrue(r.report(DriveFacts(70, DriveHabit.Idling, 1)).contains("1 minute of long stops"))
        val hi = DriveReplies(Lang.Hi).report(DriveFacts(62, DriveHabit.Starts, 2, 70, 3))
        assertTrue(hi, hi.startsWith("Pichli drive ka score 62"))
    }
}
