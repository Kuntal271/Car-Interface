package dev.kuntal.cockpit.source

import dev.kuntal.cockpit.data.Destination
import dev.kuntal.cockpit.data.LatLon
import dev.kuntal.cockpit.data.MapMath
import dev.kuntal.cockpit.data.Route
import dev.kuntal.cockpit.data.RouteProgress
import dev.kuntal.cockpit.data.Turn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.cos
import kotlin.random.Random

/**
 * Night review M3, on the recorded route to the petrol pump, whose U-turn is 210 m before the end on a divided road: with the car's
 * heading, GPS noise never puts the car on the opposite carriageway past the U-turn before it gets there, a route cut just after the
 * U-turn never "arrives" across the median, and the U-turn itself, driven, is still followed.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class UTurnSnapTest {
    private val r: Route = OpenRoute.parseRoute(
        requireNotNull(javaClass.classLoader!!.getResource("maps/blr/osrm_petrol.json")).readText(), Destination("Pump", "", LatLon(13.0, 77.7)),
    )!!
    private val uturn = r.steps.first { it.turn == Turn.UTurn }
    private val uAlong = r.along[uturn.pointIndex]

    /** The true place [a] metres along [route], and the bearing of the road there. */
    private fun at(route: Route, a: Double): Pair<LatLon, Float> {
        val i = route.along.indices.last { route.along[it] <= a }.coerceAtMost(route.points.size - 2)
        val t = ((a - route.along[i]) / (route.along[i + 1] - route.along[i]).coerceAtLeast(1e-6)).coerceIn(0.0, 1.0)
        val p = LatLon(route.points[i].lat + t * (route.points[i + 1].lat - route.points[i].lat), route.points[i].lon + t * (route.points[i + 1].lon - route.points[i].lon))
        return p to MapMath.bearingDeg(route.points[i], route.points[i + 1]).toFloat()
    }

    private fun noisy(p: LatLon, rnd: Random, m: Double) =
        LatLon(p.lat + rnd.nextDouble(-m, m) / 111_320.0, p.lon + rnd.nextDouble(-m, m) / (111_320.0 * cos(Math.toRadians(p.lat))))

    /** Drives [route] from [from] to [to] metres, 10 m a fix, with 5 m noise: the furthest point along the line the car was put. */
    private fun drive(route: Route, from: Double, to: Double, seed: Int, heading: Boolean): Pair<Double, Boolean> {
        val rnd = Random(seed)
        var hint = route.along.indices.last { route.along[it] <= from }.coerceAtMost(route.points.size - 2)
        var furthest = 0.0
        var arrived = false
        var a = from
        while (a <= to) {
            val (p, h) = at(route, a)
            val pr = RouteProgress.of(route, noisy(p, rnd, 5.0), hint, if (heading) h else null)!!
            hint = pr.segment
            furthest = maxOf(furthest, pr.alongM - a)                     // how far ahead of the true place it was put
            arrived = arrived || pr.arrived
            a += 10.0
        }
        return furthest to arrived
    }

    @Test fun beforeTheUTurnTheCarIsNeverPutPastIt() {
        val ahead = (0 until 100).map { seed -> drive(r, uAlong - 400, uAlong - 10, seed, heading = true).first }
        assertTrue("put ahead of itself by up to ${ahead.max()} m", ahead.all { it < 60.0 })
    }

    @Test fun aRouteCutJustAfterTheUTurnNeverArrivesAcrossTheMedian() {
        val end = r.along.indices.first { r.along[it] >= uAlong + 110 }
        val cut = Route(r.points.take(end + 1), r.steps.filter { it.pointIndex <= end }, uAlong + 110, r.durationS, r.to)
        val arrived = (0 until 100).count { seed -> drive(cut, uAlong - 400, uAlong - 10, seed, heading = true).second }
        assertEquals("arrived across the median", 0, arrived)
    }

    @Test fun theUTurnItselfIsStillFollowedToTheEnd() {
        val (_, arrived) = drive(r, uAlong - 200, r.lengthM, 7, heading = true)
        assertTrue("followed round the U-turn to the pump", arrived)
    }

    /** Out of a tunnel, or after a restart on the kept route: the last known place is 500 m back, so the whole line is looked at. */
    @Test fun afterAGapTheCarIsNotPutPastTheUTurnEither() {
        val hint = r.along.indices.last { r.along[it] <= uAlong - 700 }
        for (noise in listOf(5.0, 10.0)) {
            val past = (0 until 2_000).count { seed ->
                val rnd = Random(seed)
                val (p, h) = at(r, uAlong - rnd.nextDouble(60.0, 190.0))
                RouteProgress.of(r, noisy(p, rnd, noise), hint, h)!!.alongM > uAlong
            }
            assertEquals("of 2000, with $noise m of noise", 0, past)
        }
    }
}
