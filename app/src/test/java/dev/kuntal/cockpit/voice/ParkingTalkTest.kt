package dev.kuntal.cockpit.voice

import dev.kuntal.cockpit.data.SpeedUnit
import dev.kuntal.cockpit.voice.core.ActForms
import dev.kuntal.cockpit.voice.core.Effect
import dev.kuntal.cockpit.voice.core.ForgetParked
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.LocalGrammar
import dev.kuntal.cockpit.voice.core.Memo
import dev.kuntal.cockpit.voice.core.MegCommand
import dev.kuntal.cockpit.voice.core.Outcome
import dev.kuntal.cockpit.voice.core.ParkedFacts
import dev.kuntal.cockpit.voice.core.PlanContext
import dev.kuntal.cockpit.voice.core.Planner
import dev.kuntal.cockpit.voice.core.WalkToCar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Item 10, by voice: "where did I park" from the spot the app noted, "walk there", "forget where I parked". */
class ParkingTalkTest {
    private val now = 1_800_000_000_000L
    private val spot = ParkedFacts(12.971600, 77.594600, now - 40 * 60_000L, 304)
    private fun ctx(parked: ParkedFacts? = spot, memos: List<Memo> = emptyList(), lang: Lang = Lang.En, dist: SpeedUnit = SpeedUnit.KMH) =
        PlanContext(lang, parked = { parked }, memos = { memos }, nowMs = { now }, dist = dist)
    private fun say(text: String, c: PlanContext = ctx()) = Planner.plan(LocalGrammar.parse(text)!!.command, c)

    @Test fun `where did I park says how long ago and how far, and offers to walk there`() {
        val out = say("where did I park") as Outcome.Say
        assertEquals("You parked 40 minutes ago, 300 metres from here. Say \"walk there\" for directions.", out.says)
    }

    @Test fun `a note about parking newer than the spot is said first`() {
        val note = Memo(1, now - 30 * 60_000L, "i parked on level 3 pillar b12")
        val out = say("where's my car", ctx(memos = listOf(note))) as Outcome.Say
        assertTrue(out.says, out.says.startsWith("You parked on level 3 pillar b12. You parked 40 minutes ago"))
        val old = Memo(1, now - 9 * 86_400_000L, "i parked on level 3 pillar b12")
        assertTrue("an older note is not this time's", (say("where did I park", ctx(memos = listOf(old))) as Outcome.Say).says.startsWith("You parked 40"))
    }

    @Test fun `with no spot she says she doesn't know, or reads the note when there is one`() {
        assertTrue((say("where did I park", ctx(parked = null)) as Outcome.Say).says.startsWith("You haven't told me where you parked"))
        val note = Memo(1, now - 30 * 60_000L, "i parked on level 3")
        assertTrue((say("where did I park", ctx(parked = null, memos = listOf(note))) as Outcome.Say).says.contains("level 3"))
    }

    @Test fun `with no position now the distance is left out, and miles follow the unit`() {
        assertEquals("You parked 40 minutes ago. Say \"walk there\" for directions.", (say("where did I park", ctx(parked = spot.copy(metres = null))) as Outcome.Say).says)
        assertTrue((say("where did I park", ctx(dist = SpeedUnit.MPH)) as Outcome.Say).says.contains("0.2 miles from here"))
    }

    @Test fun `walk there opens walking directions to the spot in Google Maps, the only time it leaves the unit`() {
        for (q in listOf("walk there", "take me to my car", "walking directions to my car")) {
            assertEquals(q, WalkToCar, LocalGrammar.parse(q)?.command)
            val out = say(q) as Outcome.Done
            val url = (out.effects.single() as Effect.OpenUrl).url
            assertTrue(url, url.contains("destination=12.971600,77.594600") && url.contains("travelmode=walking"))
        }
        assertTrue((say("walk there", ctx(parked = null)) as Outcome.Say).says.startsWith("I don't know"))
    }

    @Test fun `forget where I parked deletes the spot and the notes about it, not other notes`() {
        val notes = listOf(Memo(1, now, "i parked on level 3"), Memo(2, now, "the locker code is 4512"), Memo(3, now, "the parking pass code is 4521"))
        val out = say("forget where I parked", ctx(memos = notes)) as Outcome.Done
        assertEquals(listOf(ForgetParked, Effect.Forget(setOf(1L))), out.effects)
    }

    @Test fun `Hinglish asks and answers`() {
        val out = say("gaadi kahan park ki", ctx(lang = Lang.Hinglish)) as Outcome.Say
        assertTrue(out.says, out.says.startsWith("Aapne 40 minute pehle park kiya, yahan se 300 metres"))
    }

    @Test fun `the chat's act form for walk there is recall`() {
        assertEquals("recall", ActForms.of(WalkToCar))
        assertEquals(MegCommand.Recall("park"), LocalGrammar.parse("where did I park")?.command)
    }
}
