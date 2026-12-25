package dev.kuntal.cockpit.ui.screens

import dev.kuntal.cockpit.data.LatLon
import dev.kuntal.cockpit.data.MapMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sin

/** The road ahead in two pieces: every fix sends the few points next to the car, not the whole route. */
class RoadAheadTest {
    private val points = List(5_000) { LatLon(12.9 + it * 0.0002, 77.6 + 0.0003 * sin(it * 0.3)) }

    /** The line drawn before it was cut in two: from the car on the line to the end. */
    private fun cutOnce(i: Int, car: LatLon): List<LatLon> {
        val (t, _) = MapMath.onSegment(car, points[i], points[i + 1])
        val a = points[i]
        val b = points[i + 1]
        return listOf(LatLon(a.lat + (b.lat - a.lat) * t, a.lon + (b.lon - a.lon) * t)) + points.drop(i + 1)
    }

    @Test fun aHundredFixesSendTheLongPieceOnlyWhenTheCarPassesItsStart() {
        val cutter = RoadCutter(points)
        var sent = 0
        var last: List<LatLon>? = null
        for (n in 0 until 100) {
            val i = n * 3 / 2                                                      // a vertex or two a second
            val car = LatLon((points[i].lat + points[i + 1].lat) / 2, points[i].lon + 1e-5)
            val road = cutter.at(i, car)
            assertEquals("fix $n", cutOnce(i, car), road.toList())
            assertTrue("fix $n sends ${road.near.size} points", road.near.size in 2..RoadCutter.PIECE + 1)
            assertSame("no gap", road.near.last(), road.far.first())
            if (road.far !== last) sent++
            last = road.far
        }
        assertEquals("150 points on, in pieces of 50", 3, sent)
    }

    /** GPS noise moves a standing car: only the first point of the short piece changes. */
    @Test fun aStandingCarSendsNothingFar() {
        val cutter = RoadCutter(points)
        val a = cutter.at(10, points[10])
        val b = cutter.at(10, LatLon(points[10].lat + 2e-5, points[10].lon))
        assertSame(a.far, b.far)
        assertEquals(a.near.drop(1), b.near.drop(1))
        assertTrue(a != b)
    }

    @Test fun theLastPieceTheWholeLineAndNoLine() {
        val cutter = RoadCutter(points)
        val end = cutter.at(points.size - 2, points.last())
        assertEquals(listOf(points.last(), points.last()), end.toList())
        assertTrue(end.far.isEmpty())
        assertEquals("a segment past the end is the last one", end.toList(), cutter.at(points.size + 5, points.last()).toList())
        assertEquals("off the route the whole line is drawn", points, cutter.whole.toList())
        assertNotSame(end.far, cutter.whole.far)
        for (few in listOf(emptyList(), points.take(1))) {
            assertTrue(RoadCutter(few).whole.isEmpty())
            assertTrue(RoadCutter(few).at(0, points[0]).isEmpty())
        }
    }

    @Test fun aLineThatWasNeverCutIsAllFar() {
        val road = RoadAhead.of(points)
        assertTrue(road.near.isEmpty())
        assertSame(points, road.far)
        assertSame(road, RoadAhead.of(road))
    }
}
