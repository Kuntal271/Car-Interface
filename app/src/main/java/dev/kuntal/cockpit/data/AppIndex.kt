package dev.kuntal.cockpit.data

import java.text.Collator
import java.text.Normalizer
import java.util.Locale

/** A launchable app, free of Android types so the search and ordering logic is plain JVM-testable. */
data class AppEntry(val label: String, val pkg: String, val activity: String)

object AppIndex {
    // a = A = a-acute for ordering. One per thread: the list is sorted on the IO thread (a fresh read) and on main (search) at once,
    // and a collator is not safe to share.
    private val collators = ThreadLocal.withInitial { Collator.getInstance(Locale.ROOT).apply { strength = Collator.PRIMARY } }
    private val collator: Collator get() = collators.get()
    private val RUNS = Regex("\\d+|\\D+")

    /**
     * Labels in the order a person reads them: runs of digits compare as numbers ("Radio 2" before "Radio 11"; plain text order put
     * "App 11" between "App 109" and "App 110"), the rest through the collator.
     */
    internal fun compareLabels(a: String, b: String): Int {
        val ra = RUNS.findAll(a).map { it.value }.toList(); val rb = RUNS.findAll(b).map { it.value }.toList()
        for (i in 0 until minOf(ra.size, rb.size)) {
            val x = ra[i]; val y = rb[i]
            // a number run before a text run, always: letting the collator place "10" against text that sorts among the digits
            // (Arabic-Indic digits are text here) could make a cycle, and the sort then throws
            val dx = x[0].isAsciiDigit(); val dy = y[0].isAsciiDigit()
            val c = if (dx && dy) compareNumbers(x, y) else if (dx != dy) (if (dx) -1 else 1) else collator.compare(x, y)
            if (c != 0) return c
        }
        return ra.size.compareTo(rb.size)
    }

    /** Two digit runs by value, however long ("007" = "7"; a 40-digit run does not overflow). */
    private fun compareNumbers(x: String, y: String): Int {
        val a = x.trimStart('0'); val b = y.trimStart('0')
        return if (a.length != b.length) a.length.compareTo(b.length) else a.compareTo(b)
    }

    private fun Char.isAsciiDigit() = this in '0'..'9'

    private val order = Comparator<AppEntry> { a, b -> compareLabels(a.label, b.label).takeIf { it != 0 } ?: a.pkg.compareTo(b.pkg) }

    private val MARKS = Regex("\\p{M}+")          // compiled once: it used to be rebuilt for every label on every keystroke

    /** Lower case, accents stripped: "eclair" finds "Éclair". */
    private fun key(s: String) = Normalizer.normalize(s, Normalizer.Form.NFD).replace(MARKS, "").lowercase(Locale.ROOT)

    const val MAX_LABEL = 64
    const val MAX_QUERY = 64

    /** What the grid may show for an app name: no control characters, at most [MAX_LABEL] characters, the package name when nothing is left. */
    fun cleanLabel(raw: String, fallback: String = ""): String =
        raw.filterNot { it.isISOControl() }.trim().take(MAX_LABEL).ifBlank { fallback.take(MAX_LABEL) }

    fun clampQuery(q: String): String = q.take(MAX_QUERY)

    /**
     * Everything except this launcher, once each, sorted by label (case-insensitive), then package. A package manager can list the
     * same activity twice (a work profile, an app updating mid-query); the grid keys its tiles by package and activity and a
     * duplicate key crashes it.
     */
    fun visible(apps: List<AppEntry>, own: String): List<AppEntry> =
        apps.filter { it.pkg != own }.distinctBy { it.pkg to it.activity }.sortedWith(order)

    /**
     * An app list prepared for searching: sorted once, search keys computed once. Build it when the list changes (remember(apps)),
     * then call [filter] per keystroke, which is a plain substring scan over precomputed strings (no collator, no Normalizer).
     */
    class Search(apps: List<AppEntry>) {
        private val sorted = apps.distinctBy { it.pkg to it.activity }.sortedWith(order)      // the grid's keys must be unique
        private val keys = sorted.map { key(it.label) }

        /** Case-insensitive substring search. Labels that start with the query come first, then the rest; each group alphabetical. */
        fun filter(query: String): List<AppEntry> {
            val q = key(clampQuery(query).trim())
            if (q.isEmpty()) return sorted
            val starts = ArrayList<AppEntry>(); val inside = ArrayList<AppEntry>()
            for (i in sorted.indices) {
                val at = keys[i].indexOf(q)
                if (at == 0) starts += sorted[i] else if (at > 0) inside += sorted[i]
            }
            return starts + inside
        }
    }

    /** One-shot form of [Search]; prefer [Search] when the same list is searched repeatedly. */
    fun filter(apps: List<AppEntry>, query: String): List<AppEntry> = Search(apps).filter(query)

    /**
     * The app a spoken [name] means ("maps", "youtube music"): the label that equals it, else the first one that starts with it, else
     * the first that contains it. Null when nothing matches or the name is blank.
     */
    fun best(apps: List<AppEntry>, name: String): AppEntry? {
        val q = key(clampQuery(name).trim())
        if (q.isEmpty()) return null
        return apps.firstOrNull { key(it.label) == q } ?: Search(apps).filter(name).firstOrNull()
    }
}

object RecentApps {
    const val MAX = 6
    fun touch(list: List<String>, pkg: String): List<String> = (listOf(pkg) + list.filterNot { it == pkg }).take(MAX)
    fun serialise(list: List<String>): String = list.joinToString(",")
    fun parse(raw: String): List<String> = raw.split(',').map { it.trim() }.filter { it.isNotEmpty() }.take(MAX)
}
