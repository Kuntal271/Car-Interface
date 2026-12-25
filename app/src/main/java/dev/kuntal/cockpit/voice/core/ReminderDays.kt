package dev.kuntal.cockpit.voice.core

import java.time.DayOfWeek

/** The day of a reminder: so many [days] on, counted from today or from the coming [weekday]. */
data class ReminderDay(val days: Int = 0, val weekday: DayOfWeek? = null)

/** A day and a part of it as said, maybe with no clock time yet ("kal shaam ko": tomorrow, evening). */
data class SaidDay(val day: ReminderDay? = null, val part: DayPart? = null)

enum class DayPart { Morning, Afternoon, Evening, Night }

/**
 * The day words of a reminder (night M1): "kal shaam ko 5 baje", "tomorrow to call Rahul at 6 pm", "on Friday at 5". A day is taken
 * only where it says when: beside the clock time, at the very start or at the very end, and never after "for" ("buy tickets for
 * tomorrow") or before "ka" ("raat ka khana"), where it belongs to what is to be done.
 */
internal object ReminderDays {
    private val WEEKDAYS = mapOf(
        "monday" to DayOfWeek.MONDAY, "tuesday" to DayOfWeek.TUESDAY, "wednesday" to DayOfWeek.WEDNESDAY, "thursday" to DayOfWeek.THURSDAY,
        "friday" to DayOfWeek.FRIDAY, "saturday" to DayOfWeek.SATURDAY, "sunday" to DayOfWeek.SUNDAY,
        "somvar" to DayOfWeek.MONDAY, "somwar" to DayOfWeek.MONDAY, "mangalvar" to DayOfWeek.TUESDAY, "mangalwar" to DayOfWeek.TUESDAY,
        "budhvar" to DayOfWeek.WEDNESDAY, "budhwar" to DayOfWeek.WEDNESDAY, "guruvar" to DayOfWeek.THURSDAY, "guruwar" to DayOfWeek.THURSDAY,
        "shukravar" to DayOfWeek.FRIDAY, "shukrawar" to DayOfWeek.FRIDAY, "shanivar" to DayOfWeek.SATURDAY, "shaniwar" to DayOfWeek.SATURDAY,
        "ravivar" to DayOfWeek.SUNDAY, "raviwar" to DayOfWeek.SUNDAY, "itwar" to DayOfWeek.SUNDAY,
    )
    private val PARTS = mapOf(
        "morning" to DayPart.Morning, "subah" to DayPart.Morning, "afternoon" to DayPart.Afternoon, "dopahar" to DayPart.Afternoon,
        "evening" to DayPart.Evening, "shaam" to DayPart.Evening, "sham" to DayPart.Evening, "night" to DayPart.Night, "raat" to DayPart.Night,
        "tonight" to DayPart.Night,
    )

    val WD = "(?:${WEEKDAYS.keys.joinToString("|")})"
    private val P = "(?:${PARTS.keys.joinToString("|")})"
    private const val D = "(?:day after tomorrow|tomorrow|today|kal|aaj|parso|parson|in \\d{1,2} days?|\\d{1,2} din (?:ke )?baad)"
    private val DAY = "(?:$D|(?:(?:on|next|this|coming|agle|is) )?$WD)"
    private val PART = "(?:in the |this |at )?$P(?: ko| mein| me)?"
    /** Beside the clock time any day or part of it says when. */
    private val BESIDE = "(?:$DAY(?: ko)?(?: $PART)?|$PART)"
    /** At the start or the end of the sentence a weekday or a part needs its "on", "next" or "ko": "monday meeting" is a thing. */
    private val APART = "(?:$D(?: ko)?(?: $PART)?|(?:on|next|this|coming|agle|is) $WD(?: ko)?(?: $PART)?|$WD ko(?: $PART)?|" +
        "(?:in the|this) $P|at night|tonight|$P (?:ko|mein|me))"
    private const val NOT_ITS = "(?! (?:ka|ki|ke|s)(?: |$))"

    private val END_BESIDE = Regex("(?:^| )($BESIDE)$")
    private val START_BESIDE = Regex("^($BESIDE)(?= |$)$NOT_ITS")
    private val END_APART = Regex("(?:^| )($APART)$")
    private val START_APART = Regex("^($APART)(?= |$)$NOT_ITS")
    private val LEFT = Regex("(?:^| )(?:$D|(?:on|next|this|coming|agle) $WD|$WD ko)(?= |$)")
    private val IN_DAYS = Regex("\\d{1,2}")

    /** What is said before and after the clock time, without its day: the day, and what is left of both. */
    class Taken(val said: SaidDay, val before: String, val after: String)

    fun around(before: String, after: String): Taken {
        val near = after(START_BESIDE, before(END_BESIDE, Taken(SaidDay(), before.trim(), after.trim())))
        val first = after(START_APART, Taken(near.said, near.after, near.before)).let { Taken(it.said, it.after, it.before) }
        val last = before(END_APART, Taken(first.said, first.after, first.before)).let { Taken(it.said, it.after, it.before) }
        return last
    }

    /** With no clock time at all: the day at the start or the end, for when she has asked "When?". */
    fun alone(rest: String): Taken = before(END_APART, after(START_APART, Taken(SaidDay(), "", rest.trim())).let { Taken(it.said, it.after, "") })

    private fun before(rx: Regex, t: Taken): Taken {
        val g = rx.find(t.before)?.groups?.get(1) ?: return t
        val lead = t.before.substring(0, g.range.first).trim()
        return if (lead.substringAfterLast(' ') in setOf("for", "the")) t else merged(t, g.value)?.let { Taken(it, lead, t.after) } ?: t
    }

    private fun after(rx: Regex, t: Taken): Taken {
        val m = rx.find(t.after) ?: return t
        return merged(t, m.groupValues[1])?.let { Taken(it, t.before, t.after.substring(m.range.last + 1).trim()) } ?: t
    }

    /** [words] added to the day so far; null when both name a day or both a part of it, which is not one time. */
    private fun merged(t: Taken, words: String): SaidDay? {
        val w = words.split(' ')
        val part = w.firstNotNullOfOrNull { PARTS[it] }
        val day = day(words, w)
        val twice = day != null && t.said.day != null || part != null && t.said.part != null
        return if (twice) null else SaidDay(day ?: t.said.day, part ?: t.said.part)
    }

    private fun day(words: String, w: List<String>): ReminderDay? = when {
        words.startsWith("day after tomorrow") || "parso" in w || "parson" in w -> ReminderDay(2)
        "tomorrow" in w || "kal" in w -> ReminderDay(1)
        "days" in w || "day" in w || "din" in w -> IN_DAYS.find(words)?.value?.toIntOrNull()?.let { ReminderDay(it) }
        else -> w.firstNotNullOfOrNull { WEEKDAYS[it] }?.let { ReminderDay(weekday = it) }
    }

    /** A day word still in the driver's words beside a clock time: which day was meant is not clear, so she asks. */
    fun left(text: String): Boolean = LEFT.findAll(text).any { !text.substring(0, it.range.first).trim().endsWith("for") }

    private const val LAST_SMALL_HOUR = 5
    private const val LAST_NIGHT_HOUR = 4
    private const val NOON = 12

    /**
     * The clock time [h]:[m] on the day said. [pm] when "am" or "pm" was said. The night runs past midnight: "12 tonight" and "raat 1
     * baje" are am, and of "kal raat" they fall on the day after. A small hour of a later day, or its 12, with nothing more said is pm.
     */
    fun at(h: Int, m: Int, pm: Boolean?, said: SaidDay): ReminderWhen.At {
        val late = h == NOON || h in 1..LAST_NIGHT_HOUR
        val pastMidnight = pm != true && said.part == DayPart.Night && late
        val half = pm ?: when (said.part) {
            DayPart.Morning -> false
            DayPart.Night -> !late
            DayPart.Afternoon, DayPart.Evening -> true
            null -> true.takeIf { said.day != null && (h in 1..LAST_SMALL_HOUR || h == NOON && said.day != ReminderDay()) }
        }
        return ReminderWhen.At(h, m, half, said.day?.let { if (pastMidnight) it.copy(days = it.days + 1) else it })
    }
}
