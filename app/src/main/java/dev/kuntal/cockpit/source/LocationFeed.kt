package dev.kuntal.cockpit.source

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import dev.kuntal.cockpit.data.GeoFix
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * The car's position for the split screen's map, from the unit's GPS (and the network fix until GPS has one). Runs only between
 * [start] and [stop], that is while the map is on screen.
 */
class LocationFeed(ctx: Context) {
    private val app = ctx.applicationContext
    private val lm = app.getSystemService(LocationManager::class.java)
    private val _fix = MutableStateFlow<GeoFix?>(null)
    val fix: StateFlow<GeoFix?> = _fix
    private var gpsAt = 0L
    private val listener = LocationListener { l -> onFix(l) }
    private var running = false

    val allowed: Boolean
        get() = app.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            app.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    /** False when location is not allowed (ask first) or the unit has no location service. Main thread. */
    @Suppress("MissingPermission")                    // checked by [allowed] just before
    fun start(): Boolean {
        if (running) return true
        if (!allowed || lm == null) return false
        val providers = lm.getProviders(true)
        providers.mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }.maxByOrNull { it.time }?.let(::onFix)
        for (p in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) {
            if (p in providers) runCatching { lm.requestLocationUpdates(p, INTERVAL_MS, 0f, listener, Looper.getMainLooper()) }
        }
        running = true
        return true
    }

    fun stop() {
        if (!running) return
        runCatching { lm?.removeUpdates(listener) }
        running = false
    }

    private fun onFix(l: Location) {
        val gps = l.provider == LocationManager.GPS_PROVIDER
        if (gps) gpsAt = l.elapsedRealtimeNanos else if (l.elapsedRealtimeNanos - gpsAt < GPS_FRESH_NS) return   // GPS wins while fresh
        _fix.value = GeoFix(l.latitude, l.longitude, if (l.hasBearing()) l.bearing else null, if (l.hasSpeed()) l.speed else null)
    }

    private companion object {
        const val INTERVAL_MS = 1_000L
        const val GPS_FRESH_NS = 10_000_000_000L
    }
}
