package dev.kuntal.cockpit.voice.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

/** Timed reminders by voice (backlog 9): the words, the times they name, and what she says. */
class ReminderTalkTest {
    private fun cmd(s: String) = LocalGrammar.parse(s)?.command
    private val zone = "Asia/Kolkata"
    /** 22 Dec, 14:10 in Bengaluru. */
    private val now = ZonedDateTime.of(2026, 12, 22, 14, 10, 0, 0, ZoneId.of(zone)).toInstant().toEpochMilli()
    private fun at(h: Int, m: Int, day: Int = 22) = ZonedDateTime.of(2026, 12, day, h, m, 0, 0, ZoneId.of(zone)).toInstant().toEpochMilli()
    private fun ctx(lang: Lang = Lang.En, rs: List<Reminder> = emptyList()) = PlanContext(lang, nowMs = { now }, zone = zone, reminders = { rs })
    private fun set(s: String, lang: Lang = Lang.En) = Planner.plan(cmd(s)!!, ctx(lang)) as Outcome.Done
    private fun dueOf(s: String) = (set(s).effects.single() as Effect.Remind).atMs

    @Test fun relativeTimesEnglishAndHinglish() {
        assertEquals(MegCommand.SetReminder(ReminderWhen.In(20), "call rahul"), cmd("remind me in 20 minutes to call Rahul"))
        assertEquals(MegCommand.SetReminder(ReminderWhen.In(20), "call rahul"), cmd("remind me to call Rahul in twenty minutes"))
        assertEquals(MegCommand.SetReminder(ReminderWhen.In(20), null), cmd("remind me in 20 minutes"))
        assertEquals(MegCommand.SetReminder(ReminderWhen.In(20), null), cmd("20 minute baad yaad dilana"))
        assertEquals(MegCommand.SetReminder(ReminderWhen.In(30), null), cmd("remind me in half an hour"))
        assertEquals(MegCommand.SetReminder(ReminderWhen.In(30), "chai"), cmd("aadhe ghante mein yaad dilana chai"))
        assertEquals(MegCommand.SetReminder(ReminderWhen.In(75), null), cmd("sava ghante baad yaad dilana"))
        assertEquals(MegCommand.SetReminder(ReminderWhen.In(90), null), cmd("remind me in an hour and a half"))
        assertEquals(MegCommand.SetReminder(ReminderWhen.In(20), "rahul ko call karna hai"), cmd("20 minute baad yaad dilana ki rahul ko call karna hai"))
    }

    @Test fun clockTimesAreTheNextOne() {
        assertEquals(at(18, 0), dueOf("remind me at 6 to pick up the cake"))        // 14:10 now: 6 is the evening
        assertEquals(at(18, 30), dueOf("remind me at 6 30 pm to pick up the cake"))
        assertEquals(at(8, 0, 23), dueOf("kal subah 8 baje yaad dilana gaadi service"))
        assertEquals(at(17, 30), dueOf("saade 5 baje yaad dilana"))
        assertEquals(at(9, 0, 23), dueOf("remind me at 9 am to call the bank"))   // 9 am is gone today: tomorrow
        assertEquals(at(2, 0, 23), dueOf("remind me at 2 to sleep"))              // 2 pm is gone: 2 at night
        val done = set("remind me at 6 to pick up the cake")
        assertEquals("At 6:00 pm I'll remind you: pick up the cake.", done.says)
    }

    @Test fun herAnswerNamesTheTime() {
        assertEquals("In 20 minutes, at 2:30 pm, I'll remind you: call rahul.", set("remind me in 20 minutes to call Rahul").says)
        assertEquals("In 20 minutes, at 2:30 pm, I'll tell you it's time.", set("remind me in 20 minutes").says)
        assertEquals("20 minute baad, 2:30 pm pe, main bata dungi ki time ho gaya.", set("20 minute baad yaad dilana", Lang.Hinglish).says)
    }

    /** A unit whose clock is not set yet: "at 6" would be stored in 1970 and never said; the minutes need no clock. */
    @Test fun withNoClockSheRefusesAClockTimeAndCountsTheMinutes() {
        val cold = PlanContext(Lang.En, nowMs = { 90_000L }, zone = zone)
        val no = Planner.plan(cmd("remind me at 6 to call Rahul")!!, cold)
        assertEquals(Outcome.Say(Replies(Lang.En).clockNotSet()), no)
        val yes = Planner.plan(cmd("remind me in 20 minutes to call Rahul")!!, cold) as Outcome.Done
        assertEquals("In 20 minutes, I'll remind you: call rahul.", yes.says)
        assertEquals(listOf(Effect.Remind(90_000L + 20 * 60_000L, "call rahul")), yes.effects)
    }

    @Test fun noTimeAsksWhenOnceAndNotesStayNotes() {
        val asked = Planner.plan(cmd("remind me to call Rahul")!!, ctx()) as Outcome.Ask
        assertEquals("When?", asked.says)
        val done = Planner.answer(asked.question, "in 10 minutes", ctx()) as Outcome.Done
        assertEquals(listOf(Effect.Remind(now + 600_000, "call rahul")), done.effects)
        val again = Planner.answer(asked.question, "the blue one", ctx()) as Outcome.Ask
        assertEquals("What time? Say it like \"at 6\".", again.says)
        assertEquals("the same question, so the controller ends it", asked.question, again.question)
        assertFalse(cmd("remind me about the locker code") is MegCommand.SetReminder)
        // it was left to the chat, which could only keep a note: now she asks when (GrammarHijackTest had it among the chat's)
        assertEquals(MegCommand.SetReminder(null, "pick up milk on the way home"), cmd("remind me to pick up milk on the way home"))
    }

    /** Night M13: a part of the day, a day or a change of mind was "I didn't catch a time", and the reminder was lost. */
    @Test fun aHalfAnswerToWhenIsKept() {
        val q = Question.ReminderWhen("call rahul")
        val evening = Planner.answer(q, "in the evening", ctx()) as Outcome.Ask
        assertEquals("What time in the evening?", evening.says)
        assertEquals(listOf(Effect.Remind(at(19, 0), "call rahul")), (Planner.answer(evening.question, "7", ctx()) as Outcome.Done).effects)
        val kal = Planner.answer(q, "kal", ctx().copy(lang = Lang.Hinglish)) as Outcome.Ask
        assertEquals("Kal kitne baje?", kal.says)
        val both = Planner.answer(kal.question, "shaam ko", ctx()) as Outcome.Ask
        assertEquals("What time tomorrow in the evening?", both.says)
        assertEquals(listOf(Effect.Remind(at(18, 0, 23), "call rahul")), (Planner.answer(both.question, "at 6", ctx()) as Outcome.Done).effects)
        listOf("at 6 no 7", "no make it 7", "make it 7").forEach { s ->
            val o = Planner.answer(q, s, ctx())
            assertEquals("$s: $o", listOf(Effect.Remind(at(19, 0), "call rahul")), (o as? Outcome.Done)?.effects)
        }
        assertTrue("a command of its own", (Planner.answer(q, "next song", ctx()) as Outcome.Done).effects.single() is Effect.Media)
    }

    /** The words she suggests herself are an answer, and so are the ways people say a length. */
    @Test fun aLengthAnswersWhen() {
        val q = Question.ReminderWhen("call rahul")
        val hints = listOf(Lang.En, Lang.Hinglish).flatMap { ReminderAsks(it).hintWhen().split(" · ") }
        assertEquals(4, hints.size)
        hints.forEach { assertTrue(it, Planner.answer(q, it, ctx()) is Outcome.Done) }
        mapOf("20 minute baad" to 20, "20 minute ke baad" to 20, "10 minute mein" to 10, "20 minutes later" to 20, "ek ghante baad" to 60).forEach { (s, m) ->
            assertEquals(s, listOf(Effect.Remind(now + m * 60_000L, "call rahul")), (Planner.answer(q, s, ctx()) as? Outcome.Done)?.effects)
        }
        assertEquals(listOf(Effect.Remind(at(18, 30), "call rahul")), (Planner.answer(q, "6.30", ctx()) as? Outcome.Done)?.effects)
        assertEquals(listOf(Effect.Remind(at(16, 50), "call rahul")), (Planner.answer(q, "ten to five", ctx()) as? Outcome.Done)?.effects)
    }

    @Test fun aLengthInTheThingToDoIsNotTheTime() {
        assertEquals(listOf(Effect.Remind(at(18, 0), "walk for 20 minutes")), set("remind me at 6 pm to walk for 20 minutes").effects)
        assertEquals(listOf(Effect.Remind(at(9, 0, 23), "book parking for 2 hours")), set("remind me tomorrow at 9 am to book parking for 2 hours").effects)
        assertEquals(listOf(Effect.Remind(at(17, 0), "charge the phone for 1 hour")), set("remind me at 5 to charge the phone for 1 hour").effects)
        assertEquals(MegCommand.SetReminder(ReminderWhen.In(20), "walk for an hour"), cmd("remind me in 20 minutes to walk for an hour"))
        assertEquals(MegCommand.SetReminder(ReminderWhen.In(20), "the 6 pm meeting"), cmd("remind me in 20 minutes about the 6 pm meeting"))
        assertEquals(MegCommand.SetReminder(ReminderWhen.In(20), "walk"), cmd("remind me to walk for 20 minutes"))
        assertEquals(null, (cmd("remind me tomorrow to walk for 20 minutes") as MegCommand.SetReminder).time)
    }

    private fun cancel(s: String, vararg rs: Reminder) = Planner.plan(cmd(s)!!, ctx(rs = rs.toList()))
    private fun rem(id: Long, atMs: Long, text: String?) = Reminder(id, atMs, text, now)

    /** A cancelled reminder cannot be brought back: only the one plainly meant goes, whole words only, and a tie is asked about. */
    @Test fun cancellingTakesNoOther() {
        val bill = rem(1, at(18, 0), "pay the electricity bill")
        assertTrue("${cancel("cancel the reminder to call the dentist", bill)}", cancel("cancel the reminder to call the dentist", bill) is Outcome.Say)
        val two = cancel("cancel the call reminder", rem(1, at(17, 0), "call mom"), rem(2, at(18, 0), "call the bank")) as Outcome.Ask
        assertEquals("Which one? call mom or call the bank?", two.says)
        assertTrue(cancel("cancel the car reminder", rem(1, at(17, 0), "pay the card bill")) is Outcome.Say)
        val sure = cancel("cancel the water bill reminder", bill) as Outcome.Ask
        assertEquals("Cancel this one: pay the electricity bill?", sure.says)
        assertEquals(listOf(Effect.Unremind(listOf(1L))), (Planner.answer(sure.question, "yes", ctx(rs = listOf(bill))) as Outcome.Done).effects)
        assertTrue(Planner.answer(sure.question, "no", ctx(rs = listOf(bill))) is Outcome.Say)
        assertEquals("a plural is the same word", listOf(Effect.Unremind(listOf(1L))), (cancel("cancel the bills reminder", bill) as Outcome.Done).effects)
    }

    @Test fun aReminderIsCancelledByItsTime() {
        val bank = rem(1, at(17, 0), "call the bank")
        val bare = rem(2, at(18, 0), null)
        val cake = rem(3, at(8, 0, 23), "pick up the cake")
        mapOf("cancel the 5 pm reminder" to 1L, "cancel the reminder for 6 pm" to 2L, "5 baje wala reminder cancel karo" to 1L, "cancel tomorrow's reminder" to 3L,
            "cancel the reminder for tomorrow at 8" to 3L).forEach { (s, id) ->
            assertEquals(s, listOf(Effect.Unremind(listOf(id))), (cancel(s, bank, bare, cake) as? Outcome.Done)?.effects)
        }
        assertTrue("two today", cancel("cancel today's reminder", bank, bare, cake) is Outcome.Ask)
        assertTrue("none at 9", cancel("cancel the 9 pm reminder", bank, bare, cake) is Outcome.Say)
        assertEquals("a figure in its words", listOf(Effect.Unremind(listOf(4L))),
            (cancel("cancel the reminder about gate 5", bank, rem(4, at(20, 0), "meet at gate 5")) as Outcome.Done).effects)
    }

    @Test fun listCancelSnooze() {
        val cake = Reminder(1, at(18, 0), "pick up the cake", now)
        val rahul = Reminder(2, at(14, 30), "call rahul", now)
        assertEquals(MegCommand.Reminders, cmd("what are my reminders"))
        assertEquals(MegCommand.Reminders, cmd("reminders batao"))
        assertEquals(Outcome.Say("Your reminders: 2:30 pm, call rahul. 6:00 pm, pick up the cake."),
            Planner.plan(MegCommand.Reminders, ctx(rs = listOf(cake, rahul))))
        assertEquals(MegCommand.CancelReminder("cake"), cmd("cancel the cake one"))
        assertEquals(MegCommand.CancelReminder(null), cmd("cancel the reminder"))
        val c = Planner.plan(cmd("cancel the cake one")!!, ctx(rs = listOf(cake, rahul))) as Outcome.Done
        assertEquals(listOf(Effect.Unremind(listOf(1L))), c.effects)
        val which = Planner.plan(cmd("cancel the reminder")!!, ctx(rs = listOf(cake, rahul))) as Outcome.Ask
        assertEquals("Which one? call rahul or pick up the cake?", which.says)
        assertEquals(listOf(Option("call rahul", "2:30 pm"), Option("pick up the cake", "6:00 pm")), which.question.options)
        mapOf("the first one" to 2L, "the cake" to 1L, "the 6 o'clock one" to 1L, "not the cake" to 2L, "2 30 wala" to 2L, "the last one" to 1L).forEach { (s, id) ->
            assertEquals(s, listOf(Effect.Unremind(listOf(id))), (Planner.answer(which.question, s, ctx()) as Outcome.Done).effects)
        }
        assertEquals(listOf(Effect.Unremind(listOf(2L, 1L))), (Planner.answer(which.question, "both", ctx()) as Outcome.Done).effects)
        assertEquals(which.question, (Planner.answer(which.question, "the blue thing", ctx()) as Outcome.Ask).question)
        assertEquals(MegCommand.SnoozeReminder(10), cmd("10 minute baad phir"))
        assertEquals(MegCommand.SnoozeReminder(10), cmd("snooze"))
        val said = rahul.copy(saidMs = now - 60_000)
        val s = Planner.plan(MegCommand.SnoozeReminder(10), ctx(rs = listOf(said))) as Outcome.Done
        assertEquals(listOf(Effect.Remind(now + 600_000, "call rahul")), s.effects)
        assertEquals(Outcome.Say(ReminderReplies(Lang.En).ask.nothingToSnooze()), Planner.plan(MegCommand.SnoozeReminder(10), ctx()))
    }

    /** Past midnight: the day is said, and "at 6" late at night is the morning. Times are kept as instants, so a zone change moves none. */
    @Test fun midnightAndTheNextDay() {
        val late = at(23, 50)
        val c = PlanContext(Lang.En, nowMs = { late }, zone = zone)
        val inTwenty = Planner.plan(cmd("remind me in 20 minutes")!!, c) as Outcome.Done
        assertEquals(listOf(Effect.Remind(at(0, 10, 23), null)), inTwenty.effects)
        assertEquals("In 20 minutes, at 12:10 am tomorrow, I'll tell you it's time.", inTwenty.says)
        assertEquals(at(6, 0, 23), ReminderPlan.due(ReminderWhen.At(6), late, zone))
        assertEquals(at(6, 0, 23) , ReminderPlan.due(ReminderWhen.At(6, day = ReminderDay(1)), now, zone))
    }

    @Test fun otherCommandsStayTheirs() {
        for (s in listOf("remember the locker code is 4417", "what time is it", "play kesariya", "navigate to the bar", "set volume to 6")) {
            val c = cmd(s)
            assertFalse("$s -> $c", c is MegCommand.SetReminder || c is MegCommand.CancelReminder || c is MegCommand.SnoozeReminder)
        }
    }
}

/** Settings > Driving's speed and break reminders by voice (team car's feature): the settings' path, not a timed reminder. */
class DriveReminderWordsTest {
    private fun cmd(s: String) = LocalGrammar.parse(s)?.command

    @Test fun speedAndBreakAreSettings() {
        assertEquals(MegCommand.SetPref("speedReminder", "80", asked = 80), cmd("remind me when I go over 80"))
        assertEquals(MegCommand.SetPref("speedReminder", "100", asked = 100), cmd("tell me if I cross 100"))
        assertEquals(MegCommand.SetPref("speedReminder", "80", asked = 80), cmd("80 se upar jaun to batana"))
        assertEquals(MegCommand.SetPref("speedReminder", "100", asked = 95), cmd("warn me if I go over 95 km h"))     // the nearest choice
        assertEquals(MegCommand.SetPref("breakReminder", "2", asked = 2), cmd("remind me to take a break every 2 hours"))
        assertEquals(MegCommand.SetPref("breakReminder", "2", asked = 2), cmd("remind me to take a break every two hours"))
        assertEquals(MegCommand.SetReminder(ReminderWhen.In(120), "take a break"), cmd("remind me in 2 hours to take a break"))
        val said = (Planner.plan(cmd("remind me when I go over 80")!!, PlanContext(Lang.En, settings = { dev.kuntal.cockpit.data.Settings() }))
            as Outcome.Done).says
        assertTrue(said, "80" in said)
        // any 10 from 40 to 140 is a choice now (team car, DrivingChoices.speedLimits): 90 is taken as said ...
        assertEquals(MegCommand.SetPref("speedReminder", "90", asked = 90), cmd("warn me if I go over 90"))
        // ... and a figure between two is set to the nearest, which she says (the lead's words)
        val between = (Planner.plan(cmd("warn me if I go over 85")!!, PlanContext(Lang.En, settings = { dev.kuntal.cockpit.data.Settings() }))
            as Outcome.Done).says
        assertEquals("I can warn you at 80 or 90; I've set 90.", between)
    }
}
