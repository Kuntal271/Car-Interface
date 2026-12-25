package dev.kuntal.cockpit.voice.android

import android.content.Context
import android.os.Handler
import android.os.SystemClock
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.Reminder
import dev.kuntal.cockpit.voice.core.ReminderPlan
import dev.kuntal.cockpit.voice.core.ReminderReplies
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.util.TimeZone
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Future
import kotlin.math.abs

/**
 * The driver's timed reminders, kept in a file so they outlive a restart and the process (backlog item 9). Times are wall-clock
 * milliseconds: a change of time zone moves nothing ("at 6" was worked out when it was set). One counted from the moment it was set
 * ("in 20 minutes") is also kept by the time since boot, which a clock set right meanwhile does not move ([followClock]). Any thread;
 * [flow] is what the notes page shows.
 */
class ReminderBook private constructor(private val file: File) {
    private val lock = Any()
    private val state = MutableStateFlow(runCatching { file.readLines() }.getOrDefault(emptyList()).mapNotNull(::reminder))
    val flow: StateFlow<List<Reminder>> = state
    /** When the counted ones are due since boot, by id. In memory only: after a restart of the unit it would mean nothing. */
    private val counted = ConcurrentHashMap<Long, Long>()

    fun all(): List<Reminder> = state.value

    /** False when it could not be written: she then says nothing is set. Waits for the disk: off the main thread. */
    fun add(atMs: Long, text: String?, lang: Lang): Boolean {
        val now = System.currentTimeMillis()
        var id = now
        val write = change { l ->
            id = maxOf(now, (l.maxOfOrNull { it.id } ?: 0L) + 1)
            l + Reminder(id, atMs, text, now, lang = lang)
        }
        // "at 6" is on the full minute; one counted from now carries the seconds of the moment it was asked for
        if (atMs > now && atMs % ReminderPlan.MINUTE_MS != 0L) counted[id] = SystemClock.elapsedRealtime() + atMs - now
        return kept(write) { l -> l.filter { it.id != id } }
    }

    /**
     * False when it could not be written: the reminders stay, and she says they could not be cancelled. Waits for the disk, off the main
     * thread; not with [wait] false (a tap on the notes page): true at once, and they come back in the list should the write fail.
     */
    fun remove(ids: Collection<Long>, wait: Boolean = true): Boolean {
        var gone = emptyList<Reminder>()
        val write = change { l -> l.partition { it.id in ids }.let { (off, left) -> gone = off; left } }
        val undo = { l: List<Reminder> -> (l + gone).distinctBy { it.id }.sortedBy { it.id } }
        if (wait) return kept(write, undo)
        WRITER.execute { kept(write, undo) }                         // after that write: one writer, in order
        return true
    }

    /** [missed]: too late to say, found so at [nowMs]. */
    fun mark(id: Long, saidMs: Long? = null, missed: Boolean = false, nowMs: Long = System.currentTimeMillis()) {
        change { l ->
            l.map { r ->
                if (r.id != id) r
                else r.copy(saidMs = saidMs ?: r.saidMs, missed = missed || r.missed, missedMs = if (missed) nowMs else r.missedMs)
            }
        }
    }

    /** It was cut off before its end: still to be said. */
    fun unsay(id: Long) { change { l -> l.map { if (it.id == id) it.copy(saidMs = null) else it } } }

    /**
     * Said or missed ones older than a day go; the list stays short. A missed one's day is counted from when it was found missed: with
     * the clock set right by days it was gone in the same look, and the list never showed it.
     */
    fun tidy(nowMs: Long) { change { l -> l.filter { (it.saidMs == null && !it.missed) || nowMs - (it.missedMs ?: it.atMs) < DAY_MS } } }

    /** The clock now ([nowMs]) and the time since boot ([upMs]): the counted ones move with a clock that was set meanwhile. */
    fun followClock(nowMs: Long, upMs: Long) {
        if (counted.isEmpty()) return
        counted.keys.retainAll(all().filter { !it.missed }.map { it.id }.toSet())
        change { l ->
            l.map { r ->
                val at = counted[r.id]?.takeIf { r.saidMs == null }?.let { nowMs + it - upMs }
                if (at == null || abs(at - r.atMs) < DRIFT_MS) r else r.copy(atMs = at)
            }
        }
    }

    /**
     * Only when the list changed, through a temporary file and a rename (TextFiles), off the main thread (qa-drive 37): a look every
     * 15 s writes nothing, and an engine cut in a write leaves the old file or the new one. The result is false when it was not written.
     * Never waits for the disk itself: the look on the main thread takes the same [lock].
     */
    private fun change(f: (List<Reminder>) -> List<Reminder>): Future<Boolean> = synchronized(lock) {
        val next = f(state.value)
        if (next == state.value) return@synchronized CompletableFuture.completedFuture(true)
        val dir = file.parentFile
        if (dir != null && !dir.isDirectory && !dir.mkdirs()) return@synchronized CompletableFuture.completedFuture(false)
        state.value = next
        val text = next.joinToString("\n", transform = ::line)
        WRITER.submit<Boolean> { dev.kuntal.cockpit.data.TextFiles.write(file, text) }
    }

    /**
     * The driver's own change (set, cancel) is on disk before she says so, and undone when it could not be: the list must not hold a
     * reminder she said she did not set. Only this change is undone: the looks may have marked others meanwhile.
     */
    private fun kept(write: Future<Boolean>, undo: (List<Reminder>) -> List<Reminder>): Boolean =
        runCatching { write.get() }.getOrDefault(false).also { if (!it) change(undo) }

    companion object {
        const val DAY_MS = 24 * 3_600_000L
        /** The clock and the time since boot run apart by less than this unless the clock was set. */
        private const val DRIFT_MS = 2 * 60_000L
        /** One writer, in order: the file always ends as the last list. */
        internal val WRITER: ExecutorService = Executors.newSingleThreadExecutor { r -> Thread(r, "reminders").apply { isDaemon = true } }
        @Volatile private var one: ReminderBook? = null
        /** The book of this app's files (a test's own app has its own files: it gets its own book). */
        fun get(ctx: Context): ReminderBook {
            val f = File(ctx.applicationContext.filesDir, "reminders.tsv")
            return one?.takeIf { it.file == f } ?: synchronized(this) { one?.takeIf { it.file == f } ?: ReminderBook(f).also { one = it } }
        }
        /** Tests only: the next [get] reads the file again. */
        internal fun forget() { one = null }
    }
}

/** A reminder as its line in the file, and back; null for a line that is none. */
private fun line(r: Reminder) = listOf(r.id, r.atMs, r.setMs, r.saidMs ?: "", if (r.missed) 1 else 0, r.lang.name,
    r.text.orEmpty().replace(BREAKS, " "), r.missedMs ?: "").joinToString("\t")

private fun reminder(l: String): Reminder? = runCatching {
    val p = l.split('\t')
    fun at(i: Int) = p.getOrElse(i) { "" }
    Reminder(at(ID).toLong(), at(AT).toLong(), at(TEXT).takeIf { it.isNotEmpty() }, at(SET).toLong(), at(SAID).toLongOrNull(),
        at(MISSED) == "1", runCatching { Lang.valueOf(at(LANG)) }.getOrDefault(Lang.En), at(MISSED_AT).toLongOrNull())
}.getOrNull()

private val BREAKS = Regex("[\\t\\r\\n]")           // each would split the line it is kept in
private const val ID = 0
private const val AT = 1
private const val SET = 2
private const val SAID = 3
private const val MISSED = 4
private const val LANG = 5
private const val TEXT = 6
private const val MISSED_AT = 7

/**
 * Says each reminder when it comes due, through the same path as a car alert: never over a turn or a call (it waits and says it as
 * soon as she is free), late ones with the time they were for, and after [LATE_MS] none at all: the list keeps it as missed. It looks
 * every [TICK_MS] on the main thread while the app runs; with the app closed nothing can sound, so one that came due meanwhile is said
 * at the next start. Started and stopped by [MegController].
 */
class MegReminders(
    private val ctx: Context,
    private val main: Handler,
    private val free: () -> Boolean,
    private val say: (String, Lang) -> Unit,
    private val now: () -> Long = System::currentTimeMillis,
    /** Time since boot: runs on evenly when the clock is set. */
    private val up: () -> Long = SystemClock::elapsedRealtime,
) {
    private var saying: Long? = null
    private val repeated = mutableSetOf<Long>()

    /** A call cut off the reminder being said: it is said once more when she is free, and only once. */
    fun cutOff() {
        val id = saying ?: return
        saying = null
        if (repeated.add(id)) ReminderBook.get(ctx).unsay(id)
    }

    private val tick = object : Runnable {
        override fun run() { look(); main.postDelayed(this, TICK_MS) }
    }

    fun start() { main.removeCallbacks(tick); main.post(tick) }
    fun stop() = main.removeCallbacks(tick)

    /** Says the first reminder due, if she is free; the rest follow on the next looks. */
    fun look() {
        val book = ReminderBook.get(ctx)
        val t = now()
        book.followClock(t, up())
        val due = book.all().filter { it.saidMs == null && !it.missed && it.atMs <= t }.sortedBy { it.atMs }
        due.filter { t - it.atMs > LATE_MS }.forEach { book.mark(it.id, missed = true, nowMs = t) }
        val next = due.firstOrNull { t - it.atMs <= LATE_MS } ?: return book.tidy(t)
        if (!free()) return
        book.mark(next.id, saidMs = t)
        saying = next.id
        say(ReminderReplies(next.lang).due(next, late = t - next.atMs > ON_TIME_MS, TimeZone.getDefault().id), next.lang)
    }

    companion object {
        const val TICK_MS = 15_000L
        /** Said late, with its time, after this long. */
        const val ON_TIME_MS = 2 * 60_000L
        /** Not said at all after this long (backlog 9: 12 h); kept in the list as missed. */
        const val LATE_MS = 12 * 3_600_000L
    }
}
