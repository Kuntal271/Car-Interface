package dev.kuntal.cockpit.data

import java.security.MessageDigest

/**
 * "Take everything with you to the car" (backlog 13): one plain-text file that holds the settings, places, notes, Meg's navigations,
 * fuel, service and real trips, saved on one install (the S24's demo or Lite) and brought into another (the head unit). Plain text on
 * purpose: the driver can open it and see what it holds, places and notes included. Each store keeps its own line format inside its
 * section. A checksum at the end catches a file that was cut short; a foreign or newer file is refused before anything changes.
 */
object CopyFormat {
    const val MAGIC = "cockpit-copy"
    const val VERSION = 1
    const val MAX_BYTES = 50L * 1024 * 1024
    private const val SECTION = "== "
    private const val END = "== end "
    private const val ESC = '\\'

    /** Why a file was not taken. Nothing in the app changes for any of these. */
    enum class Why { TooBig, Foreign, Newer, Cut }

    sealed interface Read {
        data class Ok(val from: String, val sections: Map<String, List<String>>) : Read
        data class Bad(val why: Why) : Read
    }

    /** The file for [sections] (name to lines), saved by [from] (the app's package and version, for the reader's information). */
    fun write(from: String, sections: Map<String, List<String>>): String {
        val body = buildString {
            append(MAGIC).append(' ').append(VERSION).append('\n')
            append("from ").append(oneLine(from)).append('\n')
            for ((name, lines) in sections) {
                append(SECTION).append(oneLine(name)).append('\n')
                for (l in lines) append(escape(l)).append('\n')
            }
        }
        return body + END + sha(body) + "\n"
    }

    /** Reads a whole file ([size] in bytes, known before reading so a huge one is never loaded). */
    fun read(size: Long, text: () -> String): Read {
        if (size > MAX_BYTES) return Read.Bad(Why.TooBig)
        val all = text()
        val endAt = all.lastIndexOf("\n$END")
        val body = if (endAt < 0) null else all.substring(0, endAt + 1)
        val why = refused(all, body, endAt)
        return if (why != null || body == null) Read.Bad(why ?: Why.Cut) else parse(body.split('\n'))
    }

    /** Why [all] is not taken, or null: not ours, from a newer version, or cut (no end line, or a checksum that does not match). */
    private fun refused(all: String, body: String?, endAt: Int): Why? {
        val head = all.substringBefore('\n').split(' ')
        val version = head.getOrNull(1)?.toIntOrNull()
        return when {
            head.size != 2 || head[0] != MAGIC || version == null -> Why.Foreign
            version > VERSION -> Why.Newer
            body == null || all.substring(endAt + 1 + END.length).trim() != sha(body) -> Why.Cut
            else -> null
        }
    }

    private fun parse(lines: List<String>): Read {
        val from = lines.getOrNull(1)?.removePrefix("from ").orEmpty()
        val sections = LinkedHashMap<String, MutableList<String>>()
        var current: String? = null
        for (l in lines.drop(2)) {
            when {
                l.startsWith(SECTION) -> current = l.removePrefix(SECTION).also { sections.getOrPut(it) { mutableListOf() } }
                current == null -> Unit
                else -> sections.getValue(current).add(unescape(l))
            }
        }
        // the body ends with a newline: the split leaves one empty line at the end of the last section
        sections.values.lastOrNull()?.let { if (it.lastOrNull() == "") it.removeAt(it.lastIndex) }
        return Read.Ok(from, sections)
    }

    private fun escape(l: String) = if (l.startsWith("==") || l.startsWith(ESC)) "$ESC$l" else l
    private fun unescape(l: String) = if (l.startsWith(ESC)) l.substring(1) else l
    private fun oneLine(s: String) = s.replace('\n', ' ').replace('\r', ' ')

    private fun sha(s: String): String =
        MessageDigest.getInstance("SHA-256").digest(s.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
}

/**
 * What a copy adds to the app it is brought into: nothing twice, nothing from a demo, the newer service record of each item. A copy
 * brought into an empty app gives the same data; brought in twice it adds nothing the second time.
 */
object CopyMerge {
    /**
     * The copy's trips this app has not got, newest first, at most the room left in a history of [cap]: the app's own trips are never
     * pushed out by a copy, and what is said to be added is what stays (a full history takes none).
     */
    fun trips(have: List<TripRecord>, incoming: List<TripRecord>, cap: Int = Int.MAX_VALUE): List<TripRecord> {
        val ids = have.mapTo(HashSet()) { it.id }
        return incoming.filter { !it.demo && it.id !in ids }.distinctBy { it.id }.sortedByDescending { it.startMs }.take(room(have.size, cap))
    }

    /** The same for fill-ups, in a log of [cap]. */
    fun fuel(have: List<FuelFill>, incoming: List<FuelFill>, cap: Int = Int.MAX_VALUE): List<FuelFill> {
        val ids = have.mapTo(HashSet()) { it.id }
        return incoming.filter { !it.demo && it.id !in ids }.distinctBy { it.id }.sortedByDescending { it.atMs }.take(room(have.size, cap))
    }

    private fun room(have: Int, cap: Int) = (cap - have).coerceAtLeast(0)

    /** The records to put: an item this app has not got, or one done later than the record it has. */
    fun service(have: List<ServiceRecord>, incoming: List<ServiceRecord>): List<ServiceRecord> {
        val mine = have.associateBy { it.item }
        return incoming.filter { !it.demo }.groupBy { it.item }.map { (_, rs) -> rs.maxBy { it.doneMs } }
            .filter { r -> mine[r.item]?.let { r.doneMs > it.doneMs } ?: true }
    }

    /** Notes (text and time) that are not here already: the same words at the same minute are the same note. */
    fun notes(have: List<Pair<String, Long>>, incoming: List<Pair<String, Long>>): List<Pair<String, Long>> {
        fun key(n: Pair<String, Long>) = n.first.trim().lowercase() to n.second / MINUTE_MS
        val keys = have.mapTo(HashSet(), ::key)
        return incoming.filter { key(it) !in keys }.distinctBy(::key)
    }

    fun navs(have: List<NavStart>, incoming: List<NavStart>): List<NavStart> {
        val keys = have.mapTo(HashSet()) { it.atMs to it.destination }
        return incoming.filter { (it.atMs to it.destination) !in keys }.distinctBy { it.atMs to it.destination }
    }

    /** Recent places: this app's first, then the copy's it has not got, at most [cap]. */
    fun recents(have: List<String>, incoming: List<String>, cap: Int): List<String> = (have + incoming).distinct().take(cap)

    /**
     * The settings after a copy: the copy's, except what belongs to this install and never travels, in either direction: where its
     * readings come from (simulator, demo data or the car's adapter, and its address), the recording switch, whether it reads the car
     * at all ([Settings.carData]) and whether its first-run blocked list was made. A copy from the phone's demo or Lite must never put
     * the head unit on the simulator. The blocked apps of screen control are joined, never replaced: an app either side kept Meg out
     * of stays out, and ears kept on the phone stay there.
     */
    fun settings(mine: Settings, incoming: Map<String, String>): Settings {
        val own = mine.toMap()
        // a copy from before the ears were a choice says "Phone" for everyone: it must not change what is chosen here. "Best" is what every
        // install starts with, so in a copy it is nobody's choice: it never puts the ears of a driver who chose the phone's online.
        val old = (incoming["schema"]?.trim()?.toIntOrNull() ?: 0) < Settings.HEARING_CHOSEN
        val keepsEars = old || mine.hearing == Hearing.Phone
        val taken = incoming - KEPT_KEYS - "schema" - (if (keepsEars) setOf("hearing") else emptySet())
        val merged = Settings.fromMap(own + taken, mine.carData)
        return merged.copy(carData = mine.carData, screenBlocked = mine.screenBlocked + merged.screenBlocked).sanitized()
    }

    /** The stored settings that stay with this install: its source, demo data, the adapter, recording, the first-run seed. */
    val KEPT_KEYS = setOf("source", "lastObd", "tcpHost", "tcpPort", "bt", "btName", "record", "demoData", "screenSeeded")

    private const val MINUTE_MS = 60_000L
}

/** What a copy holds, for "84 trips, 12 fill-ups, 6 notes" before it is brought in. */
data class CopyCounts(val trips: Int, val fills: Int, val service: Int, val notes: Int, val navs: Int, val places: Int) {
    fun said(): String = listOf(trips to "trip", fills to "fill-up", service to "service record", notes to "note", navs to "navigation",
        places to "place").filter { it.first > 0 }.joinToString(", ") { (n, w) -> "$n $w" + if (n == 1) "" else "s" }
        .ifEmpty { "nothing but the settings" }
}
