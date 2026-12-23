package dev.kuntal.cockpit.voice.core

import dev.kuntal.cockpit.data.AreaEstimate
import dev.kuntal.cockpit.data.KeepAsk
import dev.kuntal.cockpit.data.OfflineAreas
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** "Save this map area" by voice (backlog 17): the size first, a yes keeps it, a no starts nothing; no map, she says so. */
class OfflinePlanTest {
    private val area = OfflineAreas.square(12.97, 77.59, 20.0)
    private val confirm = KeepAsk.Confirm(area, AreaEstimate(900, 14L shl 20), "Keep this area for use without signal? About 14 MB for each of the day and night maps.", false)
    private fun ctx(ask: KeepAsk?) = PlanContext(Lang.En, keepArea = { ask })
    private fun heard(said: String) = LocalGrammar.parse(said)!!.command

    @Test fun `the driver's words reach the keep command`() {
        for (s in listOf("save this map area", "keep this area", "umm map ka yeh area save karo", "download this map area offline")) {
            assertEquals(s, MegCommand.Cockpit(CockpitAct.KeepArea), heard(s))
        }
    }

    @Test fun `she says the size and waits, a spoken yes keeps it, a no starts nothing`() {
        val out = Planner.plan(heard("save this map area"), ctx(confirm))
        assertTrue("$out", out is Outcome.Ask)
        assertEquals(confirm.says, (out as Outcome.Ask).says)
        val yes = Planner.answer(out.question, "haan", ctx(confirm))
        assertEquals(listOf(Effect.Cockpit(CockpitAct.KeepArea)), (yes as Outcome.Done).effects)
        for (y in listOf("yes", "okay", "haan ji")) assertTrue(y, Planner.answer(out.question, y, ctx(confirm)) is Outcome.Done)
        val no = Planner.answer(out.question, "nahi rehne do", ctx(confirm))
        assertTrue("$no", no !is Outcome.Done)
    }

    @Test fun `the touched answer is on her card, with mobile data said on the button`() {
        val q = (Planner.plan(heard("keep this area"), ctx(confirm.copy(mobile = true, says = "You're on mobile data."))) as Outcome.Ask).question
        assertEquals(listOf("Use mobile data", "Not now"), q.options.map { it.detail })
    }

    @Test fun `no map on screen, too large, or no map engine - she says so and nothing is asked`() {
        val refused = KeepAsk.Refused(OfflineReplies(Lang.En).openMap())
        assertEquals(Outcome.Say("Open the map first: I keep the area it shows."), Planner.plan(heard("save this map area"), ctx(refused)))
        assertEquals(Outcome.Say(OfflineReplies(Lang.En).noEngine()), Planner.plan(heard("save this map area"), ctx(null)))
    }

    @Test fun `after the yes she says what really happened`() {
        val r = CockpitReplies(Lang.En)
        assertEquals("Keeping it. The map's button shows how far it's got.", r.say(CockpitAct.KeepArea, CockpitDid.Done()))
        assertTrue(r.say(CockpitAct.KeepArea, CockpitDid.Nothing).contains("didn't start it"))
        assertEquals(OfflineReplies(Lang.En).noEngine(), r.say(CockpitAct.KeepArea, CockpitDid.NotHere))
    }
}
