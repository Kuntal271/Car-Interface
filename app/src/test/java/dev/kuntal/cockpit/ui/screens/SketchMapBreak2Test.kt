package dev.kuntal.cockpit.ui.screens

import dev.kuntal.cockpit.data.LatLon
import dev.kuntal.cockpit.data.MapMath
import dev.kuntal.cockpit.data.NavState
import dev.kuntal.cockpit.data.Route
import dev.kuntal.cockpit.data.RouteProgress
import dev.kuntal.cockpit.data.Step
import dev.kuntal.cockpit.data.Turn
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import kotlin.math.cos
import kotlin.math.sin

/** QA breaks for the drawn map: zoom far past its ends, and a route of tens of thousands of points. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [SPLIT_SDK], qualifiers = "w1280dp-h800dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class SketchMapBreak2Test {
    /** One method for every case: see SplitScreenBreakTest. */
    @Test fun breaks() {
        val h = SplitHost()
        h.fix.value = SplitHost.CAR
        h.map.camera.status = MapStatus.Offline                                    // the sketch draws over the (fake) map too
        zoomPastBothEndsDrawsInTime(h)
        aHugeRouteDrawsInTime(h)
        h.close()
    }

    private fun SplitHost.frameMs(): Long {
        idle(50)
        val v = activity.window.decorView
        val t = System.nanoTime()
        v.draw(android.graphics.Canvas(android.graphics.Bitmap.createBitmap(v.width, v.height, android.graphics.Bitmap.Config.ARGB_8888)))
        return (System.nanoTime() - t) / 1_000_000
    }

    /** The camera's zoom is a plain var: a zoom far beyond MapMath's range must still draw, not spin in the street grid. */
    private fun zoomPastBothEndsDrawsInTime(h: SplitHost) {
        for (z in listOf(MapMath.MIN_ZOOM, MapMath.MAX_ZOOM, -50.0, 0.0, 25.0, 54.0, 55.0, 60.0, 1_000.0, Double.NaN, Double.NEGATIVE_INFINITY)) {
            h.map.camera.zoom = z
            val ms = h.frameMs()
            assertTrue("zoom $z took $ms ms", ms < SLOW_MS)
        }
        h.map.camera.zoom = MapMath.DRIVE_ZOOM
    }

    /** A cross-country route: 50k points, wiggling, must not take seconds per frame. */
    private fun aHugeRouteDrawsInTime(h: SplitHost) {
        val start = SplitHost.CAR.at
        val pts = List(50_000) { i -> LatLon(start.lat + i * 0.0002 + 0.0003 * sin(i * 0.7), start.lon + 0.0003 * cos(i * 1.3)) }
        val r = Route(pts, listOf(Step(0, Turn.Depart, "Go"), Step(pts.size - 1, Turn.Arrive, "Arrive")), 1e6, 4e4, SplitHost.TO)
        h.nav.state.value = NavState.Guiding(r, RouteProgress.of(r, start))
        h.frameMs()                                                                  // the first frame builds what it caches
        for (z in listOf(MapMath.DRIVE_ZOOM, MapMath.MIN_ZOOM, MapMath.MAX_ZOOM)) {
            h.map.camera.zoom = z
            val ms = h.frameMs()
            assertTrue("50k points at zoom $z took $ms ms", ms < SLOW_MS)
        }
        // the car moving along it: each fix recomputes what is ahead
        val t = System.nanoTime()
        for (i in 1..20) {
            h.fix.value = SplitHost.CAR.copy(lat = pts[i * 10].lat, lon = pts[i * 10].lon)
            h.nav.state.value = NavState.Guiding(r, RouteProgress.of(r, pts[i * 10], i * 10))
            h.frameMs()
        }
        val per = (System.nanoTime() - t) / 1_000_000 / 20
        assertTrue("moving along 50k points: $per ms per fix", per < SLOW_MS)
    }

    private companion object {
        const val SLOW_MS = 1_000L                                                    // generous for a JVM test; seconds is the break
    }
}
