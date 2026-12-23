package dev.kuntal.cockpit.voice.core

import dev.kuntal.cockpit.data.SavedKind
import org.junit.Assert.assertEquals
import org.junit.Test

/** Trips by their names (team car's TripEnds): "how long was my drive to work", "office ka drive kitna tha". */
class DriveTripTest {
    private fun cmd(s: String) = LocalGrammar.parse(s)?.command

    @Test fun phrases() {
        assertEquals(MegCommand.LastDrive(to = SavedKind.Work), cmd("how long was my drive to work"))
        assertEquals(MegCommand.LastDrive(to = SavedKind.Work), cmd("office ka drive kitna tha"))
        assertEquals(MegCommand.LastDrive(to = SavedKind.Home), cmd("ghar tak kitna time laga"))
        assertEquals(MegCommand.LastDrive(from = SavedKind.Home), cmd("how long was my drive from home"))
        assertEquals(MegCommand.LastDrive(), cmd("how long was my last drive"))
        assertEquals(MegCommand.DriveReport, cmd("how was my drive"))
    }

    @Test fun theLatestWithThatEndOrSheSaysThereIsNone() {
        val work = DriveTrip("Home to Work", 12.04, 34)
        val ctx = PlanContext(Lang.En, lastDrive = { to, _ -> if (to == SavedKind.Work) work else null })
        assertEquals(Outcome.Say("Your drive from Home to Work: 12 km in 34 minutes."), Planner.plan(MegCommand.LastDrive(to = SavedKind.Work), ctx))
        assertEquals(Outcome.Say("I have no drive to Home on record."), Planner.plan(MegCommand.LastDrive(to = SavedKind.Home), ctx))
        val plain = PlanContext(Lang.En, lastDrive = { _, _ -> DriveTrip(null, 8.5, 21) })
        assertEquals(Outcome.Say("Your last drive: 8.5 km in 21 minutes."), Planner.plan(MegCommand.LastDrive(), plain))
        val toWork = PlanContext(Lang.En, lastDrive = { _, _ -> DriveTrip("To Work", 3.0, 9) })
        assertEquals(Outcome.Say("Your drive to Work: 3 km in 9 minutes."), Planner.plan(MegCommand.LastDrive(), toWork))
        assertEquals(Outcome.Say("There's no drive on record yet."), Planner.plan(MegCommand.LastDrive(), PlanContext(Lang.En)))
    }
}
