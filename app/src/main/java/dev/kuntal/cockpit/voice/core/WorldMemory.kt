package dev.kuntal.cockpit.voice.core

/**
 * What is known of the world around the car, and how old it is (night round, M31). The place and the weather are kept apart: each is
 * asked for again [KEEP_MS] after it was last found, and [RETRY_MS] after a try that found nothing (one lost fetch at engine start left
 * her without weather for a quarter of an hour). Old weather is told with its age, very old is not told. Pure: the clock is given in.
 */
class WorldMemory {
    private class Part<T : Any> {
        var value: T? = null
        var foundAt = 0L
        var triedAt: Long? = null

        fun due(now: Long): Boolean {
            val tried = triedAt ?: return true
            return now - tried >= if (value != null && foundAt == tried) KEEP_MS else RETRY_MS
        }

        fun tried(v: T?, now: Long) { triedAt = now; if (v != null) { value = v; foundAt = now } }
        fun upTo(ageMs: Long, now: Long): T? = value?.takeIf { now - foundAt <= ageMs }
    }

    private val place = Part<String>()
    private val weather = Part<Weather>()

    @Synchronized fun placeDue(now: Long) = place.due(now)
    @Synchronized fun weatherDue(now: Long) = weather.due(now)

    /** A look-up of the place ended with [v]; null: it found nothing. */
    @Synchronized fun placeTried(v: String?, now: Long) = place.tried(v, now)
    @Synchronized fun weatherTried(v: Weather?, now: Long) = weather.tried(v, now)

    @Synchronized fun sentence(now: Long): String =
        WorldFacts.sentence(place.upTo(PLACE_MS, now), weather.upTo(WEATHER_MS, now), ((now - weather.foundAt) / MINUTE_MS).toInt())

    companion object {
        private const val MINUTE_MS = 60_000L
        const val KEEP_MS = 15 * MINUTE_MS
        const val RETRY_MS = MINUTE_MS / 2
        /** A car drives out of a place sooner than the weather changes. */
        const val PLACE_MS = 30 * MINUTE_MS
        const val WEATHER_MS = 60 * MINUTE_MS
    }
}
