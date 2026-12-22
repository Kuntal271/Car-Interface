package dev.kuntal.cockpit.data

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
}
