package dev.kuntal.cockpit.data

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.ExecutorService
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/*
 * The small line-per-record files (trips, fuel, service). A disk that is full, read-only or has a directory where the file should be
 * must never crash the app: an add() ran the write inline in tests and on the caller's executor in the app, and an IOException there
 * killed the "trips-io" thread or the caller. Reads that fail give nothing; writes that fail keep the change in memory for this run.
 */
internal object TextFiles {
    /** The file's lines without a byte-order mark (an editor's "UTF-8 with BOM" hid the first record), or empty when unreadable. */
    fun lines(file: File): List<String> = try {
        if (file.isFile) file.readText().removePrefix(BOM).lines() else emptyList()
    } catch (_: IOException) {
        emptyList()
    }

    /** Writes through a temporary file and a rename, so a power cut leaves the old file or the new one. False when it failed. */
    fun write(file: File, text: String): Boolean {
        val tmp = File(file.path + ".tmp")
        return try {
            file.parentFile?.mkdirs()
            // synced before the rename: without it a power cut soon after can leave the renamed file empty on some file systems
            FileOutputStream(tmp).use { it.write(text.toByteArray()); it.fd.sync() }
            if (!tmp.renameTo(file)) { file.writeText(text); tmp.delete() }
            true
        } catch (_: IOException) {
            tmp.delete()                // a failed write (a directory where the file should be, say) left a stray .tmp next to it
            false
        }
    }

    /** Waits, at most [ms], until everything handed to [writer] so far has been written; false when it was not. Never on the main thread. */
    fun settled(writer: ExecutorService, ms: Long): Boolean = try {
        writer.submit {}.get(ms, TimeUnit.MILLISECONDS)
        true
    } catch (_: TimeoutException) {
        false
    } catch (_: RejectedExecutionException) {
        false
    }

    /** Tab-separated cells, each without the spaces and the "\r" a Windows editor or a copy leaves (the last cell's number was lost). */
    fun cells(line: String): List<String> = line.split('\t').map { it.trim() }

    private const val BOM = "\uFEFF"
}
