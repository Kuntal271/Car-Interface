package dev.kuntal.cockpit.voice.core

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/*
 * A service said with its date: "insurance renewed last month", "oil change done in October", "PUC 3 din pehle karwaya". Before,
 * every one was stored as today, so the reminders that followed were wrong by however long ago it really was. Pure: the phrase is
 * read here, the day is worked out against today in [ServiceDateTalk.plan], and the app stores it (MegCar.markServicedOn).
 */

/** When a job was done, as it was said; [ServiceDateTalk.resolve] turns it into a day. */
sealed interface SaidDate {
    data class DaysAgo(val days: Int) : SaidDate
    data class MonthsAgo(val months: Int) : SaidDate
    data class YearsAgo(val years: Int) : SaidDate
    /** "in October", "on 5 October": the latest such day that is not ahead of today; "on 5 March 2024": in the [year] said. */
    data class OnDay(val month: Int, val day: Int?, val year: Int? = null) : SaidDate
    /** A date was said but could not be read ("some time back", "on the twelfth of something"): asked for, never stored as today. */
    data object Unreadable : SaidDate
}

/** [item] was done on [on], not today. */
data class MarkServicedOn(val item: String, val on: SaidDate) : MegCommand

/** Record [item] as done on that day ([LocalDate.toEpochDay]). */
data class MarkServicedAt(val item: String, val epochDay: Long) : Effect

object ServiceDateTalk {
    private const val WEEK = 7
    private const val MAX_BACK_DAYS = 12 * 366         // as far as any item goes back; each has its own limit in [plan]
    private const val MAX_BACK_MONTHS = 144
    private const val MAX_BACK_YEARS = 12
    private const val MONTHS = 12
    private const val MAX_DAY = 31
    private val DATE = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH)

    /** The date in a service sentence ([s] is normalised), or null when none was said ("oil change done" is today). */
    fun said(s: String): SaidDate? {
        val d = LENGTH.replace(s, " ").trim().replace(Regex(" +"), " ")       // "renewed for one year" is how long it runs, not when
        val w = NumberWords.collapse(d.split(' ')).map { ORDINAL.matchEntire(it)?.groupValues?.get(1) ?: it }       // "5th" is 5
        // a year alone ("done in 2024") is no day: she asks, rather than keep today
        return fixed(d) ?: ago(w) ?: onDay(w) ?: if (w.any { it in CUES || year(it) != null }) SaidDate.Unreadable else null
    }

    /** The day [d] means, today being [today]; null when it cannot be (a day of month that does not exist, too far back). */
    fun resolve(d: SaidDate, today: LocalDate): LocalDate? = when (d) {
        is SaidDate.DaysAgo -> today.minusDays(d.days.toLong())
        is SaidDate.MonthsAgo -> today.minusMonths(d.months.toLong())
        is SaidDate.YearsAgo -> today.minusYears(d.years.toLong())
        is SaidDate.OnDay -> if (d.year == null) latest(d.month, d.day ?: 1, today)
            else runCatching { LocalDate.of(d.year, d.month, d.day ?: 1) }.getOrNull()
        SaidDate.Unreadable -> null
    }

    /** Meg's answer: the day she noted and when the next is due, or, when the day cannot be read, a request for it. */
    fun plan(cmd: MarkServicedOn, ctx: PlanContext): Outcome {
        val zone = runCatching { ZoneId.of(ctx.zone) }.getOrDefault(ZoneId.of(ClockReplies.DEFAULT_ZONE))
        val today = Instant.ofEpochMilli(ctx.nowMs()).atZone(zone).toLocalDate()
        val what = ServiceItems.done(cmd.item)
        val day = resolve(cmd.on, today)?.takeIf { !it.isAfter(today) && !it.isBefore(today.minusYears(ServiceItems.earliestYears(cmd.item))) }
            ?: return Outcome.Say(t(ctx.lang,
                "When was the $what? Say it like \"$what done in October\", or set the date on the Service screen.",
                "$what kab hua? Aise boliye: \"$what October mein ho gaya\", ya Service screen pe date set kariye."))
        val next = ServiceItems.everyMonths(cmd.item)?.let { day.plusMonths(it.toLong()) }
        val km = ServiceItems.everyKm(cmd.item)?.let { String.format(Locale.US, "%,d", it) }
        val due = next?.let { n -> t(ctx.lang, " The next one is due by ${DATE.format(n)}", " Agla ${DATE.format(n)} tak") +
            (km?.let { t(ctx.lang, " or after $it km.", " ya $it km baad.") } ?: ".") }.orEmpty()
        return Outcome.Done(listOf(MarkServicedAt(cmd.item, day.toEpochDay())),
            t(ctx.lang, "Noted: $what on ${DATE.format(day)}.", "Note kar liya: $what ${DATE.format(day)} ko.") + due)
    }

    private fun t(lang: Lang, en: String, hi: String) = if (lang == Lang.En) en else hi

    /** The latest [month] / [day] that is not after [today]: "in October" said in December is this October, in May last October. */
    private fun latest(month: Int, day: Int, today: LocalDate): LocalDate? {
        if (month !in 1..MONTHS || day !in 1..MAX_DAY) return null
        for (year in listOf(today.year, today.year - 1)) {
            val d = runCatching { LocalDate.of(year, month, day) }.getOrNull() ?: continue
            if (!d.isAfter(today)) return d
        }
        return null
    }

    private fun fixed(s: String): SaidDate? = FIXED.entries.firstOrNull { (k, _) -> " $s ".contains(" $k ") }?.value

    /** "3 days ago", "teen din pehle", "two weeks back", "a month ago", "last month", "pichhle saal". */
    private fun ago(w: List<String>): SaidDate? =
        w.indices.firstNotNullOfOrNull { i -> UNIT[w[i]]?.let { unit -> count(w.getOrNull(i - 1), w.getOrNull(i + 1))?.let { span(unit, it) } } }

    /** How many units: "last month" is one, "a month ago" one, "3 months ago" three; null when it is not a span back in time. */
    private fun count(before: String?, after: String?): Int? = when {
        before in LAST -> 1
        after !in AGO -> null
        before == "a" || before == "ek" -> 1
        else -> before?.let { it.toIntOrNull() ?: LocalGrammar.number(it) }
    }

    private fun span(unit: String, n: Int): SaidDate = when (unit) {
        "d" -> SaidDate.DaysAgo(n).takeIf { n <= MAX_BACK_DAYS }
        "w" -> SaidDate.DaysAgo(n * WEEK).takeIf { n * WEEK <= MAX_BACK_DAYS }
        "m" -> SaidDate.MonthsAgo(n).takeIf { n <= MAX_BACK_MONTHS }
        else -> SaidDate.YearsAgo(n).takeIf { n <= MAX_BACK_YEARS }
    } ?: SaidDate.Unreadable

    /** "in October", "October mein", "on 5 October", "October 5", "5th October". */
    private fun onDay(w: List<String>): SaidDate? {
        val i = w.indices.firstOrNull { MONTH_NAMES[w[it]] != null } ?: return null
        if (runsTill(w, i)) return SaidDate.Unreadable
        val day = listOfNotNull(w.getOrNull(i - 1), w.getOrNull(i + 1)).firstNotNullOfOrNull { it.toIntOrNull()?.takeIf { d -> d in 1..MAX_DAY } }
        // "5 March 2024", "March 5 2024", "March 2025": the year said is kept (it was dropped, and 2024 was stored as this year)
        val year = listOfNotNull(w.getOrNull(i + 1), w.getOrNull(i + 2)).firstNotNullOfOrNull(::year)
        return SaidDate.OnDay(MONTH_NAMES.getValue(w[i]), day, year)
    }

    /** How long it was renewed for: "for one year", "for 6 months", "ek saal ke liye", "saal bhar ka". */
    private val LENGTH = Regex(
        "(?:^| )(?:for (?:a|an|one|two|three|\\d+|another|the next|1) (?:full )?(?:year|years|month|months)|" +
            "(?:(?:ek|do|teen|\\d+) (?:saal|sal|mahine|mahina)|saal bhar) (?:ke liye|ka|ki))(?= |$)",
    )
    private val ORDINAL = Regex("(\\d{1,2})(?:st|nd|rd|th)")
    private val FIXED = linkedMapOf(
        "day before yesterday" to SaidDate.DaysAgo(2), "parso" to SaidDate.DaysAgo(2), "yesterday" to SaidDate.DaysAgo(1),
        "kal" to SaidDate.DaysAgo(1), "today" to SaidDate.DaysAgo(0), "aaj" to SaidDate.DaysAgo(0),
    )
    private val UNIT = mapOf(
        "day" to "d", "days" to "d", "din" to "d", "week" to "w", "weeks" to "w", "hafte" to "w", "hafta" to "w", "month" to "m",
        "months" to "m", "mahine" to "m", "mahina" to "m", "year" to "y", "years" to "y", "saal" to "y", "sal" to "y",
    )
    private val LAST = setOf("last", "pichhle", "pichle", "previous")
    private val AGO = setOf("ago", "back", "pehle", "pahle", "before", "earlier")
    /** Words that say a date was given, though it could not be read: then she asks, rather than store today. */
    private val CUES = setOf("ago", "back", "pehle", "pahle", "last", "pichhle", "pichle", "on", "date", "earlier", "month", "week", "year") +
        // "Sunday ko karwaya": which Sunday is asked, never kept as today
        listOf("monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday") +
        listOf("som", "mangal", "budh", "guru", "shukra", "shani", "ravi", "it").flatMap { d -> listOf("var", "vaar", "war", "waar").map { d + it } }
    private val MONTH_NAMES: Map<String, Int> = listOf(
        listOf("january", "jan"), listOf("february", "feb"), listOf("march", "mar"), listOf("april", "apr"), listOf("may"),
        listOf("june", "jun"), listOf("july", "jul"), listOf("august", "aug"), listOf("september", "sep", "sept"), listOf("october", "oct"),
        listOf("november", "nov"), listOf("december", "dec"),
    ).flatMapIndexed { i, names -> names.map { it to i + 1 } }.toMap()
}

private const val YEAR_DIGITS = 4
private const val FIRST_YEAR = 1990
private const val LAST_YEAR = 2099

/** "2024" in a service sentence: a year, when it has four digits and is a plausible one. */
private fun year(w: String): Int? = w.takeIf { it.length == YEAR_DIGITS }?.toIntOrNull()?.takeIf { it in FIRST_YEAR..LAST_YEAR }

private val TILL = setOf("till", "until", "upto", "valid")

/** "Renewed till June", "valid up to 5 March", "June tak": the month at [i] is when it runs out, not when it was done. */
private fun runsTill(w: List<String>, i: Int): Boolean {
    val lead = w.take(i).dropLastWhile { it == "the" || it == "of" || it == "end" || it.toIntOrNull() != null }
    val then = w.drop(i + 1).dropWhile { it.toIntOrNull() != null }
    return lead.lastOrNull() in TILL || lead.takeLast(2) == listOf("up", "to") || then.firstOrNull() == "tak"
}
