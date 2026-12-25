package dev.kuntal.cockpit.voice.core

import java.util.Locale

/**
 * The world around the car, as she is told it: where it is and the weather there. Pure: the words for Open-Meteo's weather codes
 * (WMO codes) and the sentence are JVM tests; the fetch is voice/android/MegWorld.kt.
 */
data class Weather(val code: Int, val tempC: Double, val feelsC: Double? = null, val rainMm: Double? = null) {
    /** "Light rain, 24°C (feels 26°C)". */
    fun words(): String {
        val feels = feelsC?.takeIf { kotlin.math.abs(it - tempC) >= FEELS_GAP }?.let { " (feels ${it.toInt()}°C)" }.orEmpty()
        return "${describe(code)}, ${tempC.toInt()}°C$feels"
    }

    companion object {
        private const val FEELS_GAP = 2.0

        /** WMO weather interpretation codes, as Open-Meteo sends them: "codes=words", one group per line. */
        private val WMO: Map<Int, String> = """
            0=Clear sky
            1,2=Partly cloudy
            3=Overcast
            45,48=Fog
            51,53,55,56,57=Drizzle
            61,80=Light rain
            63,81=Rain
            65,82=Heavy rain
            66,67=Freezing rain
            71,73,75,77,85,86=Snow
            95,96,99=Thunderstorm
        """.trimIndent().lines().flatMap { l -> l.substringBefore('=').split(',').map { it.trim().toInt() to l.substringAfter('=') } }.toMap()

        fun describe(code: Int): String = WMO[code] ?: "Weather code $code"
    }
}

object WorldFacts {
    private const val STILL_NOW_MIN = 20

    /**
     * "The car is in Indiranagar, Bengaluru. Weather there now: Light rain, 24°C." Empty when nothing is known. Weather looked up
     * [weatherMin] minutes ago, when that is a while, is told as such and not as now.
     */
    fun sentence(place: String?, weather: Weather?, weatherMin: Int = 0): String = listOfNotNull(
        place?.takeIf { it.isNotBlank() }?.let { "The car is in $it." },
        weather?.let { (if (weatherMin < STILL_NOW_MIN) "Weather there now" else "Weather about $weatherMin minutes ago") + ": ${it.words()}." },
    ).joinToString(" ")

    /** An area name for the prompt from the geocoder's parts: "Indiranagar, Bengaluru"; null when it gave none. */
    fun place(subLocality: String?, locality: String?, admin: String?): String? =
        listOfNotNull(subLocality, locality ?: admin).map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase(Locale.ROOT) }
            .joinToString(", ").ifEmpty { null }
}
