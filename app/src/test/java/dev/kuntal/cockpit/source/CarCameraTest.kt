package dev.kuntal.cockpit.source

import dev.kuntal.cockpit.data.NavState
import dev.kuntal.cockpit.ui.screens.MapCamera
import dev.kuntal.cockpit.ui.screens.SplitHost
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.maplibre.android.location.modes.CameraMode

/**
 * Following the car after something else: the zoom and the lean must be the drive's, though MapLibre drops both while the camera is on
 * its way to the car. [FakeMap] behaves as MapLibre 13.0.2 does (LocationComponent.zoomWhileTracking, LocationCameraController).
 */
class CarCameraTest {
    private class FakeMap(var zoomNow: Double = 16.0, var tiltNow: Double = 0.0) : MapMoves {
        override var mode = CameraMode.NONE
        val calls = mutableListOf<String>()
        private var arrive: (() -> Unit)? = null
        private var settled: (() -> Unit)? = null
        private val posted = ArrayDeque<() -> Unit>()

        override fun start(mode: Int, zoom: Double, tilt: Double, settled: () -> Unit) {
            cut()
            this.mode = mode
            arrive = { zoomNow = zoom; tiltNow = tilt }
            this.settled = settled
        }

        /** A new mode cancels the move; MapLibre tells its listener a moment later (posted), and until then still drops calls. */
        private fun cut() {
            val told = settled ?: return
            settled = null
            posted += { arrive = null; told() }
        }

        override fun steer(mode: Int) { if (mode != this.mode) { cut(); this.mode = mode } }
        override fun zoom(to: Double) { if (arrive == null && mode != CameraMode.NONE) zoomNow = to }
        override fun tilt(to: Double) { if (arrive == null && mode != CameraMode.NONE) tiltNow = to }
        override fun free(zoom: Double?, tilt: Double?) { calls += "free $zoom $tilt"; zoom?.let { zoomNow = it }; tilt?.let { tiltNow = it } }
        override fun whole() { calls += "whole"; steer(CameraMode.NONE); zoomNow = 10.0; tiltNow = 0.0 }

        /** The move to the car ends, or what was posted runs. */
        fun later() {
            while (posted.isNotEmpty()) posted.removeFirst()()
            arrive?.invoke()
            arrive = null
            settled?.also { settled = null }?.invoke()
        }
    }

    private fun MapCamera.aim(moving: Boolean = true, tilt: Double = LEAN, located: Boolean = true) = Aim(located, follow, whole, moving, zoom, tilt)

    @Test fun afterTheWholeRouteTheMapIsCloseAndLeaningAgain() {
        val map = FakeMap()
        val car = CarCamera(map)
        val c = MapCamera()
        car.aim(c.aim()); map.later()
        assertEquals("opened while guiding: it leans", listOf(16.0, LEAN), listOf(map.zoomNow, map.tiltNow))
        c.showWhole(NavState.Guiding(SplitHost.route(), null))
        car.aim(c.aim())
        assertEquals(10.0, map.zoomNow, 0.0)
        c.followAgain()
        car.aim(c.aim()); map.later()
        assertEquals("the drive's zoom", 16.0, map.zoomNow, 0.0)
        assertEquals("and its lean", LEAN, map.tiltNow, 0.0)
        assertEquals(CameraMode.TRACKING_GPS, map.mode)
    }

    /** The first fix comes after the map opened far out: the drive's zoom, not the city's. */
    @Test fun theFirstFixBringsTheMapDownToTheCar() {
        val map = FakeMap(zoomNow = 11.0)
        val car = CarCamera(map)
        val c = MapCamera()
        car.aim(c.aim(located = false, tilt = 0.0))
        assertEquals("nothing to look at yet: the city stays", 11.0, map.zoomNow, 0.0)
        car.aim(c.aim(tilt = 0.0)); map.later()
        assertEquals(16.0, map.zoomNow, 0.0)
    }

    @Test fun aTapOnPlusOnTheWayToTheCarCounts() {
        val map = FakeMap(zoomNow = 10.0)
        val car = CarCamera(map)
        val c = MapCamera()
        car.aim(c.aim())
        c.zoomBy(1.0)
        car.aim(c.aim())
        map.later()
        assertEquals(17.0, map.zoomNow, 0.0)
        assertEquals(LEAN, map.tiltNow, 0.0)
    }

    /** The car stops while the camera is still on its way: another way of following cuts the move short. */
    @Test fun stoppingOnTheWayKeepsTheZoomAndTheLean() {
        val map = FakeMap(zoomNow = 10.0)
        val car = CarCamera(map)
        val c = MapCamera()
        car.aim(c.aim(moving = true))
        car.aim(c.aim(moving = false))
        assertEquals(CameraMode.TRACKING, map.mode)
        map.later()
        assertEquals(listOf(16.0, LEAN), listOf(map.zoomNow, map.tiltNow))
    }

    @Test fun aMoveThatEndsAfterTheDriverDraggedAwayChangesNothing() {
        val map = FakeMap(zoomNow = 10.0)
        val car = CarCamera(map)
        val c = MapCamera()
        car.aim(c.aim())
        c.follow = false
        car.aim(c.aim())
        assertEquals(CameraMode.NONE, map.mode)
        map.later()
        assertEquals("left where the drag left it", 10.0, map.zoomNow, 0.0)
        assertTrue("${map.calls}", map.calls.isEmpty())
        // panned: the buttons still zoom, and the end of the drive takes the lean off, both in one move
        c.zoomBy(1.0)
        car.aim(c.aim(tilt = 0.0))
        assertEquals(listOf("free 17.0 0.0"), map.calls)
    }

    @Test fun aMapThatIsGoneIsLeftAlone() {
        val map = FakeMap(zoomNow = 10.0)
        val car = CarCamera(map)
        car.aim(MapCamera().aim())
        car.stop()
        map.steer(CameraMode.TRACKING)
        map.later()
        assertEquals(10.0, map.zoomNow, 0.0)
    }

    private companion object { const val LEAN = 45.0 }
}
