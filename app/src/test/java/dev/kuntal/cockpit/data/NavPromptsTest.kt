package dev.kuntal.cockpit.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** What the open navigation says out loud: a scripted drive, fed state by state, and the exact lines that come out. */
class NavPromptsTest {
    private val to = Destination("Toit", "Indiranagar", LatLon(0.0, 0.1))

    /** A straight road east along the equator, a point every ~10 m, with a left, a right 90 m later, a "continue", a left and the end. */
    private fun route() = Route(
        points = List(1000) { LatLon(0.0, it * 0.00009) },
        steps = listOf(
            Step(0, Turn.Depart, "Head along Indiranagar Double Road"),
            Step(200, Turn.Left, "Turn left onto MG Road"),
            Step(209, Turn.Right, "Turn right onto 100 Feet Road"),
            Step(400, Turn.Straight, "Continue onto CMH Road"),
            Step(600, Turn.Left, "Turn left onto Old Airport Road"),
            Step(999, Turn.Arrive, "Your destination is on the left"),
        ),
        distanceM = 10_000.0, durationS = 23 * 60.0, to = to,
    )

    /** Where the car is when it is [along] metres down [r], worked out the way RouteProgress.of does it. */
    private fun at(r: Route, along: Double, off: Double = 0.0): RouteProgress {
        val seg = r.along.indexOfLast { it <= along }.coerceIn(0, r.points.size - 2)
        val next = r.steps.firstOrNull { it.pointIndex > seg } ?: r.steps.last()
        val left = r.lengthM - along
        return RouteProgress(seg, along, off, next, r.along[next.pointIndex] - along, left, left * r.secondsPerMetre)
    }

    /** [toNext] metres before the step at point [step]. */
    private fun before(r: Route, step: Int, toNext: Double, off: Double = 0.0) = at(r, r.along[step] - toNext, off)

    private fun guiding(r: Route, p: RouteProgress?, rerouting: Boolean = false) = NavState.Guiding(r, p, rerouting = rerouting)

    private fun NavPrompts.run(states: List<NavState>, speed: Double? = TOWN, miles: Boolean = false) = states.mapNotNull { on(it, speed, miles) }

    @Test fun aTownDriveSaysEachBandOnceThroughJitterAndAGpsGap() {
        val r = route()
        val said = NavPrompts().run(
            listOf(
                NavState.Planning(to, waitingForGps = true),
                NavState.Planning(to),
                guiding(r, at(r, 0.0)),
                guiding(r, before(r, 200, 480.0)),          // far
                guiding(r, before(r, 200, 470.0)),
                guiding(r, before(r, 200, 490.0)),          // jitter: a little back, still the far band
                guiding(r, before(r, 200, 150.0)),          // near
                guiding(r, before(r, 200, 160.0)),          // jitter out of the near band and back in
                guiding(r, before(r, 200, 148.0)),
                guiding(r, before(r, 200, 50.0)),           // now
                guiding(r, before(r, 209, 80.0)),           // past the left, the right is 80 m on
                guiding(r, before(r, 200, 3.0)),            // jitter back onto the left already taken
                guiding(r, before(r, 209, 30.0)),
                guiding(r, before(r, 400, 480.0)),          // a "continue" gets no far line
                guiding(r, before(r, 400, 140.0)),
                guiding(r, before(r, 400, 30.0)),           // ...and no "now" either
                guiding(r, at(r, r.along[600] + 100.0)),    // a GPS gap: the left at 600 was never seen, and is not said late
                guiding(r, before(r, 999, 450.0)),
                guiding(r, before(r, 999, 100.0)),
                guiding(r, before(r, 999, 20.0)),           // arriving is the Arrived state's line
                NavState.Arrived(to),
                NavState.Arrived(to),
                NavState.Idle,
            ),
        )
        assertEquals(
            listOf(
                "Starting route to Toit, 23 minutes",
                "In 500 metres, turn left onto MG Road, then turn right onto 100 Feet Road",
                "In 150 metres, turn left onto MG Road, then turn right onto 100 Feet Road",
                "Turn left onto MG Road, then turn right onto 100 Feet Road",
                "In 80 metres, turn right onto 100 Feet Road",
                "Turn right onto 100 Feet Road",
                "In 140 metres, continue onto CMH Road",
                "In 450 metres, your destination is on the left",
                "In 100 metres, your destination is on the left",
                "You have arrived",
            ),
            said,
        )
    }

    @Test fun onTheHighwayTheBandsComeEarlier() {
        val r = route()
        val said = NavPrompts().run(
            listOf(guiding(r, before(r, 200, 1_200.0)), guiding(r, before(r, 200, 990.0)), guiding(r, before(r, 200, 300.0)), guiding(r, before(r, 200, 110.0))),
            speed = HIGHWAY,
        )
        assertEquals(
            listOf(
                "Starting route to Toit, 21 minutes",             // started 800 m in: the time left, not the whole route's
                "In 1 kilometre, turn left onto MG Road, then turn right onto 100 Feet Road",
                "In 300 metres, turn left onto MG Road, then turn right onto 100 Feet Road",
                "Turn left onto MG Road, then turn right onto 100 Feet Road",
            ),
            said,
        )
    }

    @Test fun inTownTheNearLineIsCloseAndAFarLineRightBeforeItIsSkipped() {
        val r = route()
        // 200 m out at town speed is too close to the near band (150 m) for a far line of its own.
        val said = NavPrompts().run(listOf(guiding(r, at(r, 0.0)), guiding(r, before(r, 200, 200.0)), guiding(r, before(r, 200, 150.0))))
        assertEquals(listOf("Starting route to Toit, 23 minutes", "In 150 metres, turn left onto MG Road, then turn right onto 100 Feet Road"), said)
    }

    @Test fun milesSayFeetAndMiles() {
        val r = route()
        val said = NavPrompts().run(
            listOf(guiding(r, at(r, 0.0)), guiding(r, before(r, 200, 800.0)), guiding(r, before(r, 200, 250.0))),
            speed = HIGHWAY, miles = true,
        )
        assertEquals(
            listOf(
                "Starting route to Toit, 23 minutes",
                "In half a mile, turn left onto MG Road, then turn right onto 100 Feet Road",
                "In 800 feet, turn left onto MG Road, then turn right onto 100 Feet Road",
            ),
            said,
        )
    }

    @Test fun reroutingIsSilentAndTheNewRouteIsSaidOnce() {
        val r = route()
        val again = route()
        val said = NavPrompts().run(
            listOf(
                guiding(r, at(r, 0.0)),
                guiding(r, before(r, 200, 480.0)),                          // far said
                guiding(r, before(r, 200, 150.0, off = 80.0)),              // off the road, not yet rerouting: the old near line is wrong
                guiding(r, before(r, 200, 150.0, off = 90.0), rerouting = true),
                guiding(r, before(r, 200, 140.0, off = 90.0), rerouting = true),
                guiding(again, before(again, 200, 140.0)),                  // the new route: its own bands start afresh
                guiding(again, before(again, 200, 130.0)),
                guiding(again, before(again, 200, 130.0, off = 90.0), rerouting = true),
                NavState.Guiding(again, before(again, 200, 130.0, off = 90.0), offline = true),     // no signal: the same route stays
                NavState.Guiding(again, before(again, 200, 128.0, off = 95.0), offline = true),     // still off it: said once only
                guiding(again, before(again, 200, 40.0)),
            ),
        )
        assertEquals(
            listOf(
                "Starting route to Toit, 23 minutes",
                "In 500 metres, turn left onto MG Road, then turn right onto 100 Feet Road",
                "New route. In 140 metres, turn left onto MG Road, then turn right onto 100 Feet Road",
                "Off the route. A new route needs a signal",                // item 17: no wrong turn, but why no new one
                "Turn left onto MG Road, then turn right onto 100 Feet Road",
            ),
            said,
        )
    }

    @Test fun planningAndFailuresAreSilentAndAStopStartsOver() {
        val r = route()
        val said = NavPrompts().run(
            listOf(
                NavState.Planning(to),
                NavState.Failed(to, NetFail.Offline),
                NavState.Planning(to),
                guiding(r, null),                                   // a route but no fix yet: the router's own time
                guiding(r, at(r, 0.0)),
                NavState.Idle,
                guiding(r, at(r, r.lengthM / 2)),
            ),
            speed = null,
        )
        assertEquals(listOf("Starting route to Toit, 23 minutes", "Starting route to Toit, 12 minutes"), said)
    }

    @Test fun anArrivalWithoutASideSaysItIsAhead() {
        val r = Route(
            List(100) { LatLon(0.0, it * 0.00009) }, listOf(Step(0, Turn.Depart, "Head off along the route"), Step(99, Turn.Arrive, "You have arrived")),
            1000.0, 120.0, to,
        )
        val said = NavPrompts().run(listOf(guiding(r, before(r, 99, 120.0))))
        assertEquals(listOf("Starting route to Toit, 1 minute. In 120 metres, your destination is ahead"), said)
    }

    @Test fun distancesAndTimesAreReadAsWords() {
        assertEquals("300 metres", NavPrompts.spokenDistance(300.0))
        assertEquals("1 kilometre", NavPrompts.spokenDistance(1_000.0))
        assertEquals("1.2 kilometres", NavPrompts.spokenDistance(1_200.0))
        assertEquals("400 feet", NavPrompts.spokenDistance(122.0, miles = true))
        assertEquals("1 mile", NavPrompts.spokenDistance(1_609.0, miles = true))
        assertEquals("12 miles", NavPrompts.spokenDistance(19_312.0, miles = true))
        assertEquals("1 minute", NavPrompts.spokenDuration(20.0))
        assertEquals("1 hour 5 minutes", NavPrompts.spokenDuration(3_900.0))
        assertEquals("2 hours", NavPrompts.spokenDuration(7_200.0))
        assertEquals("", NavPrompts.spokenDuration(Double.NaN))
        assertNull(NavPrompts().on(NavState.Idle, 10.0))
    }

    private companion object {
        const val TOWN = 13.0          // ~47 km/h
        const val HIGHWAY = 28.0       // ~100 km/h
    }

    /** Only a "now" turn line may cut into Meg: the arrival right after one is not urgent too (it waits for her sentence). */
    @Test fun onlyTheNowTurnIsUrgentNotTheArrivalAfterIt() {
        val r = route()
        val p = NavPrompts()
        p.on(guiding(r, at(r, 0.0)), TOWN)
        p.on(guiding(r, before(r, 200, 480.0)), TOWN)
        assertEquals(false, p.lastWasNow)
        assertEquals("Turn left onto MG Road, then turn right onto 100 Feet Road", p.on(guiding(r, before(r, 200, 50.0)), TOWN))
        assertEquals(true, p.lastWasNow)
        assertEquals("You have arrived", p.on(NavState.Arrived(to), TOWN))
        assertEquals(false, p.lastWasNow)
    }
}
