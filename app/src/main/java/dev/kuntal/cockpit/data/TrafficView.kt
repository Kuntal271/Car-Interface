package dev.kuntal.cockpit.data

import java.util.Locale

/**
 * Live traffic without a provider of our own: Google Maps itself, opened on its traffic layer through Google's documented Maps URL
 * ("Displaying a map", https://developers.google.com/maps/documentation/urls/get-started: `map_action=map`, `layer=traffic`; no key).
 * Cockpit never draws, reads or repeats the traffic: what the driver sees is Google's. Pure.
 */
object TrafficView {
    const val MAPS = "com.google.android.apps.maps"
    const val ZOOM = 13

    /** The map on the traffic layer, centred on [at] when there is a fix; with none, no centre at all (Maps starts where it is). */
    fun url(at: LatLon?): String {
        val centre = at?.takeIf { it.valid }?.let { "&center=" + String.format(Locale.US, "%.5f,%.5f", it.lat, it.lon) }.orEmpty()
        return "https://www.google.com/maps/@?api=1&map_action=map$centre&zoom=$ZOOM&layer=traffic"
    }
}
