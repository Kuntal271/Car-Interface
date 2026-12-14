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
 *
 * Order and retention never trust the wall clock: a head unit boots before NTP and reads 1970, so a file named after the clock sorted
 * as the oldest and was the first one deleted (and a later NTP jump made real sessions look older than 1970 ones). Every file name
 * starts with a sequence number ("000042-session-....csv", one more than the highest in the folder), [files] sort by it, and the
 * newest [keep] by sequence are kept. Files without the prefix (recorded before it existed) count as older than any numbered one.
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

    /** Newest first, by sequence number (then by name, for files from before the numbering). */
    fun files(): List<File> = dir.listFiles { f -> f.isFile && f.name.endsWith(".csv") }
        ?.sortedWith(compareByDescending<File> { seqOf(it.name) }.thenByDescending { it.name }).orEmpty()

    private fun open(name: String): Writer? = try {
        dir.mkdirs()
        val existing = files()
        existing.drop(keep - 1).forEach { it.delete() }   // room for the new one: the oldest by sequence, whatever their dates say
        val seq = (existing.maxOfOrNull { seqOf(it.name) } ?: 0L) + 1
        val w = writerFor(fresh(String.format(java.util.Locale.ROOT, SEQ_FORMAT, seq) + "-" + name))
        try { w.write(SessionCsv.HEADER); w.write("\n") } catch (e: IOException) {
            try { w.close() } catch (_: IOException) { }      // the header did not fit: close the file, or its handle stays open for good
            throw e
        }
        w.also { out = it }
    } catch (_: IOException) { null }

    /** [name], or name_1.csv, name_2.csv... when it exists ('_' sorts after '.', so the newer file still sorts first). */
    private fun fresh(name: String): File {
        var f = File(dir, name)
        var k = 1
        while (f.exists()) f = File(dir, name.removeSuffix(".csv") + "_" + k++ + ".csv")
        return f
    }

    companion object {
        const val DIR = "sessions"
        private const val SEQ_FORMAT = "%06d"
        private val SEQ = Regex("^(\\d{1,18})-")
        /** Wall clocks before this are a unit that has not synced its time yet (2020-01-01T00:00Z). */
        const val CLOCK_SANE_MS = 1_577_836_800_000L

        /** The sequence number a file name starts with; 0 for a name without one (older than every numbered file). */
        fun seqOf(name: String): Long = SEQ.find(name)?.groupValues?.get(1)?.toLongOrNull() ?: 0L

        /** "session-20261209-183000.csv" from [wallMs] in [zone]; "session-noclock.csv" while the clock still reads 1970-ish. */
        fun nameFor(wallMs: Long, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): String =
            if (wallMs < CLOCK_SANE_MS) "session-noclock.csv"
            else "session-" + STAMP.format(java.time.Instant.ofEpochMilli(wallMs).atZone(zone)) + ".csv"

        private val STAMP = java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")
    }
}
