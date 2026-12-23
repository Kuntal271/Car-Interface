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
        // the lead: a question about the traffic opens Google Maps' traffic view (team home builds it)
        for (s in listOf("how is the traffic", "how's the traffic", "traffic kaisa hai", "kitna traffic hai")) {
            assertEquals(s, MegCommand.Cockpit(CockpitAct.Traffic(true)), cmd(s))
        }
        assertFalse(cmd("show traffic to home") is MegCommand.Cockpit)
    }

    @Test fun untilMapsBuildsThemSheSaysSo() {
        val r = CockpitReplies(Lang.En)
        assertEquals("I couldn't open Google Maps' traffic. Check that Google Maps is on this unit.", r.say(CockpitAct.Traffic(true), CockpitDid.NotHere))
        assertEquals("Here's Google Maps' traffic, beside the map.", r.say(CockpitAct.Traffic(true), CockpitDid.Done()))
        assertEquals("Our map shows no traffic of its own. Close Google Maps to hide it.", r.say(CockpitAct.Traffic(false), CockpitDid.Nothing))
        val nav = NavSession("office", "Office", listOf("petrol pump", "atm"))
        val out = Planner.plan(MegCommand.RemoveStop(), PlanContext(Lang.En, nav = nav))
        assertEquals(listOf(Effect.RemoveStop(true, index = 0)), (out as Outcome.Done).effects)
        assertEquals(listOf("atm"), out.nav?.stops)
        // none left (finding 53): she says so, and nothing is done
        assertEquals(Outcome.Say(Replies(Lang.En).noStops()), Planner.plan(MegCommand.RemoveStop(), PlanContext(Lang.En, nav = NavSession("office", "Office"))))
        assertEquals(Outcome.Say(Replies(Lang.En).noTrip()), Planner.plan(MegCommand.RemoveStop(), PlanContext(Lang.En)))
    }
}

/** The lead's last list: "yes keep it" as a yes, the Maps settings page by name. */
class LastListWordsTest {
    @Test fun yesKeepItIsAYes() {
        for (s in listOf("yes keep it", "haan rakh lo")) assertEquals(s, MegCommand.Yes, LocalGrammar.parseAnswer(s))
        assertEquals(MegCommand.No, LocalGrammar.parseAnswer("no"))
    }

    @Test fun theMapsSettingsPage() {
        for (s in listOf("open maps settings", "offline maps", "open arrival times")) {
            assertEquals(s, MegCommand.OpenSettings("maps"), LocalGrammar.parse(s)?.command)
        }
    }
}

/** Her words for a stop on the way, from team maps' StopNote: name and minutes, or the plain truth. */
class StopRepliesTest {
    private val r = StopReplies(Lang.En)
    private val shell = dev.kuntal.cockpit.data.Destination("Shell, MG Road", "", dev.kuntal.cockpit.data.LatLon(12.97, 77.6))

    @Test fun eachNoteSaysWhatHappened() {
        assertEquals("Added Shell, MG Road on the way; it adds 4 min.", r.say(dev.kuntal.cockpit.data.StopNote.Added(shell, 4)))
        assertEquals("I found no petrol pump near the route, so the route stays as it was.", r.say(dev.kuntal.cockpit.data.StopNote.NotFound("petrol pump")))
        assertEquals("There's no signal to look for atm; the route goes on as it was.", r.say(dev.kuntal.cockpit.data.StopNote.NotSearched("atm")))
        assertEquals("I found Shell, MG Road, but no route through it came back; the old route goes on.", r.say(dev.kuntal.cockpit.data.StopNote.NoRoute(shell)))
        assertEquals("That's three stops already, the most our map takes.", r.say(dev.kuntal.cockpit.data.StopNote.TooMany))
        assertEquals(Replies(Lang.En).noTrip(), r.say(dev.kuntal.cockpit.data.StopNote.NoTrip))
    }
}
