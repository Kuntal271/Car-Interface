package dev.kuntal.cockpit.data

import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.ServiceItems
import dev.kuntal.cockpit.voice.core.ServiceLine
import java.time.ZonedDateTime
import java.util.Locale

/**
 * "One good start" (third round): on the first drive of the day Meg says one warm sentence, with at most one useful thing Cockpit
 * already knows. Pure: the clock, the facts and the lines said lately come in. The Android side only decides when (GoodStartWatch).
 */
object GoodStart {
    /** Said within this long of the start, or dropped (never queued for later). */
    const val WINDOW_MS = 60_000L
    /** No line twice within this many days. */
    const val FRESH_DAYS = 7

    /** What Cockpit knows that may be worth one clause. Only Home and Work are named: no other place or person goes into her words. */
    data class Facts(
        /** A service item or paper due this week, by its name ("Insurance", "Oil change"); null when none, or the start-up reminder says it. */
        val dueThisWeek: String? = null,
        /** The fuel level when it is low; null otherwise. */
        val fuelLowPct: Int? = null,
        /** Rain on the usual route, known only with the weather already on; false otherwise. */
        val rainOnRoute: Boolean = false,
        /** The usual trip about now, if it is to Home or Work; null otherwise. */
        val usualTrip: Trip? = null,
        /** No trip driven yet: nobody is welcomed "back" to a car they have never driven with Cockpit. */
        val firstEver: Boolean = false,
    )

    /** A learned trip to [to], usually started at [usualMin] minutes after midnight. */
    data class Trip(val to: SavedKind, val usualMin: Int)

    /** What may stop her: any of these and nothing is said now. */
    data class Moment(
        val enabled: Boolean, val firstToday: Boolean, val msSinceStart: Long, val megFree: Boolean, val music: Boolean,
        val guiding: Boolean, val reversing: Boolean, val kmh: Double = 0.0,
    )

    /** Whether she may greet now (the first drive of the day, within the minute, nothing else going on). */
    fun mayGreet(m: Moment): Boolean = m.enabled && m.firstToday && m.msSinceStart in 0..WINDOW_MS && m.megFree &&
        !m.music && !m.guiding && !m.reversing && m.kmh < SLOW_KMH

    /** A hello belongs to pulling out, not to the highway, where a warning may be next. */
    const val SLOW_KMH = 40.0

    /** Whether the minute is gone: then the greeting is dropped for today. */
    fun tooLate(msSinceStart: Long): Boolean = msSinceStart > WINDOW_MS

    /** One said line: its words, and its id (kept to not say it again within [FRESH_DAYS]). */
    data class Said(val text: String, val id: String)

    /**
     * The greeting for [now] in [lang] (Hinglish for anything but English), with the first fact that applies, in this order: something
     * due this week, low fuel, rain on the usual route, the usual trip. [recent] are the line ids said in the last [FRESH_DAYS] days
     * (a line for any time of day keeps one id across the day, so a morning line is not said again that evening or that week).
     */
    fun line(now: ZonedDateTime, lang: Lang, facts: Facts, recent: Set<String>): Said {
        val en = lang == Lang.En
        val prefix = if (en) "en" else "hi"
        val band = band(now.hour)
        val any = if (en) EN_ANY else HI_ANY
        val pool = any.indices.map { "$prefix-any-$it" to any[it] } +
            (if (en) EN_BAND else HI_BAND).getValue(band).let { b -> b.indices.map { "$prefix-$band-$it" to b[it] } }
        val start = Math.floorMod(now.toLocalDate().toEpochDay(), pool.size.toLong()).toInt()
        val order = pool.indices.map { pool[(start + it) % pool.size] }.filterNot { facts.firstEver && AGAIN.containsMatchIn(it.second) }
        // everything said this week: the line said longest ago is not known here, so the day's own turn comes round again
        val (id, greeting) = order.firstOrNull { it.first !in recent } ?: order.first()
        return Said(listOfNotNull(greeting, fact(facts, en)).joinToString(" "), id)
    }

    /** The first fact that applies, as one short sentence; null when none. */
    fun fact(f: Facts, en: Boolean): String? = when {
        f.dueThisWeek != null -> if (en) "${f.dueThisWeek} is due this week." else "${f.dueThisWeek} is hafte due hai."
        f.fuelLowPct != null -> if (en) "Fuel is at ${f.fuelLowPct} percent, so plan a top-up." else "Fuel ${f.fuelLowPct} percent hai, top-up kar lena."
        f.rainOnRoute -> if (en) "Rain is likely on your usual route." else "Usual raaste pe baarish ho sakti hai."
        f.usualTrip != null -> place(f.usualTrip, en)
        else -> null
    }

    private fun place(t: Trip, en: Boolean): String {
        val at = String.format(Locale.US, "%d:%02d", (t.usualMin / MIN_PER_HOUR) % HOURS, t.usualMin % MIN_PER_HOUR)
        return when (t.to) {
            SavedKind.Home -> if (en) "You usually head home around $at." else "Aap aksar $at baje ghar nikalte hain."
            SavedKind.Work -> if (en) "You usually leave for work around $at." else "Aap aksar $at baje office nikalte hain."
        }
    }

    /** The ids said in the last [FRESH_DAYS] days, from the kept history ("id@epochDay" lines), on [today]. */
    fun recent(history: List<String>, today: Long): Set<String> = kept(history, today).map { it.substringBefore('@') }.toSet()

    /** The history with [id] said on [today] added, and anything older than [FRESH_DAYS] days dropped. */
    fun said(history: List<String>, id: String, today: Long): List<String> = kept(history, today) + "$id@$today"

    private fun kept(history: List<String>, today: Long) = history.filter { h ->
        h.substringAfter('@', "").toLongOrNull()?.let { today - it in 0 until FRESH_DAYS } == true
    }

    private const val MIN_PER_HOUR = 60
    private const val HOURS = 24

    /** 0 morning (5-11), 1 afternoon (12-16), 2 evening (17-21), 3 night. */
    fun band(hour: Int): Int = when (hour) { in MORNING -> 0; in AFTERNOON -> 1; in EVENING -> 2; else -> NIGHT }
    private const val NIGHT = 3
    private val MORNING = 5..11
    private val AFTERNOON = 12..16
    private val EVENING = 17..21

    private val AGAIN = Regex("\\b(?:back|again|phir)\\b", RegexOption.IGNORE_CASE)

    private val EN_ANY = listOf(
        "Good to see you.", "Hello again, ready when you are.", "Nice to have you back.", "All set, let's go.",
        "Welcome back, the car's ready.", "Hi there, I'm here if you need me.", "Here we go again, nice and easy.",
        "Glad you're here. Drive safe.",
    )
    private val EN_BAND = mapOf(
        0 to listOf("Good morning!", "Morning! Hope you slept well."),
        1 to listOf("Good afternoon!", "Afternoon! Hope the day's going well."),
        2 to listOf("Good evening!", "Evening! Nearly done for the day?"),
        3 to listOf("Late one tonight. Take it easy.", "Hello, night owl. Drive gently."),
    )
    private val HI_ANY = listOf(
        "Aapko dekh ke achha laga.", "Phir se hello, jab aap ready hon.", "Welcome back, gaadi taiyaar hai.", "Chaliye, sab set hai.",
        "Aa gaye aap, chalte hain.", "Main yahin hoon, zaroorat ho toh boliye.", "Aaram se chaliye, koi jaldi nahi.",
        "Achha laga aap aaye. Safe drive.",
    )
    private val HI_BAND = mapOf(
        0 to listOf("Good morning!", "Subah ki shuruaat achhi ho!"),
        1 to listOf("Good afternoon!", "Din achha chal raha hai na?"),
        2 to listOf("Good evening!", "Shaam ho gayi, din khatam hone wala hai?"),
        3 to listOf("Raat ho gayi hai, dhyaan se chaliye.", "Itni raat ko? Aaram se chaliye."),
    )

    /** Every line, for the tests (at least 12 a language). */
    internal fun lines(en: Boolean): List<String> = if (en) EN_ANY + EN_BAND.values.flatten() else HI_ANY + HI_BAND.values.flatten()
}

/** What Cockpit already knows, made fit for [GoodStart.Facts]: nothing here is a guess, and no place but Home and Work is named. */
object StartFacts {
    /** The usual trip for a routine's destination words, only when they mean Home or Work (no other place is ever named). */
    fun trip(destination: String, usualMin: Int): GoodStart.Trip? = SavedWords.of(destination)?.let { GoodStart.Trip(it, usualMin) }

    /** The first item due in the next [GoodStart.FRESH_DAYS] days by date (papers or a service), by name; not one already overdue or unknown. */
    fun dueThisWeek(lines: List<ServiceLine>): String? =
        lines.filter { it.daysLeft != null && it.daysLeft in 0 until GoodStart.FRESH_DAYS && !it.byAge }.minByOrNull { it.daysLeft ?: 0 }
            ?.let { ServiceItems.name(it.item) }

    /** The fuel level worth a word: a real reading under the low mark ([OverlayRules.FUEL_LOW_PCT]), rounded; null otherwise. */
    fun fuelLow(pct: Double?): Int? =
        pct?.takeIf { it.isFinite() && it >= 0 && it < OverlayRules.FUEL_LOW_PCT }?.let { Math.round(it).toInt() }

    /** The driver's language as she should answer in: Hindi heard is answered in Hinglish (her lines are in Latin script). */
    fun lang(heard: Lang?): Lang = if (heard == null || heard == Lang.En) Lang.En else Lang.Hinglish


}

/**
 * The language the driver last spoke to Meg in, kept for her own first words of the next day (Meg notes it where she reads the
 * driver's words; the Android side keeps it through a restart with [onHeard]).
 */
object DriverLang {
    @Volatile var last: Lang? = null
    @Volatile var onHeard: ((Lang) -> Unit)? = null

    fun heard(lang: Lang) { if (lang != last) { last = lang; onHeard?.invoke(lang) } }
}
