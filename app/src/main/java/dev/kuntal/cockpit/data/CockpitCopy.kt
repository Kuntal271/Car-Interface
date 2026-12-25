package dev.kuntal.cockpit.data

import dev.kuntal.cockpit.voice.core.CloudVoices
import java.io.ByteArrayOutputStream
import java.io.InputStream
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
    private const val CHUNK = 64 * 1024
    private val HEAD = "$MAGIC ".toByteArray(Charsets.UTF_8)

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

    /**
     * Reads a file from [input], whose length nobody may know: its first bytes decide whether it is a copy at all (a film tapped by
     * mistake is refused without being loaded), and no more than [max] bytes are ever taken in.
     */
    fun read(input: InputStream, max: Long = MAX_BYTES): Read {
        val chunk = ByteArray(CHUNK)
        val all = ByteArrayOutputStream()
        while (all.size() < HEAD.size) {
            val n = input.read(chunk, 0, HEAD.size - all.size())
            if (n < 0) break
            all.write(chunk, 0, n)
        }
        if (!all.toByteArray().contentEquals(HEAD)) return Read.Bad(Why.Foreign)
        while (all.size() <= max) {
            val n = input.read(chunk)
            if (n < 0) break
            all.write(chunk, 0, n)
        }
        return read(all.size().toLong().takeIf { it <= max } ?: Long.MAX_VALUE) { all.toString("UTF-8") }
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

    /** The navigations this app has not got, newest first, at most the room left in a log of [cap]. */
    fun navs(have: List<NavStart>, incoming: List<NavStart>, cap: Int = Int.MAX_VALUE): List<NavStart> {
        val keys = have.mapTo(HashSet()) { it.atMs to it.destination }
        return incoming.filter { (it.atMs to it.destination) !in keys }.distinctBy { it.atMs to it.destination }
            .sortedByDescending { it.atMs }.take(room(have.size, cap))
    }

    /** Recent places: this app's first, then the copy's it has not got, at most [cap]. */
    fun recents(have: List<String>, incoming: List<String>, cap: Int): List<String> = (have + incoming).distinct().take(cap)

    /**
     * The settings after a copy: the copy's, except what belongs to this install and never travels, in either direction: where its
     * readings come from (simulator, demo data or the car's adapter, and its address), the recording switch, whether it reads the car
     * at all ([Settings.carData]) and whether its first-run blocked list was made. A copy from the phone's demo or Lite must never put
     * the head unit on the simulator. The blocked apps of screen control are joined, never replaced: an app either side kept Meg out
     * of stays out, and ears kept on the phone stay there. What a save wrote only as the default of its time is nobody's choice in a
     * copy either ([nobodysChoice]).
     */
    fun settings(mine: Settings, incoming: Map<String, String>): Settings {
        val own = mine.toMap()
        // a copy from before the ears were a choice says "Phone" for everyone: it must not change what is chosen here. "Best" is what every
        // install starts with, so in a copy it is nobody's choice: it never puts the ears of a driver who chose the phone's online.
        val schema = incoming["schema"]?.trim()?.toIntOrNull() ?: 0
        val keepsEars = schema < Settings.HEARING_CHOSEN || mine.hearing == Hearing.Phone
        val taken = (incoming - KEPT_KEYS - "schema" - nobodysChoice(incoming, schema) - (if (keepsEars) setOf("hearing") else emptySet()))
            .mapValues { (k, v) -> if (k == "homeLinks") ownCalls(mine.home, v) else v }
        val merged = Settings.fromMap(own + taken, mine.carData)
        return merged.copy(carData = mine.carData, screenBlocked = mine.screenBlocked + merged.screenBlocked).sanitized()
    }

    /**
     * The voice and look in a copy of version [schema] that nobody picked: the default of the time, which every save wrote (on this
     * unit's own file [Settings.fromMap] knows them by the version, which a merge has lost), and a voice this build has not got.
     */
    private fun nobodysChoice(copy: Map<String, String>, schema: Int): Set<String> = buildSet {
        val voice = copy["voice"]
        val known = voice == CloudVoices.PHONE || voice?.let(CloudVoices::of) != null
        if (!known || (voice == CloudVoices.OLD_DEFAULT && schema < Settings.VOICE_CHOSEN)) add("voice")
        if (schema < Settings.LOOK_CHOSEN && copy["theme"]?.trim() == ThemeId.Ford.id) add("theme")
    }

    /**
     * The copy's Home shortcuts, but where it has a "Call ..." this unit keeps what it shows there: a contact's id is another person, or
     * nobody, on another unit, and one tap would ring them. (A shortcut then shown twice gets a free default, [HomeLayout.parse].)
     */
    private fun ownCalls(mine: HomeLayout, links: String): String = links.split(',')
        .mapIndexed { i, id -> if (id.trim().startsWith(HomeLayout.CALL)) mine.links.getOrNull(i).orEmpty() else id }.joinToString(",")

    /** The stored settings that stay with this install: its source, demo data, the adapter, recording, the first-run seed. */
    val KEPT_KEYS = setOf("source", "lastObd", "tcpHost", "tcpPort", "bt", "btName", "record", "demoData", "screenSeeded")

    private const val MINUTE_MS = 60_000L
}

/** What a copy holds, for "84 trips, 12 fill-ups, 6 notes" before it is brought in. [onDisk]: once in, all of it is in the files. */
data class CopyCounts(
    val trips: Int, val fills: Int, val service: Int, val notes: Int, val navs: Int, val places: Int, val onDisk: Boolean = true,
) {
    fun said(): String = listOf(trips to "trip", fills to "fill-up", service to "service record", notes to "note", navs to "navigation",
        places to "place").filter { it.first > 0 }.joinToString(", ") { (n, w) -> "$n $w" + if (n == 1) "" else "s" }
        .ifEmpty { "nothing but the settings" }
}
