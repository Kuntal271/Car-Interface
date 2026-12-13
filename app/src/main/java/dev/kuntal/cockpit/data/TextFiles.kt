package dev.kuntal.cockpit.data

import java.io.File
import java.io.IOException

/*
 * The small line-per-record files (trips, fuel, service). A disk that is full, read-only or has a directory where the file should be
 * must never crash the app: an add() ran the write inline in tests and on the caller's executor in the app, and an IOException there
 * killed the "trips-io" thread or the caller. Reads that fail give nothing; writes that fail keep the change in memory for this run.
 */
internal object TextFiles {
    /** The file's lines without a byte-order mark (an editor's "UTF-8 with BOM" hid the first record), or empty when unreadable. */
    fun lines(file: File): List<String> = try {
        if (file.isFile) file.readLines().let { l -> if (l.isEmpty()) l else listOf(l[0].removePrefix(BOM)) + l.drop(1) } else emptyList()
    } catch (_: IOException) {
        emptyList()
    }

    /** Writes through a temporary file and a rename, so a power cut leaves the old file or the new one. False when it failed. */
    fun write(file: File, text: String): Boolean = try {
        file.parentFile?.mkdirs()
        val tmp = File(file.path + ".tmp")
        tmp.writeText(text)
        if (!tmp.renameTo(file)) { file.writeText(tmp.readText()); tmp.delete() }
        true
    } catch (_: IOException) {
        false
    }

    /** Tab-separated cells, each without the spaces and the "\r" a Windows editor or a copy leaves (the last cell's number was lost). */
    fun cells(line: String): List<String> = line.split('\t').map { it.trim() }

    private const val BOM = "﻿"
}
