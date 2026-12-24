package dev.kuntal.cockpit.voice.core

import java.net.URLEncoder

/**
 * The exact requests Meg hands to other apps, built as plain strings so they are tested on the JVM. voice/android turns them into
 * Intents (docs/VOICE.md 4.7).
 */
object TaskSpecs {
    const val YOUTUBE_MUSIC = "com.google.android.apps.youtube.music"
    const val GOOGLE_MAPS = "com.google.android.apps.maps"
    const val YOUTUBE = "com.google.android.youtube"

    /**
     * A Google Maps directions URL that opens straight into turn-by-turn navigation from the current location (`dir_action=navigate`).
     * [destination] is a name Maps resolves itself ("Phoenix Marketcity Whitefield") or "lat,lng"; [stops] become waypoints, in order.
     */
    fun mapsDirections(destination: String, stops: List<String> = emptyList()): String = buildString {
        append("https://www.google.com/maps/dir/?api=1&destination=").append(enc(destination))
        if (stops.isNotEmpty()) append("&waypoints=").append(stops.joinToString("%7C") { enc(it) })
        append("&travelmode=driving&dir_action=navigate")
    }

    /** Whether a Maps link starts turn-by-turn at once (Maps then keeps navigating behind the cockpit). */
    fun startsNavigation(url: String): Boolean = "dir_action=navigate" in url

    /** A Maps search around the car's current location ("petrol pump"): the driver picks one from the list, Meg does not guess. */
    fun mapsSearchNearby(query: String): String = "https://www.google.com/maps/search/?api=1&query=${enc(query)}"

    /** The same search as a geo: URI, for a Maps build (or another map app) that does not take the https form. */
    fun geoSearch(query: String): String = "geo:0,0?q=${enc(query)}"

    /** A picture search for [query], the words only, in whatever browser the unit has. */
    fun pictureSearch(query: String): String = "https://www.google.com/search?tbm=isch&q=${enc("$query wallpaper")}"

    /** The older navigation URI, kept as a fallback for Maps builds that ignore `dir_action`. */
    fun googleNavigation(destination: String): String = "google.navigation:q=${enc(destination)}&mode=d"

    /**
     * A tel: URI for a stored number, with spaces and dashes removed (a leading + is kept). An extension or a post-dial pause
     * ("x42", "ext. 12", ",123", ";ext=5") is dropped, so it is not glued onto the number; * and # stay (# escaped, or it ends the URI).
     */
    fun tel(number: String): String {
        val main = number.substringBefore(',').substringBefore(';').replace(EXTENSION, "")
        val d = main.filter { it.isDigit() || it == '+' || it == '*' || it == '#' }
        return "tel:" + (if (d.startsWith("+")) "+" else "") + d.filter { it != '+' }.replace("#", "%23")
    }
    private val EXTENSION = Regex("(?i)\\s*(?:ext\\.?|extension|x)\\s*\\d+\\s*$")

    // The (String, String) overload: encode(String, Charset) is Android 13+ and crashed every "set destination" on the Android 11 unit.
    private fun enc(s: String): String = URLEncoder.encode(s.trim(), "UTF-8")
}

/** Remembers the trip Meg started, so "raste mein petrol pump" can re-plan it with a stop. Meg cannot read another app's route. */
data class NavSession(val destination: String, val label: String, val stops: List<String> = emptyList()) {
    fun withStop(stop: String) = copy(stops = stops + stop)
    fun url() = TaskSpecs.mapsDirections(destination, stops)

    companion object {
        /** Google Maps' directions URLs take up to 9 waypoints on mobile; past that Maps drops stops silently, so Meg refuses instead. */
        const val MAX_STOPS = 9
    }
}
