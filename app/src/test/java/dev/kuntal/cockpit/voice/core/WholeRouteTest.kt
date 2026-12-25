package dev.kuntal.cockpit.voice.core

import dev.kuntal.cockpit.data.MapMath
import dev.kuntal.cockpit.data.NavState
import dev.kuntal.cockpit.ui.screens.MapCamera
import dev.kuntal.cockpit.ui.screens.SplitHost
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** "Show me the whole route", "poora rasta dikhao": the whole route on the cockpit's map, said the way speech arrives. */
class WholeRouteTest {
    private fun act(said: String) = (LocalGrammar.parse(said)?.command as? MegCommand.Cockpit)?.act

    @Test fun theWaysItIsAsked() {
        listOf(
            "show me the whole route", "show the whole route", "whole route", "hey meg show me the entire route please",
            "poora rasta dikhao", "pura rasta dikhao", "poora route dikhao na", "route overview", "show the full route on the map",
        ).forEach { assertEquals(it, CockpitAct.MapWhole, act(it)) }
        assertEquals("map", ActForms.of(MegCommand.Cockpit(CockpitAct.MapWhole)))
        assertTrue(CockpitAct.MapWhole.shows)
    }

    @Test fun nearbyWordsStayWithTheirOwnCommands() {
        assertNotEquals(CockpitAct.MapWhole, act("show my location on the map"))
        assertNotEquals(CockpitAct.MapWhole, act("zoom out"))
    }

    @Test fun onlyARouteBeingGuidedCanBeShownWholeAndFollowingComesBack() {
        val c = MapCamera()
        assertFalse(c.showWhole(NavState.Idle))
        assertFalse(c.whole)
        val r = SplitHost.route()
        assertTrue(c.showWhole(NavState.Guiding(r, null)))
        assertTrue(c.whole && !c.follow)
        c.followAgain()
        assertTrue(!c.whole && c.follow)
    }

    /** "Zoom out" on the whole route: a step out from the followed car, not a dive onto the middle of the route. */
    @Test fun aZoomOnTheWholeRouteIsTheCarsAgain() {
        val c = MapCamera()
        c.showWhole(NavState.Guiding(SplitHost.route(), null))
        c.zoomBy(-1.0)
        assertTrue(!c.whole && c.follow)
        assertEquals(MapMath.DRIVE_ZOOM - 1, c.zoom, 0.0)
        c.follow = false                                                          // dragged away: a zoom stays where the driver looks
        c.zoomBy(1.0)
        assertFalse(c.follow)
    }

    @Test fun herLines() {
        assertEquals("Here's the whole route. The map follows you again in a moment.", CockpitReplies(Lang.En).say(CockpitAct.MapWhole, CockpitDid.Done()))
        assertEquals("Map pe abhi koi route nahi hai.", CockpitReplies(Lang.Hinglish).say(CockpitAct.MapWhole, CockpitDid.Nothing))
    }
}
