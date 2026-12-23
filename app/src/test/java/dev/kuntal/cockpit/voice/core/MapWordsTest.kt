package dev.kuntal.cockpit.voice.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** Map phrases for team maps' features (team meg's grammar; the acts answer NotHere until the features are merged). */
class MapWordsTest {
    private fun cmd(s: String) = LocalGrammar.parse(s)?.command

    @Test fun stopsAddedAndRemoved() {
        assertEquals(MegCommand.AddStop("petrol pump"), cmd("add a petrol pump"))
        assertEquals(MegCommand.AddStop("starbucks"), cmd("add a stop at starbucks"))
        assertEquals(MegCommand.AddStop("petrol pump"), cmd("raste mein petrol pump add karo"))
        assertEquals(MegCommand.RemoveStop(next = true), cmd("remove the stop"))
        assertEquals(MegCommand.RemoveStop(next = true), cmd("remove the next stop"))
        assertEquals(MegCommand.RemoveStop(next = false), cmd("remove the last stop"))
        assertEquals(MegCommand.RemoveStop(next = true), cmd("agla stop hatao"))
        assertFalse(cmd("add a note buy milk") is MegCommand.AddStop)
        assertFalse(cmd("add whatsapp to home") is MegCommand.AddStop)
    }

    @Test fun trafficAndAnAreaKept() {
        assertEquals(MegCommand.Cockpit(CockpitAct.Traffic(true)), cmd("show traffic"))
        assertEquals(MegCommand.Cockpit(CockpitAct.Traffic(true)), cmd("traffic dikhao"))
        assertEquals(MegCommand.Cockpit(CockpitAct.Traffic(false)), cmd("hide traffic"))
        assertEquals(MegCommand.Cockpit(CockpitAct.Traffic(false)), cmd("traffic hatao"))
        assertEquals(MegCommand.Cockpit(CockpitAct.KeepArea), cmd("save this map area"))
        assertEquals(MegCommand.Cockpit(CockpitAct.KeepArea), cmd("is area ka map download karo"))
        assertFalse(cmd("how is the traffic") is MegCommand.Cockpit)
        assertFalse(cmd("show traffic to home") is MegCommand.Cockpit)
    }

    @Test fun untilMapsBuildsThemSheSaysSo() {
        val r = CockpitReplies(Lang.En)
        assertFalse(r.say(CockpitAct.Traffic(true), CockpitDid.NotHere).contains("I can't"))
        val nav = NavSession("office", "Office")
        val out = Planner.plan(MegCommand.RemoveStop(), PlanContext(Lang.En, nav = nav))
        assertEquals(listOf(Effect.RemoveStop(true)), (out as Outcome.Done).effects)
        assertEquals(Outcome.Say(Replies(Lang.En).noTrip()), Planner.plan(MegCommand.RemoveStop(), PlanContext(Lang.En)))
    }
}
