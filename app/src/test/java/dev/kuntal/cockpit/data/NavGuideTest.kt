package dev.kuntal.cockpit.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The next turn from Google Maps' navigation notification, whatever order its lines come in. */
class NavGuideTest {
    @Test fun distanceInTheTitleInstructionInTheText() {
        val g = NavGuide.from("250 m", "Turn left onto 100 Feet Road", "12 min · 4.5 km · 9:41 PM ETA")!!
        assertEquals("Turn left onto 100 Feet Road", g.instruction)
        assertEquals("250 m", g.distance)
        assertEquals("12 min · 4.5 km · 9:41 PM ETA", g.eta)
    }

    @Test fun distanceAndInstructionOnOneLine() {
        val g = NavGuide.from("1.2 km - Keep right at the fork", "Outer Ring Road", "9:41 PM")!!
        assertEquals("Keep right at the fork", g.instruction)
        assertEquals("1.2 km", g.distance)
        assertEquals("9:41 PM", g.eta)
    }

    @Test fun noDistanceYet() {
        val g = NavGuide.from("Head north on MG Road", "toward Brigade Road", null)!!
        assertEquals("Head north on MG Road", g.instruction)
        assertNull(g.distance)
        assertNull(g.eta)
    }

    @Test fun nothingSaid() {
        assertNull(NavGuide.from(null, "  ", "", null))
    }

    @Test fun etaSeparatorsAreEven() {
        assertEquals("18 min · 7 km", NavGuide.from("300 m", "Turn right", "18 min • 7 km")!!.eta)
    }

    @Test fun theArrowComesFromTheWordsWhenMapsSendsNoImage() {
        assertEquals(Turn.Left, NavGuide("Turn left onto 100 Feet Road").turn)
        assertEquals(Turn.SlightRight, NavGuide("Keep right at the fork").turn)
        assertEquals(Turn.SharpLeft, NavGuide("Sharp left onto MG Road").turn)
        assertEquals(Turn.UTurn, NavGuide("Make a U-turn").turn)
        assertEquals(Turn.Roundabout, NavGuide("At the roundabout, take the 2nd exit").turn)
        assertEquals(Turn.Arrive, NavGuide("Your destination is on the right").turn)
        assertEquals(Turn.Straight, NavGuide("Continue on Outer Ring Road").turn)
        assertEquals(null, NavGuide("Outer Ring Road").turn)                    // "Ring" is not "right"; no direction: no arrow
        assertEquals("12 min", NavGuide("x", eta = "12 min · 4.5 km · 9:41 PM").etaLead)
        assertEquals("4.5 km · 9:41 PM", NavGuide("x", eta = "12 min · 4.5 km · 9:41 PM").etaRest)
        assertEquals(null, NavGuide("x", eta = "9:41 PM").etaRest)
    }
}
