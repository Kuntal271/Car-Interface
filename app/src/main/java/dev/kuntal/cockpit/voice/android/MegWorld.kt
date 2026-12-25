package dev.kuntal.cockpit.voice.android

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.SystemClock
import dev.kuntal.cockpit.data.LatLon
import dev.kuntal.cockpit.data.MapMath
import dev.kuntal.cockpit.voice.core.Weather
import dev.kuntal.cockpit.voice.core.WorldFacts
import dev.kuntal.cockpit.voice.core.WorldMemory
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

/**
 * Where the car is and the weather there, for her chat ("will it rain on the way?", "where are we?"). The last known position (no
 * GPS is switched on for this), the area named by the phone's geocoder, and the current weather from Open-Meteo, which needs no
 * key. [refresh] runs when a turn starts, off the main thread, so by the time the driver has finished talking it is there; the chat
 * itself never waits for it ([sentence] gives what is known). Each part is kept a while ([WorldMemory]): an area does not change every minute.
 */
class MegWorld(ctx: Context) {
    private val app = ctx.applicationContext
    private val known = WorldMemory()
    @Volatile private var busy = false

    /** What she is told: "The car is in Indiranagar, Bengaluru. Weather there now: Light rain, 24°C." Empty when unknown. */
    fun sentence(): String = known.sentence(SystemClock.elapsedRealtime())

    /** Fetches afresh what is old or was not found. Any thread; returns at once. */
    fun refresh() {
        val now = SystemClock.elapsedRealtime()
        val needsPlace = known.placeDue(now)
        val needsWeather = known.weatherDue(now)
        if (busy || !needsPlace && !needsWeather) return
        busy = true
        Thread({
            try {
                lastFix()?.let { fix ->
                    if (needsPlace) known.placeTried(area(fix)?.also { named = LatLon(fix.latitude, fix.longitude) to it }, SystemClock.elapsedRealtime())
                    if (needsWeather) known.weatherTried(weatherAt(fix), SystemClock.elapsedRealtime())
                }
            } finally {
                busy = false
            }
        }, "meg-world").start()
    }

    @Volatile private var named: Pair<LatLon, String>? = null

    /** The area's name when it was looked up within a kilometre of here: a car drives out of a place, and a wrong name is worse than none. */
    fun areaNear(lat: Double, lon: Double): String? =
        named?.takeIf { (at, _) -> MapMath.distanceM(at, LatLon(lat, lon)) <= NEAR_M }?.second

    private fun lastFix(): Location? {
        val fine = app.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = app.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!fine && !coarse) return null
        val lm = app.getSystemService(LocationManager::class.java) ?: return null
        return runCatching {
            @Suppress("MissingPermission")             // checked just above
            lm.getProviders(true).mapNotNull { lm.getLastKnownLocation(it) }.maxByOrNull { it.time }
        }.getOrNull()
    }

    private fun area(fix: Location): String? = runCatching {
        if (!Geocoder.isPresent()) return null
        @Suppress("DEPRECATION")                     // the listener form is Android 13+; this app targets the Android 11 unit
        val a = Geocoder(app, Locale.ENGLISH).getFromLocation(fix.latitude, fix.longitude, 1)?.firstOrNull() ?: return null
        WorldFacts.place(a.subLocality, a.locality, a.adminArea)
    }.getOrNull()

    private fun weatherAt(fix: Location): Weather? = try {
        val url = URL(
            "https://api.open-meteo.com/v1/forecast?latitude=%.3f&longitude=%.3f&current=temperature_2m,apparent_temperature,weather_code,precipitation"
                .format(Locale.US, fix.latitude, fix.longitude),
        )
        val c = (url.openConnection() as HttpURLConnection).apply { connectTimeout = TIMEOUT_MS; readTimeout = TIMEOUT_MS }
        try {
            if (c.responseCode != HttpURLConnection.HTTP_OK) null else parse(c.inputStream.use { it.readBytes().toString(Charsets.UTF_8) })
        } finally {
            c.disconnect()
        }
    } catch (_: IOException) {
        null
    } catch (_: JSONException) {
        null
    }

    private fun parse(body: String): Weather? {
        val cur = JSONObject(body).optJSONObject("current") ?: return null
        if (!cur.has("weather_code") || !cur.has("temperature_2m")) return null
        return Weather(
            cur.getInt("weather_code"), cur.getDouble("temperature_2m"),
            cur.optDouble("apparent_temperature").takeUnless { it.isNaN() }, cur.optDouble("precipitation").takeUnless { it.isNaN() },
        )
    }

    private companion object {
        const val NEAR_M = 1_000.0
        const val TIMEOUT_MS = 4_000
    }
}
