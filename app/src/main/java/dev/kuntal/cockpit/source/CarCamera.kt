package dev.kuntal.cockpit.source

import dev.kuntal.cockpit.data.LatLon
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.location.OnLocationCameraTransitionListener
import org.maplibre.android.location.modes.CameraMode
import org.maplibre.android.maps.MapLibreMap
import kotlin.math.abs

/** What the map should show: the car ([located] and [follow]), the [whole] route, or wherever the driver left it; [tilt] in degrees. */
internal data class Aim(
    val located: Boolean, val follow: Boolean, val whole: Boolean, val moving: Boolean, val zoom: Double, val tilt: Double,
)

/** The camera calls of the map. [zoom] and [tilt] are the followed car's: MapLibre drops them while [start]'s move is still running. */
internal interface MapMoves {
    /** One of MapLibre's [CameraMode]s; NONE while nothing is followed. */
    val mode: Int

    /** Goes from nothing followed to the car, with this zoom and tilt; [settled] once that move ended or was cut short. */
    fun start(mode: Int, zoom: Double, tilt: Double, settled: () -> Unit)

    /** Follows in another way, or lets go (NONE). */
    fun steer(mode: Int)
    fun zoom(to: Double)
    fun tilt(to: Double)

    /** Moves a camera that follows nothing, in one move (a second would cancel the first); null leaves that part as it is. */
    fun free(zoom: Double?, tilt: Double?)

    /** Lets go of the car and fits the whole route. */
    fun whole()
}

/**
 * Turns what the map should show into camera calls. Following starts with an animated move, and MapLibre ignores the zoom and the
 * tilt asked for meanwhile: after the whole route the map stayed far out and flat for the rest of the drive. So the start carries
 * both, and they are set once more when it has ended, as they are by then.
 */
internal class CarCamera(private val map: MapMoves) {
    private var last: Aim? = null
    private var starts = 0

    fun aim(next: Aim) {
        val was = last
        last = next
        when {
            next.whole -> if (was?.whole != true) map.whole()
            next.located && next.follow -> follow(was, next)
            else -> {
                if (next.located && map.mode != CameraMode.NONE) map.steer(CameraMode.NONE)
                // the first look leaves the map where it opened; a lean is only ever taken off here (a drive ended while panned)
                val zoom = next.zoom.takeIf { was != null && was.zoom != it }
                val tilt = next.tilt.takeIf { was != null && was.tilt != it && it == 0.0 }
                if (zoom != null || tilt != null) map.free(zoom, tilt)
            }
        }
    }

    /** The map is going away: a move that ends after this changes nothing. */
    fun stop() { starts++ }

    private fun follow(was: Aim?, next: Aim) {
        val mode = if (next.moving) CameraMode.TRACKING_GPS else CameraMode.TRACKING
        if (map.mode == CameraMode.NONE) {
            val mine = ++starts
            map.start(mode, next.zoom, next.tilt) { if (mine == starts) settle() }
            return
        }
        if (map.mode != mode) map.steer(mode)
        if (was?.zoom != next.zoom) map.zoom(next.zoom)
        if (was?.tilt != next.tilt) map.tilt(next.tilt)
    }

    private fun settle() {
        val now = last?.takeIf { it.located && it.follow && !it.whole } ?: return
        map.zoom(now.zoom)
        map.tilt(now.tilt)
    }
}

/** [MapMoves] on MapLibre's own camera and location puck. [route] is what the whole route must fit. */
internal class LibreMoves(private val m: MapLibreMap, private val route: () -> List<LatLon>) : MapMoves {
    private val lc get() = m.locationComponent
    override val mode: Int get() = lc.cameraMode

    override fun start(mode: Int, zoom: Double, tilt: Double, settled: () -> Unit) {
        val done = object : OnLocationCameraTransitionListener {
            override fun onLocationCameraTransitionFinished(cameraMode: Int) = settled()
            override fun onLocationCameraTransitionCanceled(cameraMode: Int) = settled()
        }
        lc.setCameraMode(mode, START_MS, zoom, null, tilt, done)            // no bearing: the car's heading while it moves
    }

    override fun steer(mode: Int) { lc.cameraMode = mode }
    override fun zoom(to: Double) = lc.zoomWhileTracking(to, MOVE_MS)
    override fun tilt(to: Double) = lc.tiltWhileTracking(to, MOVE_MS)

    override fun free(zoom: Double?, tilt: Double?) {
        val z = zoom?.takeIf { abs(m.cameraPosition.zoom - it) > ZOOM_EPS }        // the driver's own pinch is there already
        if (z == null && tilt == null) return
        val to = CameraPosition.Builder()
        if (z != null) to.zoom(z)
        if (tilt != null) to.tilt(tilt)
        m.animateCamera(CameraUpdateFactory.newCameraPosition(to.build()), MOVE_MS.toInt())
    }

    /** Flat and north up, with room for the cards. */
    override fun whole() {
        val pts = route()
        if (pts.size < 2) return
        steer(CameraMode.NONE)
        val b = LatLngBounds.Builder().apply { pts.forEach { include(LatLng(it.lat, it.lon)) } }.build()
        val fit = CameraUpdateFactory.newLatLngBounds(b, 0.0, 0.0, WHOLE_PAD, WHOLE_PAD, WHOLE_PAD, WHOLE_PAD)
        runCatching { m.animateCamera(fit, MOVE_MS.toInt()) }
    }

    companion object {
        const val ZOOM_EPS = 0.05
        private const val START_MS = 750L                         // MapLibre's own
        private const val MOVE_MS = 300L
        private const val WHOLE_PAD = 96                          // px around the whole route: clear of the turn card and the bottom row
    }
}
