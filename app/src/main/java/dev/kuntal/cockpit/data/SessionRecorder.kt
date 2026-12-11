package dev.kuntal.cockpit.data

import dev.kuntal.cockpit.vehicle.SessionCsv
import dev.kuntal.cockpit.vehicle.VehicleSample
import java.io.File
import java.io.IOException
import java.io.Writer

/**
 * Writes live OBD sessions to [dir] as [SessionCsv] files, one per connection, and keeps the newest [keep]. Each file starts with the
 * header and is flushed every [flushEvery] lines and on [stop], so a power cut loses a second or so, never the file.
 * Only real adapter data is recorded; the caller decides that (the simulator is never written).
 *
 * A write or open failure (storage full, removed, read-only) stops recording until the next [stop] (the link dropped or recording
 * was switched off): retrying on the next sample reopened the same file name within the same second and truncated what had been
 * written, and a read-only folder was retried 25 times a second. A name that already exists gets a suffix instead of being overwritten.
 */
class SessionRecorder(
    private val dir: File,
    keep: Int = 10,
    private val flushEvery: Int = 20,
    private val writerFor: (File) -> Writer = { it.bufferedWriter() },
) {
    private val keep = keep.coerceAtLeast(1)
    private var out: Writer? = null
    private var pending = 0
    private var lastTs = Long.MIN_VALUE
    private var failed = false

    val recording: Boolean get() = out != null

    /** [name] is supplied by the caller (it owns the clock), e.g. "session-20261209-1830.csv". */
    fun accept(s: VehicleSample, name: () -> String) {
        if (failed || s.tsMs == lastTs) return          // a broken store waits for stop(); same tsMs = the UI-rate re-emission of a poll cycle
        lastTs = s.tsMs
        val w = out ?: open(name()) ?: run { failed = true; return }
        try {
            w.write(SessionCsv.line(s)); w.write("\n")
            if (++pending >= flushEvery) { w.flush(); pending = 0 }
        } catch (_: IOException) { close(); failed = true }      // storage full or removed: stop quietly, the drive goes on
    }

    fun stop() { close(); failed = false; lastTs = Long.MIN_VALUE }

    private fun close() {
        try { out?.close() } catch (_: IOException) { }
        out = null; pending = 0
    }

    fun files(): List<File> = dir.listFiles { f -> f.isFile && f.name.endsWith(".csv") }?.sortedByDescending { it.name }.orEmpty()

    private fun open(name: String): Writer? = try {
        dir.mkdirs()
        files().drop(keep - 1).forEach { it.delete() }   // room for the new one
        writerFor(fresh(name)).also { it.write(SessionCsv.HEADER); it.write("\n"); out = it }
    } catch (_: IOException) { null }

    /** [name], or name_1.csv, name_2.csv... when it exists ('_' sorts after '.', so the newer file still sorts first). */
    private fun fresh(name: String): File {
        var f = File(dir, name)
        var k = 1
        while (f.exists()) f = File(dir, name.removeSuffix(".csv") + "_" + k++ + ".csv")
        return f
    }

    companion object { const val DIR = "sessions" }
}
