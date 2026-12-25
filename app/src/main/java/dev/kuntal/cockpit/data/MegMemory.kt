package dev.kuntal.cockpit.data

import dev.kuntal.cockpit.voice.core.Memo
import dev.kuntal.cockpit.voice.core.Memory
import dev.kuntal.cockpit.voice.core.Routine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs

/**
 * Meg's notes on the unit: one tab-separated line per note (id, time, text). A new note replaces older ones on the same subject
 * ([Memory.replaced]); at most [Memory.MAX] are kept, the oldest going first. Damaged lines are skipped.
 */
/** The notes as the Settings page sees them: read and delete. */
interface MemoStore {
    fun all(): List<Memo>
    fun delete(ids: Set<Long>)
    /** Goes up at every change, by voice or by touch: the page showing the notes reads them again. */
    val version: StateFlow<Int> get() = UNCHANGED

    private companion object { val UNCHANGED = MutableStateFlow(0) }
}

/**
 * [writer] runs the file write (synced to disk, so tens of ms on a slow card); the list in memory is the truth and changes at once.
 * The caller on the UI thread passes a background executor; the default writes inline, as tests want.
 */
class FileMemoStore(private val file: File, private val writer: java.util.concurrent.Executor = java.util.concurrent.Executor { it.run() }) : MemoStore {
    private val lock = Any()
    private var cache: List<Memo>? = null
    private val changes = MutableStateFlow(0)
    override val version: StateFlow<Int> = changes

    override fun all(): List<Memo> = synchronized(lock) { cache ?: load().also { cache = it } }

    /** Keeps [text] said at [atMs]; returns the notes it replaced. */
    fun add(text: String, atMs: Long): List<Memo> = synchronized(lock) {
        val clean = oneCell(text)
        if (clean.isEmpty()) return emptyList()
        val old = all()
        val gone = Memory.replaced(old, clean)
        val id = maxOf(atMs, (old.maxOfOrNull { it.id } ?: 0L) + 1)
        save(newestFirst(old - gone.toSet() + Memo(id, atMs, clean)).take(Memory.MAX))
        gone
    }

    override fun delete(ids: Set<Long>) = synchronized(lock) { save(all().filter { it.id !in ids }) }

    /**
     * A copy's notes, in one write; returns how many were taken. This unit's own are never pushed out: only the room left is filled, with
     * the newest, and what came in ranks (by id) before the unit's own, so it is also the first to go later. As when said here, a newer
     * note on a subject takes the older one's place, and an older one than this unit's is left out.
     */
    fun addAll(incoming: List<Memo>): Int = synchronized(lock) {
        val own = all()
        var kept = own
        val taken = mutableListOf<Pair<String, Long>>()
        val others = mutableListOf<Pair<String, Long>>()
        val new = CopyMerge.notes(own.map { it.text to it.atMs }, incoming.map { oneCell(it.text) to it.atMs }.filter { it.first.isNotEmpty() })
        for (n in new.sortedByDescending { it.second }) {
            if (Memory.replaced(own, n.first).any { it.atMs > n.second }) continue
            val gone = Memory.replaced(kept, n.first)
            kept = kept - gone.toSet()
            if (gone.isEmpty()) others += n else taken += n
        }
        taken += others.take((Memory.MAX - kept.size - taken.size).coerceAtLeast(0))
        if (taken.isEmpty()) return 0
        val under = kept.minOfOrNull { it.id } ?: (taken.maxOf { it.second } + 1)
        save(newestFirst(kept + taken.sortedByDescending { it.second }.mapIndexed { i, (text, at) -> Memo(under - 1 - i, at, text) }))
        taken.size
    }

    private fun save(list: List<Memo>) {
        cache = list
        changes.value++                                              // under the lock, as every save is
        val text = list.joinToString("") { "${it.id}\t${it.atMs}\t${it.text}\n" }
        writer.execute { TextFiles.write(file, text) }
    }

    private fun load(): List<Memo> = TextFiles.lines(file).mapNotNull { line ->
        val c = TextFiles.cells(line)
        val id = c.getOrNull(0)?.toLongOrNull()
        val at = c.getOrNull(1)?.toLongOrNull()
        val text = c.getOrNull(2)?.takeIf { it.isNotBlank() }
        if (id == null || at == null || text == null) null else Memo(id, at, text)
    }.let(::newestFirst).take(Memory.MAX)

    /**
     * By id, which only ever grows with each note added, not by the time said: a unit whose clock still read 1970 stamped a new
     * note as the oldest of all, and with the list full it was dropped the moment it was added.
     */
    private fun newestFirst(list: List<Memo>) = list.sortedByDescending { it.id }
}

/**
 * [text] as one cell of a line-per-record file: tabs, line breaks of any kind ("\r" split a record too) and other control characters
 * become spaces, and the ends are trimmed as reading them back does, so what is kept in memory equals what a restart reads.
 */
internal fun oneCell(text: String): String = text.map { if (it.isISOControl()) ' ' else it }.joinToString("").trim()

/** One navigation Meg started: where to (as said and as shown) and when. */
data class NavStart(val atMs: Long, val destination: String, val label: String)

/** The navigations Meg started, newest last, for learning routines. At most [MAX] are kept. */
class FileNavLog(private val file: File, private val writer: java.util.concurrent.Executor = java.util.concurrent.Executor { it.run() }) {
    private val lock = Any()
    private var cache: List<NavStart>? = null

    fun all(): List<NavStart> = synchronized(lock) { cache ?: load().also { cache = it } }

    fun add(n: NavStart) { clean(n)?.let { c -> synchronized(lock) { save((all() + c).takeLast(MAX)) } } }

    /** A copy's navigations in one write, as many of the newest as there is room for beside this unit's own; returns how many. */
    fun addAll(incoming: List<NavStart>): Int = synchronized(lock) {
        val own = all()
        val new = CopyMerge.navs(own, incoming.mapNotNull(::clean), MAX)
        if (new.isNotEmpty()) save((own + new).sortedBy { it.atMs })
        new.size
    }

    /** [n] as the file holds it; null without a destination: reading it back would skip it, so it is not kept now either. */
    private fun clean(n: NavStart): NavStart? =
        oneCell(n.destination).takeIf { it.isNotEmpty() }?.let { dest -> NavStart(n.atMs, dest, oneCell(n.label).ifEmpty { dest }) }

    private fun save(list: List<NavStart>) {
        cache = list
        val text = list.joinToString("") { "${it.atMs}\t${it.destination}\t${it.label}\n" }
        writer.execute { TextFiles.write(file, text) }
    }

    /** Forgets every navigation (Settings > Maps, Recent places): empty at once, the file deleted on [writer]. */
    fun clear() = synchronized(lock) {
        cache = emptyList()
        writer.execute { synchronized(lock) { if (cache.isNullOrEmpty()) runCatching { file.delete() } } }
    }

    private fun load(): List<NavStart> = TextFiles.lines(file).mapNotNull { line ->
        val c = TextFiles.cells(line)
        val at = c.getOrNull(0)?.toLongOrNull()
        val dest = c.getOrNull(1)?.takeIf { it.isNotBlank() }
        if (at == null || dest == null) null else NavStart(at, dest, c.getOrNull(2)?.takeIf { it.isNotBlank() } ?: dest)
    }.takeLast(MAX)

    companion object { const val MAX = 400 }
}

/**
 * Trips the driver makes regularly, learned from the navigations Meg started: the same destination on at least [MIN_DAYS] different
 * days of the same kind (working days, or the weekend) within [LOOKBACK_DAYS], starting within [WINDOW_MIN] of the same time.
 */
object RoutineFinder {
    const val MIN_DAYS = 3
    const val LOOKBACK_DAYS = 42L
    const val WINDOW_MIN = 30

    private const val MS_PER_MIN = 60_000L
    private const val MIN_PER_HOUR = 60
    private const val MIN_PER_DAY = 1_440L
    private const val DAY_STARTS_H = 4L

    /**
     * The routine that fits [nowMs]: its usual start within [WINDOW_MIN] of now, not already driven to today and not in [skip]
     * (offered already today). The one seen on most days wins. Null when none fits.
     */
    fun suggest(log: List<NavStart>, nowMs: Long, zone: ZoneId, skip: Set<String> = emptySet()): Routine? {
        val now = Instant.ofEpochMilli(nowMs).atZone(zone)
        val today = day(nowMs, zone)
        val nowMin = now.hour * MIN_PER_HOUR + now.minute
        val recent = log.filter { it.atMs <= nowMs && it.atMs > nowMs - LOOKBACK_DAYS * MIN_PER_DAY * MS_PER_MIN }
        return recent.groupBy { key(it.destination) }.mapNotNull { (k, starts) ->
            if (k in skip || starts.any { day(it.atMs, zone) == today }) return@mapNotNull null
            val sameKind = starts.filter { weekend(day(it.atMs, zone)) == weekend(today) }
            val near = sameKind.filter { abs(offset(minuteOf(it, zone), nowMin)) <= WINDOW_MIN * 2 }
            val days = near.map { day(it.atMs, zone) }.distinct().size
            if (days < MIN_DAYS) return@mapNotNull null
            val off = near.map { offset(minuteOf(it, zone), nowMin) }.sorted()[near.size / 2]
            if (abs(off) > WINDOW_MIN) return@mapNotNull null
            val usual = Math.floorMod(nowMin + off, MIN_PER_DAY.toInt())
            val newest = starts.maxBy { it.atMs }
            Routine(newest.destination, newest.label, usual, days)
        }.maxByOrNull { it.days }
    }

    /** The same place said slightly differently ("the office", "Office") is one destination. */
    fun key(destination: String) = destination.trim().lowercase().removePrefix("the ").trim()

    /** Minutes from [nowMin] to [min] the short way round the clock: 23:55 is ten minutes before 00:05, not a day after it. */
    private fun offset(min: Int, nowMin: Int): Int =
        Math.floorMod(min - nowMin + MIN_PER_DAY.toInt() / 2, MIN_PER_DAY.toInt()) - MIN_PER_DAY.toInt() / 2

    /**
     * The driver's day, which ends at [DAY_STARTS_H] and not at midnight: the way home at 00:10 belongs to the evening before, so a trip
     * begun or turned down at 23:58 is not offered again at 00:01.
     */
    fun day(atMs: Long, zone: ZoneId): LocalDate = Instant.ofEpochMilli(atMs).atZone(zone).minusHours(DAY_STARTS_H).toLocalDate()

    private fun minuteOf(n: NavStart, zone: ZoneId): Int = Instant.ofEpochMilli(n.atMs).atZone(zone).let { it.hour * MIN_PER_HOUR + it.minute }
    fun weekend(d: LocalDate) = d.dayOfWeek == DayOfWeek.SATURDAY || d.dayOfWeek == DayOfWeek.SUNDAY
}
