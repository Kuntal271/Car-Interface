package dev.kuntal.cockpit.voice.android

import android.content.Context
import android.os.Handler
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.Reminder
import dev.kuntal.cockpit.voice.core.ReminderReplies
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.util.TimeZone

/**
 * The driver's timed reminders, kept in a file so they outlive a restart and the process (backlog item 9). Times are wall-clock
 * milliseconds: a change of time zone moves nothing ("at 6" was worked out when it was set), and a clock that jumps is read again at
 * every look. Any thread; [flow] is what the notes page shows.
 */
class ReminderBook private constructor(private val file: File) {
    private val lock = Any()
    private val state = MutableStateFlow(load())
    val flow: StateFlow<List<Reminder>> = state

    fun all(): List<Reminder> = state.value

    /** False when it could not be written: she then says nothing is set. */
    fun add(atMs: Long, text: String?, lang: Lang): Boolean = change(wait = true) { l ->
        val id = maxOf(System.currentTimeMillis(), (l.maxOfOrNull { it.id } ?: 0L) + 1)
        l + Reminder(id, atMs, text, System.currentTimeMillis(), lang = lang)
    }

    /** False when it could not be written: the reminders stay, and she says they could not be cancelled. */
    fun remove(ids: Collection<Long>): Boolean = change(wait = true) { l -> l.filter { it.id !in ids } }

    fun mark(id: Long, saidMs: Long? = null, missed: Boolean = false) {
        change { l -> l.map { if (it.id == id) it.copy(saidMs = saidMs ?: it.saidMs, missed = missed || it.missed) else it } }
    }

    /** It was cut off before its end: still to be said. */
    fun unsay(id: Long) { change { l -> l.map { if (it.id == id) it.copy(saidMs = null) else it } } }

    /** Said or missed ones older than a day go; the list stays short. */
    fun tidy(nowMs: Long) { change { l -> l.filter { (it.saidMs == null && !it.missed) || nowMs - it.atMs < DAY_MS } } }

    /**
     * Only when the list changed, through a temporary file and a rename (TextFiles), off the main thread (qa-drive 37): a look every
     * 15 s writes nothing, and an engine cut in a write leaves the old file or the new one. False when the folder cannot be written.
     */
    private fun change(wait: Boolean = false, f: (List<Reminder>) -> List<Reminder>): Boolean = synchronized(lock) {
        val next = f(state.value)
        if (next == state.value) return@synchronized true
        val dir = file.parentFile
        if (dir != null && !dir.isDirectory && !dir.mkdirs()) return@synchronized false
        val before = state.value
        state.value = next
        val text = next.joinToString("\n") { line(it) }
        val write = WRITER.submit<Boolean> { dev.kuntal.cockpit.data.TextFiles.write(file, text) }
        // the driver's own change (set, cancel) is on disk before she says so, and undone when it could not be: the list must not hold
        // a reminder she said she did not set. The looks' marks are not waited for.
        (!wait || runCatching { write.get() }.getOrDefault(false)).also { if (!it) state.value = before }
    }

    private fun line(r: Reminder) = listOf(r.id, r.atMs, r.setMs, r.saidMs ?: "", if (r.missed) 1 else 0, r.lang.name,
        r.text.orEmpty().replace(BREAKS, " ")).joinToString("\t")

    private fun load(): List<Reminder> = runCatching { file.readLines() }.getOrDefault(emptyList()).mapNotNull { l ->
        runCatching {
            val p = l.split('\t')
            fun at(i: Int) = p.getOrElse(i) { "" }
            Reminder(at(ID).toLong(), at(AT).toLong(), at(TEXT).takeIf { it.isNotEmpty() }, at(SET).toLong(), at(SAID).toLongOrNull(),
                at(MISSED) == "1", runCatching { Lang.valueOf(at(LANG)) }.getOrDefault(Lang.En))
        }.getOrNull()
    }

    companion object {
        private val BREAKS = Regex("[\\t\\r\\n]")           // each would split the line it is kept in
        private const val ID = 0
        private const val AT = 1
        private const val SET = 2
        private const val SAID = 3
        private const val MISSED = 4
        private const val LANG = 5
        private const val TEXT = 6
        const val DAY_MS = 24 * 3_600_000L
        /** One writer, in order: the file always ends as the last list. */
        private val WRITER = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "reminders").apply { isDaemon = true } }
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
        val due = book.all().filter { it.saidMs == null && !it.missed && it.atMs <= t }.sortedBy { it.atMs }
        due.filter { t - it.atMs > LATE_MS }.forEach { book.mark(it.id, missed = true) }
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
