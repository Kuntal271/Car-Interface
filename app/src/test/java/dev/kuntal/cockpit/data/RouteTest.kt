package dev.kuntal.cockpit.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The open router's route, read and followed: polyline decoding, the words on the turn card, and where the car is on the line. */
class RouteTest {
    private val dest = Destination("Indiranagar", "Bengaluru", LatLon(12.97, 77.62))

    /** A straight road east along 12.97 N, one point every ~108 m, with a left turn at point 5 and the arrival at the end. */
    private fun straight(n: Int = 11): Route {
        val pts = (0 until n).map { LatLon(12.97, 77.60 + it * 0.001) }
        val steps = listOf(
            Step(0, Turn.Depart, "Head along MG Road"),
            Step(5, Turn.Left, "Turn left onto 100 Feet Road"),
            Step(n - 1, Turn.Arrive, "You have arrived"),
        )
        return Route(pts, steps, 1080.0, 120.0, dest)
    }

    @Test fun googlesPolylineExampleDecodes() {
        // The worked example from Google's polyline format page, at precision 5.
        val pts = Polyline.decode("_p~iF~ps|U_ulLnnqC_mqNvxq`@", precision = 5)
        assertEquals(3, pts.size)
        assertEquals(38.5, pts[0].lat, 1e-6); assertEquals(-120.2, pts[0].lon, 1e-6)
        assertEquals(40.7, pts[1].lat, 1e-6); assertEquals(-120.95, pts[1].lon, 1e-6)
        assertEquals(43.252, pts[2].lat, 1e-6); assertEquals(-126.453, pts[2].lon, 1e-6)
    }

    @Test fun brokenPolylinesStopInsteadOfThrowing() {
        assertEquals(emptyList<LatLon>(), Polyline.decode(""))
        assertEquals(emptyList<LatLon>(), Polyline.decode("€€€ नमस्ते 🚗"))
        assertEquals(1, Polyline.decode("_p~iF~ps|U_ulL", precision = 5).size)          // truncated in the middle of the second point
        assertTrue(Polyline.decode("~".repeat(10_000)).isEmpty())                       // endless continuation bytes do not overflow
    }

    @Test fun distancesReadTheWayADriverReadsThem() {
        assertEquals("10 m", RouteWords.distance(3.0))
        assertEquals("80 m", RouteWords.distance(83.0))
        assertEquals("350 m", RouteWords.distance(361.0))
        assertEquals("950 m", RouteWords.distance(960.0))
        assertEquals("1.0 km", RouteWords.distance(980.0))
        assertEquals("1.2 km", RouteWords.distance(1_249.0))
        assertEquals("12 km", RouteWords.distance(12_400.0))
        assertEquals("400 ft", RouteWords.distance(121.0, miles = true))
        assertEquals("0.3 mi", RouteWords.distance(483.0, miles = true))
        assertEquals("", RouteWords.distance(Double.NaN))
        assertEquals("", RouteWords.distance(-5.0))
    }

    @Test fun durationsAndArrival() {
        assertEquals("1 min", RouteWords.duration(4.0))
        assertEquals("45 min", RouteWords.duration(45 * 60.0))
        assertEquals("1 h 5 min", RouteWords.duration(65 * 60.0))
        assertEquals("", RouteWords.duration(Double.POSITIVE_INFINITY))
        assertEquals("1 h", RouteWords.duration(3_600.0))
        assertEquals(21 * 60 + 41, RouteWords.arrival(21 * 60 + 29, 12 * 60.0))
        assertEquals(10, RouteWords.arrival(23 * 60 + 50, 20 * 60.0))               // past midnight
        assertEquals(null, RouteWords.arrival(600, Double.NaN))
    }

    @Test fun manoeuvresBecomeInstructions() {
        assertEquals("Turn left onto 100 Feet Road", RouteWords.instruction("turn", "left", "100 Feet Road"))
        assertEquals("Turn slight right", RouteWords.instruction("turn", "slight right", ""))
        assertEquals("Continue onto Swamy Vivekananda Road", RouteWords.instruction("new name", "straight", "Swamy Vivekananda Road"))
        assertEquals("At the roundabout, take the 2nd exit onto Hosur Road", RouteWords.instruction("roundabout", "right", "Hosur Road", 2))
        assertEquals("Keep left at the fork", RouteWords.instruction("fork", "slight left", ""))
        assertEquals("Take the exit on the right onto NH 44", RouteWords.instruction("off ramp", "slight right", "NH 44"))
        assertEquals("Your destination is on the left", RouteWords.instruction("arrive", "left", "X"))
        assertEquals("Make a U-turn", RouteWords.instruction("turn", "uturn", ""))
        assertEquals("Continue straight", RouteWords.instruction("some future type", null, ""))
        assertEquals(Turn.SharpLeft, RouteWords.turnOf("turn", "sharp left"))
        assertEquals(Turn.Roundabout, RouteWords.turnOf("rotary", "left"))
        assertEquals(Turn.Straight, RouteWords.turnOf("turn", null))
        assertEquals("11th", RouteWords.ordinal(11)); assertEquals("22nd", RouteWords.ordinal(22)); assertEquals("3rd", RouteWords.ordinal(3))
    }

    @Test fun progressAlongAStraightRoad() {
        val r = straight()
        val p = RouteProgress.of(r, LatLon(12.97, 77.6025))!!                        // half way between points 2 and 3
        assertEquals(2, p.segment)
        assertEquals(r.along[2] + (r.along[3] - r.along[2]) / 2, p.alongM, 1.0)
        assertEquals(0.0, p.offM, 1.0)
        assertEquals(Turn.Left, p.next!!.turn)
        assertEquals(r.along[5] - p.alongM, p.toNextM, 1.0)
        assertEquals(r.lengthM - p.alongM, p.leftM, 1.0)
        assertTrue(p.leftS > 0)
        assertFalse(p.arrived)
    }

    @Test fun afterTheTurnTheNextStepIsTheArrival() {
        val p = RouteProgress.of(straight(), LatLon(12.97, 77.6065))!!
        assertEquals(Turn.Arrive, p.next!!.turn)
    }

    @Test fun offTheRoadIsMeasured() {
        val p = RouteProgress.of(straight(), LatLon(12.9715, 77.603))!!             // ~170 m north of the road
        assertTrue(p.offM > RouteProgress.OFF_ROUTE_M)
    }

    @Test fun theEndIsAnArrival() {
        val r = straight()
        assertTrue(RouteProgress.of(r, r.points.last())!!.arrived)
    }

    @Test fun nonsenseGivesNoProgress() {
        assertNull(RouteProgress.of(straight(), LatLon(Double.NaN, 77.6)))
        assertNull(RouteProgress.of(Route(listOf(LatLon(1.0, 1.0)), emptyList(), 0.0, 0.0, dest), LatLon(1.0, 1.0)))
        assertNull(RouteProgress.of(Route(emptyList(), emptyList(), 0.0, 0.0, dest), LatLon(1.0, 1.0)))
        // a route without steps still has progress; the hint may be anything
        assertNotNull(RouteProgress.of(Route(straight().points, emptyList(), 0.0, 0.0, dest), LatLon(12.97, 77.605), hint = 9_999))
        assertNotNull(RouteProgress.of(straight(), LatLon(12.97, 77.605), hint = -3))
    }

    @Test fun aRoadThatDoublesBackKeepsTheCarOnItsOwnPass() {
        // Out east 5 points, then back west on (nearly) the same road: at x = 77.602 the car is on the way out (hint 1) or back (hint 7).
        val out = (0..5).map { LatLon(12.97, 77.60 + it * 0.001) }
        val back = (4 downTo 0).map { LatLon(12.97002, 77.60 + it * 0.001) }
        val r = Route(out + back, emptyList(), 0.0, 0.0, dest)
        assertTrue(RouteProgress.of(r, LatLon(12.97001, 77.6025), hint = 1)!!.segment < 5)
        assertTrue(RouteProgress.of(r, LatLon(12.97001, 77.6025), hint = 7)!!.segment >= 5)
    }

    @Test fun theRoutersTimeSetsTheSpeed() {
        val r = straight()
        assertEquals(120.0 / r.lengthM, r.secondsPerMetre, 1e-9)
        assertEquals(0.12, Route(r.points, emptyList(), 0.0, Double.NaN, dest).secondsPerMetre, 1e-9)
    }
}
