package dev.kuntal.cockpit.data

import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.sinh
import kotlin.math.sqrt
import kotlin.math.tan

/** A point on the earth, in degrees. */
data class LatLon(val lat: Double, val lon: Double) {
    /** False for NaN, infinities and anything off the globe: such a point is never drawn, routed to, or saved. */
    val valid: Boolean get() = lat.isFinite() && lon.isFinite() && lat in -MAX_LAT_DEG..MAX_LAT_DEG && lon in -MAX_LON_DEG..MAX_LON_DEG

    private companion object {
        const val MAX_LAT_DEG = 90.0
        const val MAX_LON_DEG = 180.0
    }
}

/** Where the car is: a position, and its heading and speed when the GPS knows them. */
data class GeoFix(
    val lat: Double,
    val lon: Double,
    val bearing: Float? = null,
    val speedMps: Float? = null,
    /** When it was taken, on the elapsed-realtime clock in ms; null when unknown (then it counts as current). */
    val atMs: Long? = null,
    /** From a mock location provider (a test drive, a GPS simulator): such a trip teaches nothing about real arrival times. */
    val mock: Boolean = false,
    /** How far off it may be, in metres (Android's 68% radius); null when the GPS does not say. */
    val accuracyM: Float? = null,
) {
    val at: LatLon get() = LatLon(lat, lon)

    /** Too rough to steer by (a cell tower's guess): more than [ROUGH_M] either way. Night review M2. */
    val rough: Boolean get() = (accuracyM ?: 0f) > ROUGH_M

    /**
     * Older than [STALE_MS] at [nowMs]: the GPS has not been heard from (a tunnel, a basement), so its position and speed are not
     * where the car is now (drive findings 3 and 8).
     */
    fun stale(nowMs: Long): Boolean = atMs != null && nowMs - atMs > STALE_MS

    companion object {
        const val STALE_MS = 10_000L
        const val ROUGH_M = 100f
    }

    /** Moving fast enough for the GPS heading to mean something: the map turns heading-up only then. */
    val moving: Boolean get() = (speedMps ?: 0f) > MapMath.MOVING_MPS && bearing?.isFinite() == true
}

/**
 * Earth maths for the split screen's map: Web Mercator (the projection every web map uses, so the drawn sketch and MapLibre agree)
 * and great-circle distance and bearing for route following. Pure.
 */
object MapMath {
    const val TILE = 256
    const val MIN_ZOOM = 3.0
    const val MAX_ZOOM = 19.0
    const val DRIVE_ZOOM = 16.0
    const val MOVING_MPS = 2f                    // under ~7 km/h the GPS heading wanders: the map keeps the heading it had

    /** Bengaluru, shown until the first GPS fix. */
    val FALLBACK = GeoFix(12.9716, 77.5946)

    private const val EARTH_M = 6_371_008.8

    private fun worldSize(z: Double) = TILE * Math.pow(2.0, z)

    fun worldX(lon: Double, z: Double): Double = (lon + HALF_TURN) / FULL_TURN * worldSize(z)

    fun worldY(lat: Double, z: Double): Double {
        val r = Math.toRadians(lat.coerceIn(-MAX_LAT, MAX_LAT))
        return (1.0 - ln(tan(r) + 1.0 / cos(r)) / PI) / 2.0 * worldSize(z)
    }

    fun lonAt(worldX: Double, z: Double): Double = worldX / worldSize(z) * FULL_TURN - HALF_TURN
    fun latAt(worldY: Double, z: Double): Double = Math.toDegrees(atan(sinh(PI * (1.0 - 2.0 * worldY / worldSize(z)))))

    /** Great-circle distance in metres (haversine). */
    fun distanceM(a: LatLon, b: LatLon): Double {
        val dLat = Math.toRadians(b.lat - a.lat)
        val dLon = Math.toRadians(b.lon - a.lon)
        val h = sin(dLat / 2) * sin(dLat / 2) + cos(Math.toRadians(a.lat)) * cos(Math.toRadians(b.lat)) * sin(dLon / 2) * sin(dLon / 2)
        return 2 * EARTH_M * asin(sqrt(h.coerceIn(0.0, 1.0)))
    }

    /** Initial bearing from [a] to [b], degrees clockwise from north, 0 until 360. */
    fun bearingDeg(a: LatLon, b: LatLon): Double {
        val la = Math.toRadians(a.lat)
        val lb = Math.toRadians(b.lat)
        val dLon = Math.toRadians(b.lon - a.lon)
        val y = sin(dLon) * cos(lb)
        val x = cos(la) * sin(lb) - sin(la) * cos(lb) * cos(dLon)
        return (Math.toDegrees(atan2(y, x)) + FULL_TURN) % FULL_TURN
    }

    /**
     * Where [p] falls on the segment [a]-[b]: the fraction along it (0..1) and the distance off it in metres. A local flat projection
     * (metres east and north of [a]) is exact enough for the few hundred metres a route segment spans.
     */
    fun onSegment(p: LatLon, a: LatLon, b: LatLon): Pair<Double, Double> {
        val k = Math.toRadians(1.0) * EARTH_M
        val c = cos(Math.toRadians(a.lat))
        val bx = (b.lon - a.lon) * k * c
        val by = (b.lat - a.lat) * k
        val px = (p.lon - a.lon) * k * c
        val py = (p.lat - a.lat) * k
        val len2 = bx * bx + by * by
        val t = if (len2 <= 0.0) 0.0 else ((px * bx + py * by) / len2).coerceIn(0.0, 1.0)
        val dx = px - t * bx
        val dy = py - t * by
        return t to sqrt(dx * dx + dy * dy)
    }

    private const val MAX_LAT = 85.05112878
    private const val HALF_TURN = 180.0
    private const val FULL_TURN = 360.0
}
