package dev.kuntal.cockpit.data

import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.sinh
import kotlin.math.tan

/** Where the car is: a position, and its heading and speed when the GPS knows them. */
data class GeoFix(val lat: Double, val lon: Double, val bearing: Float? = null, val speedMps: Float? = null)

/** One map tile to draw: its address and its top-left corner relative to the map's centre, in tile pixels. */
data class TileAt(val z: Int, val x: Int, val y: Int, val left: Double, val top: Double)

/**
 * Web Mercator tile maths for the split screen's map (the "slippy map" scheme every raster tile server uses). Pure: the screen only
 * draws the tiles [visible] lists.
 */
object MapMath {
    const val TILE = 256
    const val MIN_ZOOM = 3
    const val MAX_ZOOM = 16                      // the deepest the minimal "canvas" basemaps go
    const val DRIVE_ZOOM = 16

    /** Bengaluru, shown until the first GPS fix. */
    val FALLBACK = GeoFix(12.9716, 77.5946)

    private fun worldSize(z: Int) = TILE.toDouble() * (1 shl z)

    fun worldX(lon: Double, z: Int): Double = (lon + HALF_TURN) / FULL_TURN * worldSize(z)

    fun worldY(lat: Double, z: Int): Double {
        val r = Math.toRadians(lat.coerceIn(-MAX_LAT, MAX_LAT))
        return (1.0 - ln(tan(r) + 1.0 / cos(r)) / PI) / 2.0 * worldSize(z)
    }

    fun lonAt(worldX: Double, z: Int): Double = worldX / worldSize(z) * FULL_TURN - HALF_TURN
    fun latAt(worldY: Double, z: Int): Double = Math.toDegrees(atan(sinh(PI * (1.0 - 2.0 * worldY / worldSize(z)))))

    /**
     * The tiles that cover a [w] x [h] pixel view (in tile pixels) centred on [fix], with [margin] pixels to spare on every side (room
     * for the map to turn with the car). Tiles off the top or bottom of the world are left out; across the date line x wraps.
     */
    fun visible(fix: GeoFix, z: Int, w: Double, h: Double, margin: Double = 0.0): List<TileAt> {
        val cx = worldX(fix.lon, z)
        val cy = worldY(fix.lat, z)
        val n = 1 shl z
        val x0 = floor((cx - w / 2 - margin) / TILE).toInt()
        val x1 = floor((cx + w / 2 + margin) / TILE).toInt()
        val y0 = floor((cy - h / 2 - margin) / TILE).toInt().coerceAtLeast(0)
        val y1 = floor((cy + h / 2 + margin) / TILE).toInt().coerceAtMost(n - 1)
        val out = ArrayList<TileAt>()
        for (ty in y0..y1) for (tx in x0..x1) {
            out += TileAt(z, Math.floorMod(tx, n), ty, tx * TILE.toDouble() - cx, ty * TILE.toDouble() - cy)
        }
        return out
    }

    private const val MAX_LAT = 85.05112878
    private const val HALF_TURN = 180.0
    private const val FULL_TURN = 360.0
}
