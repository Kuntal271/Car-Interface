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

    @Test fun arriveInstructionIsNotMistakenForEta() {
        // The last manoeuvre of every trip: "Arrive at …" is what to do, the sub text is the arrival time.
        val g = NavGuide.from("150 m", "Arrive at Toit Brewpub", "3 min · 0.2 km · 9:41 PM ETA")!!
        assertEquals("Arrive at Toit Brewpub", g.instruction)
        assertEquals("3 min · 0.2 km · 9:41 PM ETA", g.eta)
        assertEquals(Turn.Arrive, g.turn)
    }

    @Test fun streetNamedHBlockIsAnInstruction() {
        val g = NavGuide.from("300 m", "Turn right onto H Block Road", "18 min · 7 km")!!
        assertEquals("Turn right onto H Block Road", g.instruction)
        assertEquals("18 min · 7 km", g.eta)
        val sector = NavGuide.from("Turn left towards Sector H", null, null)!!
        assertEquals("Turn left towards Sector H", sector.instruction)
        assertNull(sector.eta)
    }

    @Test fun hindiNotificationKeepsTheTurn() {
        val g = NavGuide.from("250 मी", "100 फ़ीट रोड पर बाएँ मुड़ें", "12 मिनट · 4.5 किमी")!!
        assertEquals("100 फ़ीट रोड पर बाएँ मुड़ें", g.instruction)
        assertEquals("250 मी", g.distance)
        val km = NavGuide.from("1.2 किमी", "दाएँ रहें", null)!!
        assertEquals("दाएँ रहें", km.instruction)
        assertEquals("1.2 किमी", km.distance)
    }

    /** Bengaluru names roads by their width: that is no distance to the turn. */
    @Test fun aRoadNamedByItsWidthIsNoDistance() {
        val g = NavGuide.from("260 m · Turn left onto 80 Ft Rd", null, null)!!
        assertEquals("260 m", g.distance)
        assertEquals("Turn left onto 80 Ft Rd", g.instruction)
        val none = NavGuide.from("Turn left onto 80 Ft Rd", null, null)!!
        assertNull(none.distance)
        assertEquals("Turn left onto 80 Ft Rd", none.instruction)
        assertNull(NavGuide.from("Turn right onto 80 Ft Peripheral Rd", null, null)!!.distance)
        val feet = NavGuide.from("350 ft · Turn left onto 80 Ft Rd", null, null)!!
        assertEquals("350 ft", feet.distance)
        assertEquals("Turn left onto 80 Ft Rd", feet.instruction)
        assertEquals("300 m", NavGuide.from("300 m Main Rd", null, null)!!.distance)
    }
}
