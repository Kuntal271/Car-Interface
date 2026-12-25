package dev.kuntal.cockpit.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import java.io.File

/*
 * Where the car was left: the position when a recorded trip ends, so "where did I park?" has an answer the driver never had to give.
 * One spot, in the app's own files, replaced by the next trip, gone on "forget where I parked". It leaves the unit only when the
 * driver asks Meg to walk there (Google Maps gets the spot then). Pure: the position comes in from the location feed.
 */

/** The car was left at [at] at [atMs] (wall clock). */
data class ParkedSpot(val at: LatLon, val atMs: Long)

interface ParkedStore {
    fun get(): ParkedSpot?
    fun put(s: ParkedSpot)
    fun clear()
}

class MemoryParkedStore(private var spot: ParkedSpot? = null) : ParkedStore {
    override fun get() = spot
    override fun put(s: ParkedSpot) { spot = s }
    override fun clear() { spot = null }
}

/** One line in [file]: latitude, longitude, time. A damaged line is no spot. */
class FileParkedStore(private val file: File) : ParkedStore {
    override fun get(): ParkedSpot? = synchronized(this) { TextFiles.lines(file).firstOrNull()?.let(::decode) }
    override fun put(s: ParkedSpot) { synchronized(this) { TextFiles.write(file, encode(s) + "\n") } }
    override fun clear() { synchronized(this) { file.delete() } }

    companion object {
        fun encode(s: ParkedSpot) = listOf(s.at.lat, s.at.lon, s.atMs).joinToString("\t")
        fun decode(line: String): ParkedSpot? {
            val c = TextFiles.cells(line)
            val lat = c.getOrNull(0)?.toDoubleOrNull()
            val lon = c.getOrNull(1)?.toDoubleOrNull()
            val at = c.getOrNull(2)?.toLongOrNull()
            return if (lat == null || lon == null || at == null) null else LatLon(lat, lon).takeIf { it.valid }?.let { ParkedSpot(it, at) }
        }
    }
}

object Parking {
    /** A fix older than this at the end of a trip may be from the last turn but one: no spot rather than a wrong one. */
    const val MAX_FIX_AGE_MS = 2 * 60_000L
    /** How long the GPS is held for one fix when the car stops with no other app holding it ([StopFix]). */
    const val ASK_MS = 60_000L
    /** A fix asked for at a stop must be this fresh: the position the GPS remembered from before is not where it stopped. */
    const val ASKED_FIX_AGE_MS = 10_000L
    /** The file in the app's own files directory. */
    const val FILE = "parked.txt"

    /**
     * Called when a recorded trip is saved (the vehicle hub never records the simulator's). [fix] is a position no older than
     * [MAX_FIX_AGE_MS], or null. With none the old spot goes too: the car has moved since, and an answer from it would be wrong.
     */
    fun tripEnded(store: ParkedStore, fix: LatLon?, endMs: Long) {
        val at = fix?.takeIf { it.valid }
        if (at == null) store.clear() else store.put(ParkedSpot(at, endMs))
    }

    /** A trip saved more than this after it ended was closed at a later start (a power cut): where the unit is now proves nothing. */
    const val LATE_MS = 15 * 60_000L

    /**
     * [t] was saved at [nowMs]. The spot is stamped with the trip's own end, not the save some minutes later: "remember I parked on
     * level 3", said on getting out, is then newer than the spot and still told. A trip closed long after it ended clears the spot.
     */
    fun saved(store: ParkedStore, fix: LatLon?, t: TripRecord, nowMs: Long) =
        tripEnded(store, fix.takeIf { nowMs - t.endMs in 0..LATE_MS }, t.endMs)

    /**
     * Where the car was left, best first: the last position seen at driving speed in this trip ([DrivingFix]: the walk to the office
     * with Lite on the phone, or a basement with no sky, came after it), else a fix from the last two minutes, else the one asked
     * for when the car stopped ([StopFix]).
     */
    fun spot(driving: LatLon?, fresh: LatLon?, stopped: LatLon?): LatLon? = driving ?: fresh ?: stopped
}

/**
 * The spot when no other app holds the GPS. With an OBD adapter nothing asks for a position during a drive unless the map is open,
 * so the fix at the trip's end was often missing and the spot cleared. When the car stops with a trip open, one fix is asked for
 * (the GPS held at most [Parking.ASK_MS]) and kept until the car moves again; the trip that ends at that stop is noted there.
 */
class StopFix {
    @Volatile private var spot: LatLon? = null

    /** The fix taken since the car last stopped, for the trip saved now; null when it moved since, or none came. */
    fun spot(): LatLon? = spot

    /**
     * Runs for the life of the core. [stopped]: a trip is open and the car stands (or the adapter fell silent with the ignition).
     * [ask] holds the GPS for one fresh fix and lets it go; it is cancelled if the car moves on first.
     */
    suspend fun watch(stopped: Flow<Boolean>, ask: suspend () -> LatLon?) {
        stopped.distinctUntilChanged().collectLatest { standing ->
            spot = null
            if (standing) spot = ask()?.takeIf { it.valid }
        }
    }

    companion object {
        /** A trip is open and the car is not moving: link up and at walking pace, or the adapter gone quiet. Never the simulator. */
        fun standing(s: VehicleUiState, tripOpen: Boolean): Boolean = tripOpen && when (s.link) {
            Link.Connected -> (s.sample?.speedKmh ?: 0.0) <= TripRecorder.MOVE_KMH
            Link.Lost, Link.Off, Link.Connecting -> true          // the adapter fell silent: the ignition, most likely; it retries
            Link.Simulated -> false
        }
    }
}

/**
 * The last position seen while the car moved at driving speed ([DRIVE_KMH]), taken (and forgotten) when the trip is saved. Walking
 * away with the phone is slower, and a basement gives no fix at all: either way the spot stays where the car was last seen driving.
 * The metres driven since that fix are counted ([moved], from the car's own speed): with an OBD adapter the GPS is held only for a
 * minute when the trip opens, and a fix from then, 20 km before the stop, is no spot ([TripPlaces.NEAR_M], as for a trip's name).
 */
class DrivingFix {
    private var last: LatLon? = null
    private var since = 0.0

    /** A fix [at] while the car goes [kmh]: kept when that is driving speed. */
    @Synchronized fun note(kmh: Double?, at: LatLon?) {
        if ((kmh ?: 0.0) > DRIVE_KMH && at != null && at.valid) { last = at; since = 0.0 }
    }

    /** The car went [kmh] for [dtMs] (a speed reading of the vehicle hub): counted after the fix while at driving speed. */
    @Synchronized fun moved(kmh: Double?, dtMs: Long) {
        val v = kmh?.takeIf { it.isFinite() && it > DRIVE_KMH } ?: return
        if (last != null && dtMs > 0) since += v / KMH_PER_MPS * dtMs / MS_PER_S
    }

    /** The position for the trip saved now, or null when the car drove on more than [TripPlaces.NEAR_M] after it; the next trip starts with none. */
    @Synchronized fun take(): LatLon? = last.takeIf { since <= TripPlaces.NEAR_M }.also { last = null; since = 0.0 }

    companion object {
        /** Faster than anyone walks or runs with the phone. */
        const val DRIVE_KMH = 10.0
        private const val KMH_PER_MPS = 3.6
        private const val MS_PER_S = 1_000.0
    }
}
