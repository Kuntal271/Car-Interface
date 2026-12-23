package dev.kuntal.cockpit.data

/** Where the car's speed came from. */
enum class SpeedSource {
    /** A real OBD adapter, connected and answering. */
    CAR,

    /** The phone's or unit's GPS. */
    GPS,

    /** The built-in simulator (the demo's made-up drive). */
    SIMULATED,

    /** Nothing says: no adapter, no fresh GPS fix (location off, not allowed, or no fix yet), no simulator. */
    NONE,
}

/** The car's speed now and where it came from; [kmh] is null exactly when [source] is [SpeedSource.NONE]. */
data class SpeedRead(val kmh: Double?, val source: SpeedSource)

/**
 * Picks the speed screen control's "parked only" setting goes by (ADR-0016): a real adapter's when it is connected and its reading
 * fresh, else the GPS's from a fix younger than [FRESH_MS], else the simulator's, else none. The simulator comes last because on the
 * phone demo the GPS speed is true and the simulator's is not. Pure: the ages are worked out by the caller from its own clocks.
 */
object SpeedPick {
    /** A reading older than this says nothing about now (a car brakes from 50 km/h to a stop in about 3 s). */
    const val FRESH_MS = 5_000L

    /** The fastest a reading may be and still be a car's: a glitch (a GPS jump, a garbled frame) is no speed at all. */
    const val MAX_KMH = 300.0

    private const val MPS_TO_KMH = 3.6

    /**
     * [car]: the adapter's speed and how old it is ([carAgeMs]), null without one connected; [gpsMps]: the last GPS fix's speed in
     * m/s and its age ([gpsAgeMs]), null without one; [sim]: the simulator's speed, null when it is not running.
     */
    fun pick(car: Double?, carAgeMs: Long?, gpsMps: Double?, gpsAgeMs: Long?, sim: Double?): SpeedRead {
        fresh(car, carAgeMs)?.let { return SpeedRead(it, SpeedSource.CAR) }
        fresh(gpsMps?.times(MPS_TO_KMH), gpsAgeMs)?.let { return SpeedRead(it, SpeedSource.GPS) }
        sane(sim)?.let { return SpeedRead(it, SpeedSource.SIMULATED) }
        return SpeedRead(null, SpeedSource.NONE)
    }

    /** Under this the car stands: a parked GPS reads 1 to 3 km/h, which the map shows as 0. */
    const val STILL_KMH = 3.0

    /**
     * The speed the map shows (team maps' item 3): the adapter's or the GPS's from [read], in km/h, never the simulator's (a made-up
     * speed on a real map); a GPS standstill's jitter as 0. Null: a dash, never the last value (none fresh within [FRESH_MS]).
     */
    fun onMap(read: SpeedRead): Double? = read.kmh?.takeIf { read.source == SpeedSource.CAR || read.source == SpeedSource.GPS }
        ?.let { if (it < STILL_KMH) 0.0 else it }

    private fun fresh(kmh: Double?, ageMs: Long?): Double? = sane(kmh)?.takeIf { ageMs != null && ageMs in 0..FRESH_MS }

    private fun sane(kmh: Double?): Double? = kmh?.takeIf { it.isFinite() && it >= 0.0 && it <= MAX_KMH }
}

/**
 * The speed as the app reads it right now, for the screens that show where it comes from (Settings > Screen control). The shell sets
 * [read] (it knows the adapter and the GPS); until then nothing is known.
 */
object SpeedNow {
    @Volatile var read: () -> SpeedRead = { SpeedRead(null, SpeedSource.NONE) }

    private val _changes = kotlinx.coroutines.flow.MutableStateFlow(0L)

    /** Moves on whenever what [read] says may have changed (a new GPS fix): a screen showing the source reads it again. */
    val changes: kotlinx.coroutines.flow.StateFlow<Long> = _changes

    fun changed() { _changes.value = _changes.value + 1 }
}
