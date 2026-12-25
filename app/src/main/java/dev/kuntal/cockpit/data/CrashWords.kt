package dev.kuntal.cockpit.data

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * The last crash in plain words for Settings > About (night round S45, S58): when it was and what broke, from the record the app
 * keeps on the unit (MainActivity's CrashRecord: "build ...", "time <ms>", "thread ...", then the trace). Nothing is ever sent.
 */
object CrashWords {
    private val DAY = DateTimeFormatter.ofPattern("EEE d MMM, HH:mm", Locale.UK)

    /** "Thu 24 Dec, 21:05: IllegalStateException", or null for a record that says nothing readable. */
    fun headline(record: String, zone: ZoneId): String? {
        val lines = record.lines()
        val at = lines.firstOrNull { it.startsWith("time ") }?.removePrefix("time ")?.trim()?.toLongOrNull() ?: return null
        val what = lines.dropWhile { !it.startsWith("thread ") }.drop(1).firstOrNull { it.isNotBlank() }?.trim() ?: return null
        val name = what.substringBefore(':').substringAfterLast('.').take(MAX_NAME)
        return DAY.format(Instant.ofEpochMilli(at).atZone(zone)) + ": " + name
    }

    private const val MAX_NAME = 48
}
