package dev.kuntal.cockpit.voice.core

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Which reminder is meant ("cancel the cake one", "the 5 pm reminder", "tomorrow's"), and its cancelling. A cancelled one cannot be
 * brought back, so only the one plainly meant goes at once: several, or one that has only some of the words said, are asked about.
 */
internal object ReminderPick {
    /** "Cancel the reminder": the one there is, or the one whose time or words say which; several: she asks which. */
    fun cancel(cmd: MegCommand.CancelReminder, ctx: PlanContext): Outcome {
        val r = ReminderReplies(ctx.lang)
        val open = ctx.reminders().filter { it.saidMs == null }.sortedBy { it.atMs }
        val which = cmd.which
        val hit = when {
            open.isEmpty() -> return Outcome.Say(r.ask.none())
            which == null || which == "all" -> open
            else -> timed(open, which, ctx.zone, ctx.nowMs()).ifEmpty { named(open, which) }
        }
        val one = hit.singleOrNull()
        return when {
            hit.isEmpty() -> Outcome.Say(r.ask.notFound(which.orEmpty()))
            one == null && which != "all" -> ask(hit, ctx)
            one != null && which != null && which != "all" && unsure(one, which, ctx) -> sure(one, ctx)
            else -> Outcome.Done(listOf(Effect.Unremind(hit.map { it.id })), r.ask.cancelled(hit, ctx.zone))
        }
    }

    private fun ask(open: List<Reminder>, ctx: PlanContext): Outcome =
        Outcome.Ask(ReminderReplies(ctx.lang).ask.which(open, ctx.zone), Replies(ctx.lang).hintPick(), Question.PickReminder(open, ctx.zone))

    /** "The water bill" with only "pay the electricity bill" set: is that the one? The yes names it whole. */
    private fun sure(rem: Reminder, ctx: PlanContext): Outcome {
        val en = ctx.lang == Lang.En
        return Outcome.Ask(if (en) "Cancel this one: ${rem.text}?" else "Yeh wala cancel karun: ${rem.text}?", Replies(ctx.lang).hintYesNo(),
            Question.Confirm(MegCommand.CancelReminder(rem.text), if (en) "Cancel it" else "Haan, cancel karo", if (en) "Keep it" else "Rehne do"))
    }

    private fun unsure(rem: Reminder, which: String, ctx: PlanContext): Boolean {
        if (timed(listOf(rem), which, ctx.zone, ctx.nowMs()).isNotEmpty()) return false
        val has = words(rem.text.orEmpty())
        return telling(which).any { w -> has.none { same(it, w) } }
    }

    /** The answer to "Which one?": its place, its time, some of its words, or all of them. */
    fun pick(q: Question.PickReminder, a: MegCommand?, text: String, ctx: PlanContext): Outcome {
        val s = LocalGrammar.normalize(text)
        fun one(said: String) = named(q.open, said).singleOrNull()
        val time = s.removePrefix("the ").removeSuffix(" one").removeSuffix(" wala")
        val hit = when {
            s.split(' ').any { it in EVERY } -> q.open
            else -> listOfNotNull((a as? MegCommand.Pick)?.index?.let { q.open.getOrNull(it) }
                ?: Answers.choice(q.open.size, text) { one(it)?.let(q.open::indexOf) }?.let { q.open[it] }
                ?: timed(q.open, time, q.zone, ctx.nowMs()).singleOrNull() ?: one(s))
        }
        if (hit.isEmpty()) return Planner.newCommand(a, text, ctx) ?: ask(q.open, ctx)
        return Outcome.Done(listOf(Effect.Unremind(hit.map { it.id })), ReminderReplies(ctx.lang).ask.cancelled(hit, ctx.zone))
    }

    /** Those at the time said ("5 pm", "tomorrow s", "kal 8 baje"); none when [said] is no time and nothing else. */
    private fun timed(open: List<Reminder>, said: String, zone: String, nowMs: Long): List<Reminder> {
        val z = runCatching { ZoneId.of(zone) }.getOrDefault(ZoneId.systemDefault())
        val s = OWN_S.replace(said, "")
        val clock = ReminderWords.time(s) as? ReminderWhen.At
        val day = if (clock != null) SaidDay(clock.day) else sequenceOf(s, "$s ko").map { ReminderDays.alone(it) }
            .firstOrNull { s.isNotBlank() && it.before.isBlank() && it.after.isBlank() }?.said
            ?.let { if (it == SaidDay()) SaidDay(ReminderDay()) else it }          // "today" is no day of its own
        day ?: return emptyList()
        val today = Instant.ofEpochMilli(nowMs).atZone(z).toLocalDate()
        return open.filter { rem ->
            val t = Instant.ofEpochMilli(rem.atMs).atZone(z)
            (clock == null || at(clock, t)) && (day.day == null || on(day.day, today, t.toLocalDate())) &&
                (day.part == null || t.hour in HOURS.getValue(day.part))
        }
    }

    private fun at(w: ReminderWhen.At, t: ZonedDateTime) =
        t.hour % NOON == w.hour % NOON && t.minute == w.minute && (w.pm == null || w.pm == (t.hour >= NOON))

    private fun on(day: ReminderDay, today: LocalDate, date: LocalDate) =
        if (day.weekday != null) date.dayOfWeek == day.weekday else date == today.plusDays(day.days.toLong())

    /**
     * Those that share most of the words of [which], whole words only: "call mom" is not also the reminder to call the bank, and
     * "car" is no "card". The one said word for word is the one meant.
     */
    private fun named(open: List<Reminder>, which: String): List<Reminder> {
        val asked = telling(which)
        return open.filter { it.text == which }.ifEmpty {
            open.groupBy { rem -> words(rem.text.orEmpty()).let { has -> asked.count { w -> has.any { same(it, w) } } } }
                .filterKeys { it > 0 }.maxByOrNull { it.key }?.value.orEmpty()
        }
    }
}

private fun words(s: String) = s.lowercase().split(' ').filter { it.isNotEmpty() && it !in SMALL }

/** The words that tell one from another; "call" and "get" only when nothing else was said. */
private fun telling(which: String) = words(which).let { w -> w.filter { it !in EVERYDAY }.ifEmpty { w } }

/** One word, or its plural. */
private fun same(a: String, b: String) = a == b || a == b + "s" || b == a + "s"

private const val NOON = 12
private val OWN_S = Regex(" s(?= |$)")
/** The hours a part of the day may mean, wide enough for how people use them. */
private val HOURS = mapOf(DayPart.Morning to (4..11).toSet(), DayPart.Afternoon to (12..17).toSet(), DayPart.Evening to (16..21).toSet(),
    DayPart.Night to (18..23).toSet() + (0..4))
private val EVERY = setOf("all", "both", "sab", "saare", "sare", "dono")
private val SMALL = WordRule.words("the a an my me one for to of on at in and about that this it is cancel delete reminder wala wali wale " +
    "ka ki ke ko se hai mujhe karna karni")
private val EVERYDAY = WordRule.words("call take get buy pay do go pick up send give")
