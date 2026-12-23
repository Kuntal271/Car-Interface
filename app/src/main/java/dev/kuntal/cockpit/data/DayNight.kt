package dev.kuntal.cockpit.data

import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tan

/** When the dimmer night colours are used (Settings > Display > Night look). */
enum class NightLook(val label: String) { Sunset("Sunset"), Headlights("Lights"), Always("Always"), Never("Never") }

/** A rough position: enough for sun times to within about half an hour, which is all a colour change needs. */
data class Place(val lat: Double, val lon: Double) {
    companion object {
        /** No location permission is asked for: the time zone stands in for the position. */
        private val KNOWN = mapOf(
            "Asia/Kolkata" to Place(21.0, 78.0), "Asia/Calcutta" to Place(21.0, 78.0),
            "Asia/Dubai" to Place(25.2, 55.3), "Asia/Singapore" to Place(1.35, 103.8), "Asia/Tokyo" to Place(35.7, 139.7),
            "Europe/London" to Place(51.5, -0.1), "Europe/Berlin" to Place(52.5, 13.4), "Europe/Paris" to Place(48.9, 2.35),
            "America/New_York" to Place(40.7, -74.0), "America/Chicago" to Place(41.9, -87.6),
            "America/Denver" to Place(39.7, -105.0), "America/Los_Angeles" to Place(34.1, -118.2),
            "Australia/Sydney" to Place(-33.9, 151.2), "Australia/Melbourne" to Place(-37.8, 145.0), "Australia/Brisbane" to Place(-27.5, 153.0),
            "Australia/Perth" to Place(-31.95, 115.9), "Australia/Adelaide" to Place(-34.9, 138.6), "Pacific/Auckland" to Place(-36.85, 174.8),
            "America/Sao_Paulo" to Place(-23.5, -46.6), "America/Argentina/Buenos_Aires" to Place(-34.6, -58.4), "America/Santiago" to Place(-33.45, -70.7),
            "Africa/Johannesburg" to Place(-26.2, 28.0),
        )
        /** Zones wholly south of the equator: 25 degrees north there put the seasons the wrong way round (sunset hours early). */
        private val SOUTH = listOf("Australia/", "Antarctica/", "America/Argentina/")
        private const val DEFAULT_LAT = 25.0
        private const val DEG_PER_HOUR = 15.0
        private const val SEC_PER_HOUR = 3600.0

        /**
         * Where the sun is reckoned from: the car's last known position when location is allowed ([known]: Guwahati's sunset is an
         * hour before Bengaluru's in the same zone), else the time zone's place as before.
         */
        fun of(known: LatLon?, zone: ZoneId, at: ZonedDateTime): Place =
            known?.takeIf { it.valid }?.let { Place(it.lat, it.lon) } ?: of(zone, at)

        /** The zone's main city, else a latitude of 25 degrees north on the zone's own meridian (its UTC offset times 15). */
        fun of(zone: ZoneId, at: ZonedDateTime): Place = KNOWN[zone.id]
            ?: Place(
                if (SOUTH.any { zone.id.startsWith(it) }) -DEFAULT_LAT else DEFAULT_LAT,
                zone.rules.getStandardOffset(at.toInstant()).totalSeconds / SEC_PER_HOUR * DEG_PER_HOUR,
            )
    }
}

/** Sunrise and sunset (NOAA's approximation, official zenith 90.833 degrees), in local time. */
object SunTimes {
    private const val ZENITH = 90.833
    private const val DAYS = 365.0
    private const val MIN_PER_DAY = 1440
    private const val NOON_UTC_MIN = 720.0
    private const val MIN_PER_DEG = 4.0

    /**
     * Sunrise to sunset on [date] at [place], or null for a polar day or night (then [DayNight] uses fixed hours). The coefficients are
     * NOAA's published series for the equation of time and the sun's declination: naming each would hide the formula, not explain it.
     */
    @Suppress("MagicNumber")
    fun of(date: LocalDate, place: Place, zone: ZoneId): Pair<LocalTime, LocalTime>? {
        val g = 2 * Math.PI / DAYS * (date.dayOfYear - 1)
        val eqTime = 229.18 * (0.000075 + 0.001868 * cos(g) - 0.032077 * sin(g) - 0.014615 * cos(2 * g) - 0.040849 * sin(2 * g))
        val decl = 0.006918 - 0.399912 * cos(g) + 0.070257 * sin(g) - 0.006758 * cos(2 * g) + 0.000907 * sin(2 * g) -
            0.002697 * cos(3 * g) + 0.00148 * sin(3 * g)
        val lat = Math.toRadians(place.lat)
        val c = cos(Math.toRadians(ZENITH)) / (cos(lat) * cos(decl)) - tan(lat) * tan(decl)
        if (c < -1 || c > 1) return null
        val ha = Math.toDegrees(acos(c))
        val offsetMin = zone.rules.getOffset(date.atTime(LocalTime.NOON)).totalSeconds / 60.0
        fun local(utcMin: Double): LocalTime =
            LocalTime.ofSecondOfDay((((utcMin + offsetMin).roundToInt() % MIN_PER_DAY + MIN_PER_DAY) % MIN_PER_DAY) * 60L)
        val noon = NOON_UTC_MIN - MIN_PER_DEG * place.lon - eqTime
        return local(noon - MIN_PER_DEG * ha) to local(noon + MIN_PER_DEG * ha)
    }
}

/** Whether the night colours are on now. Pure: the time, the place and the headlights come in as arguments. */
object DayNight {
    private val FALLBACK = LocalTime.of(6, 30) to LocalTime.of(18, 30)

    fun night(look: NightLook, headlights: Headlights?, now: ZonedDateTime, place: Place): Boolean = when (look) {
        NightLook.Always -> true
        NightLook.Never -> false
        // Parking lights do not count: many cars keep them on in daylight. No headlight data: the sun decides.
        NightLook.Headlights -> if (headlights != null) headlights == Headlights.Low || headlights == Headlights.High else dark(now, place)
        NightLook.Sunset -> dark(now, place)
    }

    private fun dark(now: ZonedDateTime, place: Place): Boolean {
        val (rise, set) = SunTimes.of(now.toLocalDate(), place, now.zone) ?: FALLBACK
        val t = now.toLocalTime()
        return t.isBefore(rise) || !t.isBefore(set)
    }
}
