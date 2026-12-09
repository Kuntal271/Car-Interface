package dev.kuntal.cockpit.data

import dev.kuntal.cockpit.vehicle.SessionCsv
import dev.kuntal.cockpit.vehicle.VehicleSample
import java.io.File
import java.io.Writer

/**
 * Writes live OBD sessions to [dir] as [SessionCsv] files, one per connection, and keeps the newest [keep]. Each file starts with the
 * header and is flushed every [flushEvery] lines and on [stop], so a power cut loses a second or so, never the file.
 * Only real adapter data is recorded; the caller decides that (the simulator is never written).
 */
class SessionRecorder(private val dir: File, private val keep: Int = 10, private val flushEvery: Int = 20) {
    private var out: Writer? = null
    private var pending = 0
    private var lastTs = Long.MIN_VALUE

    val recording: Boolean get() = out != null

    /** [name] is supplied by the caller (it owns the clock), e.g. "session-20261209-1830.csv". */
    fun accept(s: VehicleSample, name: () -> String) {
        if (s.tsMs == lastTs) return                    // the UI-rate re-emission of the same poll cycle
        lastTs = s.tsMs
        val w = out ?: open(name()) ?: return
        try {
            w.write(SessionCsv.line(s)); w.write("\n")
            if (++pending >= flushEvery) { w.flush(); pending = 0 }
        } catch (_: java.io.IOException) { stop() }      // storage full or removed: stop quietly, the drive goes on
    }

    fun stop() {
        try { out?.close() } catch (_: java.io.IOException) { }
        out = null; pending = 0; lastTs = Long.MIN_VALUE
    }

    fun files(): List<File> = dir.listFiles { f -> f.isFile && f.name.endsWith(".csv") }?.sortedByDescending { it.name } ?: emptyList()

    private fun open(name: String): Writer? = try {
        dir.mkdirs()
        files().drop(keep - 1).forEach { it.delete() }   // room for the new one
        File(dir, name).bufferedWriter().also { it.write(SessionCsv.HEADER); it.write("\n"); out = it }
    } catch (_: java.io.IOException) { null }

    companion object { const val DIR = "sessions" }
}
