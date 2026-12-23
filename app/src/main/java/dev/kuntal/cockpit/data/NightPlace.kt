package dev.kuntal.cockpit.data

/**
 * The car's last known position for the night colours, as Cockpit last read it (no GPS started, nothing sent anywhere); null when
 * location is not allowed or nothing is known. Cockpit's own screen sets it each time it checks the colours ([NightPlace.known]); the
 * run overlay over other apps reads it, so both change colour at the same sunset.
 */
object NightPlace {
    @Volatile var known: LatLon? = null
}
