package dev.kuntal.cockpit.data

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.tan

/** An area of the map, south-west to north-east, in degrees. */
data class AreaBounds(val south: Double, val west: Double, val north: Double, val east: Double) {
    val valid: Boolean get() = listOf(south, west, north, east).all { it.isFinite() } && south < north && west < east &&
        south >= -MAX_LAT && north <= MAX_LAT && west >= -MAX_LON && east <= MAX_LON

    private companion object {
        const val MAX_LAT = 85.0
        const val MAX_LON = 180.0
    }
}

/** What keeping an area takes: map tiles for each look (day and night are separate downloads) and the bytes they come to. */
data class AreaEstimate(val tiles: Int, val bytes: Long)

/** Whether an area can be kept, and if not, why, in what the driver can act on. */
sealed interface AreaCheck {
    data class Fits(val estimate: AreaEstimate) : AreaCheck
    /** More than one download may hold (OpenFreeMap's rule); [maxSideKm]: a square this wide around here fits. */
    data class TooLarge(val estimate: AreaEstimate, val maxSideKm: Int) : AreaCheck
    data object NoArea : AreaCheck
}

/** One kept area as the list shows it. [done] of [total] resources; [bytes] stored so far. */
data class OfflineArea(
    val id: Long,
    val name: String,
    val savedMs: Long,
    val bytes: Long,
    val done: Long,
    val total: Long,
    val state: AreaState,
    /** The driver said yes to mobile data for this download. */
    val mobileOk: Boolean = false,
) {
    val percent: Int get() = if (total <= 0) 0 else (done * PERCENT / total).toInt().coerceIn(0, PERCENT.toInt())
    private companion object { const val PERCENT = 100L }
}

enum class AreaState { Downloading, Waiting, Paused, Done, Failed, FullDisk, TooBig }

/**
 * OpenFreeMap's rules for offline areas (read 2026-12-23, docs/OFFLINE-MAPS.md): each download at most [MAX_TILES] tiles and
 * [MAX_BYTES], at most 4 parallel requests or MapLibre's own offline download at its default settings, started by the user, with a
 * unique User-Agent. A larger area is several downloads, each started by the driver. Pure: the tile pyramid is counted here.
 */
object OfflineAreas {
    const val MAX_TILES = 3_000
    const val MAX_BYTES = 50L * 1024 * 1024
    /** OpenFreeMap's vector tiles stop at 14; the map draws closer views from them. */
    const val MAX_ZOOM = 14
    /** Below this the whole region is one or two tiles: the country, not the roads. */
    const val MIN_ZOOM = 5
    /**
     * Bytes a tile is taken to weigh, on average, for the estimate before a download: a city's tiles are heavier than a highway's.
     * Generous on purpose, so the 50 MB is not passed during the download; the download itself also stops at it.
     */
    const val TILE_BYTES = 16_000L

    /** Web Mercator tiles of zoom [minZ]..[maxZ] that cover [b]. */
    fun tiles(b: AreaBounds, minZ: Int = MIN_ZOOM, maxZ: Int = MAX_ZOOM): Int = (minZ..maxZ).sumOf { z ->
        val n = 1 shl z
        val x0 = x(b.west, n); val x1 = x(b.east, n)
        val y0 = y(b.north, n); val y1 = y(b.south, n)
        (x1 - x0 + 1) * (y1 - y0 + 1)
    }

    fun estimate(b: AreaBounds): AreaEstimate = tiles(b).let { AreaEstimate(it, it * TILE_BYTES) }

    fun check(b: AreaBounds): AreaCheck {
        if (!b.valid) return AreaCheck.NoArea
        val e = estimate(b)
        return if (e.tiles <= MAX_TILES && e.bytes <= MAX_BYTES) AreaCheck.Fits(e)
        else AreaCheck.TooLarge(e, maxSideKm((b.south + b.north) / 2, (b.west + b.east) / 2))
    }

    /** The widest square (km) around [lat], [lon] that one download may hold. */
    fun maxSideKm(lat: Double, lon: Double): Int {
        var lo = 1; var hi = MAX_SIDE_KM
        while (lo < hi) {
            val mid = (lo + hi + 1) / 2
            val e = estimate(square(lat, lon, mid.toDouble()))
            if (e.tiles <= MAX_TILES && e.bytes <= MAX_BYTES) lo = mid else hi = mid - 1
        }
        return lo
    }

    /** A square [sideKm] wide centred on [lat], [lon]. */
    fun square(lat: Double, lon: Double, sideKm: Double): AreaBounds {
        val dLat = sideKm / 2 / KM_PER_DEG
        val dLon = sideKm / 2 / (KM_PER_DEG * cos(lat * PI / DEG_180).coerceAtLeast(MIN_COS))
        return AreaBounds(lat - dLat, lon - dLon, lat + dLat, lon + dLon)
    }

    /** "38 MB", "800 KB": a size as the list and the questions say it. */
    fun size(bytes: Long): String = when {
        bytes >= MB -> "${(bytes.toDouble() / MB).roundToInt()} MB"
        else -> "${(bytes.toDouble() / KB).roundToLong().coerceAtLeast(1)} KB"
    }

    private fun x(lon: Double, n: Int) = floor((lon + DEG_180) / DEG_360 * n).toInt().coerceIn(0, n - 1)
    private fun y(lat: Double, n: Int): Int {
        val r = lat * PI / DEG_180
        return floor((1 - ln(tan(r) + 1 / cos(r)) / PI) / 2 * n).toInt().coerceIn(0, n - 1)
    }

    private const val DEG_180 = 180.0
    private const val DEG_360 = 360.0
    private const val KM_PER_DEG = 111.32
    private const val MIN_COS = 0.05
    private const val MAX_SIDE_KM = 2_000
    private const val KB = 1024.0
    private const val MB = 1024L * 1024
}

/** What the card, the list and Meg say about kept areas. */
object OfflineWords {
    /** A kept area's name: when it was kept ("Area of 23 Dec, 14:05"). Never looked up online: that would send where the car is. */
    fun name(nowMs: Long, zone: java.time.ZoneId): String = "Area of " +
        java.time.format.DateTimeFormatter.ofPattern("d MMM, HH:mm", java.util.Locale.ENGLISH).withZone(zone).format(java.time.Instant.ofEpochMilli(nowMs))

    /** What she or the card says about [c]: the size first, or why not and what would fit. */
    fun says(c: AreaCheck): String = when (c) {
        is AreaCheck.Fits -> "Keep this area for use without signal? About ${OfflineAreas.size(c.estimate.bytes)} for each of the day and night maps."
        is AreaCheck.TooLarge -> "This area is too large to keep in one go: about ${OfflineAreas.size(c.estimate.bytes)}. Zoom in: up to about " +
            "${c.maxSideKm} by ${c.maxSideKm} km fits here."
        AreaCheck.NoArea -> "There is no map on screen to keep yet."
    }

    /** Mobile data: asked before anything is downloaded on it. */
    fun mobileAsk(e: AreaEstimate): String = "You're on mobile data. Download about ${OfflineAreas.size(e.bytes * 2)} on it?"

    /** Not enough room on the unit: in words, with how much is needed and free. */
    fun noRoom(need: Long, free: Long): String = "Not enough space: this needs about ${OfflineAreas.size(need)} and ${OfflineAreas.size(free)} is free."

    /** What one area's row says under its name: its size and state. */
    fun line(a: OfflineArea): String = when (a.state) {
        AreaState.Done -> OfflineAreas.size(a.bytes)
        AreaState.Downloading -> "Keeping: ${a.percent}%, ${OfflineAreas.size(a.bytes)}"
        AreaState.Waiting -> "Waiting for a connection: ${a.percent}%"
        AreaState.Paused -> "Paused: waiting for Wi-Fi, ${a.percent}%"
        AreaState.Failed -> "Stopped: the download failed at ${a.percent}%"
        AreaState.FullDisk -> "Stopped: the storage is full at ${a.percent}%"
        AreaState.TooBig -> "Stopped at the 50 MB limit: ${a.percent}% kept"
    }
}
