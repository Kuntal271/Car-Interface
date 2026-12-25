package dev.kuntal.cockpit.source

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import android.os.SystemClock
import dev.kuntal.cockpit.data.GeoFix
import dev.kuntal.cockpit.data.LatLon
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * The car's position for the split screen's map and its navigation, from the unit's GPS (and the network fix until GPS has one).
 * Runs only while someone holds it ([hold]): the map while it is on screen, the navigation while a drive is on, so guidance carries
 * on behind other screens and the GPS rests otherwise. Main thread only.
 */
class LocationFeed(ctx: Context) {
    private val app = ctx.applicationContext
    private val lm = app.getSystemService(LocationManager::class.java)
    private val _fix = MutableStateFlow<GeoFix?>(null)
    val fix: StateFlow<GeoFix?> = _fix
    @Volatile private var gpsAt: Long? = null       // when the last GPS fix came; none yet: the network's is all there is
    @Volatile private var gpsMps: Float? = null     // that fix's speed, when it had one
    @Volatile private var fixAt: Long? = null       // when the fix being followed came, elapsed-realtime nanoseconds
    private val listener = LocationListener { l -> onFix(l) }
    private var running = false
    private var runningPrecise = false              // precise location was allowed when the listener was registered
    private val holders = HashSet<String>()

    /** The exact position, not only the area Android gives for "approximate". */
    val precise: Boolean get() = app.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    val allowed: Boolean
        get() = precise ||
            app.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    /** False when the owner has switched location off for the whole unit (the map then says so, with a way to Settings). */
    val enabled: Boolean get() = lm != null && runCatching { lm.isLocationEnabled }.getOrDefault(true)

    /** [who] wants fixes; the GPS starts if it can. False when location is not allowed (ask first) or there is no location service. */
    fun hold(who: String): Boolean {
        holders += who
        return start()
    }

    /**
     * Where the car most likely is when the GPS is not running (the map is not on screen): the fix being followed while it is recent,
     * else the newer of it and any provider's own memory, read without starting anything. Null when location is not allowed or nothing
     * is known.
     */
    fun lastKnown(nowNs: Long = SystemClock.elapsedRealtimeNanos()): LatLon? {
        if (!enabled) return null                         // location switched off: an old position is not where the car is now
        val held = _fix.value?.at?.takeIf { it.valid }
        val at = fixAt ?: 0L
        if (held != null && nowNs - at in 0..HELD_FRESH_NS) return held
        val l = newest()?.takeIf { held == null || it.elapsedRealtimeNanos > at } ?: return held
        return LatLon(l.latitude, l.longitude).takeIf { it.valid } ?: held
    }

    /**
     * A position no older than [maxAgeMs], for where the car was left: the fix being followed, else the newest one any provider
     * remembers (read without starting anything). Null when location is off or not allowed, or every fix is older.
     */
    fun fresh(maxAgeMs: Long, nowNs: Long = SystemClock.elapsedRealtimeNanos()): LatLon? {
        if (!enabled) return null
        val limit = maxAgeMs * NANOS_PER_MS
        val held = _fix.value?.at?.takeIf { it.valid && fixAt?.let { t -> nowNs - t in 0..limit } == true }
        if (held != null) return held
        val l = newest() ?: return null
        return LatLon(l.latitude, l.longitude).takeIf { it.valid && nowNs - l.elapsedRealtimeNanos in 0..limit }
    }

    /** The newest position any provider remembers, by the clock that never jumps; null when not allowed or none does. */
    @Suppress("MissingPermission")                    // checked by [allowed] just before
    private fun newest(): Location? = if (!allowed || lm == null) null else runCatching { lm.allProviders }.getOrDefault(emptyList())
        .mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }.maxByOrNull { it.elapsedRealtimeNanos }

    /**
     * The last GPS fix's speed in m/s and how old the fix is in ms ([nowNanos] on the elapsed-realtime clock), for screen control's
     * "parked only" ([dev.kuntal.cockpit.data.SpeedPick]); null with no GPS fix that carried a speed. Any thread.
     */
    fun gpsSpeed(nowNanos: Long = SystemClock.elapsedRealtimeNanos()): Pair<Double, Long>? {
        val at = gpsAt ?: return null
        val mps = gpsMps ?: return null
        return mps.toDouble() to (nowNanos - at) / NANOS_PER_MS
    }

    /** Back from Android's question or its settings: a GPS already running takes up precise location; one nobody holds stays off. */
    fun refresh() { if (running) start() }

    /** How old the last GPS fix is, with a speed or without; null before the first. The network's do not count. Any thread. */
    val gpsAgeMs: Long? get() = gpsAt?.let { (SystemClock.elapsedRealtimeNanos() - it) / NANOS_PER_MS }

    /** [who] is done; the GPS stops when nobody holds it any more. */
    fun release(who: String) {
        holders -= who
        if (holders.isEmpty()) stop()
    }

    /**
     * Listens to GPS and network whether they are on or off right now: a provider switched on later starts delivering without the
     * map having to be reopened. Android fixes how exact a request is when it is made: with precise location allowed since, it is made
     * again, or the positions would stay rough and without a speed.
     */
    @Suppress("MissingPermission")                    // checked by [allowed] just before
    private fun start(): Boolean {
        if (running && (runningPrecise || !precise)) return true
        if (!allowed || lm == null) return false
        if (running) runCatching { lm.removeUpdates(listener) }
        runningPrecise = precise
        val providers = runCatching { lm.allProviders }.getOrDefault(emptyList())
        newest()?.let(::onFix)
        for (p in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) {
            if (p in providers) runCatching { lm.requestLocationUpdates(p, INTERVAL_MS, 0f, listener, Looper.getMainLooper()) }
        }
        running = true
        return true
    }

    private fun stop() {
        if (!running) return
        runCatching { lm?.removeUpdates(listener) }
        running = false
    }

    private fun onFix(l: Location) {
        if (!l.latitude.isFinite() || !l.longitude.isFinite()) return
        val gps = l.provider == LocationManager.GPS_PROVIDER
        val lastGps = gpsAt
        if (gps) {
            gpsAt = l.elapsedRealtimeNanos
            gpsMps = l.speed.takeIf { l.hasSpeed() && it.isFinite() && it >= 0f }
        } else if (lastGps != null && networkWaits(l.elapsedRealtimeNanos - lastGps, l.accuracy.takeIf { l.hasAccuracy() })) {
            return
        }
        // A speed that is not a number would slip past the typing lock (NaN is never "faster than"): no speed is the honest answer.
        val speed = l.speed.takeIf { l.hasSpeed() && it.isFinite() && it >= 0f }
        fixAt = l.elapsedRealtimeNanos
        val bearing = l.bearing.takeIf { l.hasBearing() && it.isFinite() }
        val accuracy = l.accuracy.takeIf { l.hasAccuracy() && it.isFinite() && it >= 0f }
        _fix.value = GeoFix(l.latitude, l.longitude, bearing, speed, l.elapsedRealtimeNanos / NANOS_PER_MS, mock(l), accuracy)
    }

    companion object {
        private const val INTERVAL_MS = 1_000L

        /** A fix from a mock location provider (Android 12 named it isMock; the unit runs 11). */
        private fun mock(l: Location): Boolean =
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) l.isMock else l.isFromMockProvider

        /**
         * Whether a network fix [sinceGpsNs] after the last GPS fix is dropped: always while the GPS is fresh, and a rough one (a cell
         * tower's guess, over [GeoFix.ROUGH_M]) until the GPS has been silent [GPS_GONE_NS] (night review M2). One without an
         * accuracy passes: nothing says it is rough.
         */
        internal fun networkWaits(sinceGpsNs: Long, accuracyM: Float?): Boolean =
            sinceGpsNs < GPS_FRESH_NS || ((accuracyM ?: 0f) > GeoFix.ROUGH_M && sinceGpsNs < GPS_GONE_NS)

        private const val GPS_FRESH_NS = 10_000_000_000L
        /** Silent this long, the GPS is gone (a basement, a dead receiver): then even a rough network fix is better than none. */
        private const val GPS_GONE_NS = 120_000_000_000L
        private const val NANOS_PER_MS = 1_000_000L
        /** The fix being followed is the car's place this long without asking the providers what they remember. */
        private const val HELD_FRESH_NS = 60_000_000_000L
        @Volatile private var shared: LocationFeed? = null

        /**
         * The process's one feed: the map, its navigation and screen control's speed hold the same GPS listener. Keyed on the
         * Application (a test's new Application gets a new feed).
         */
        fun of(ctx: Context): LocationFeed = synchronized(this) {
            shared?.takeIf { it.app === ctx.applicationContext } ?: LocationFeed(ctx).also { shared = it }
        }
    }
}
