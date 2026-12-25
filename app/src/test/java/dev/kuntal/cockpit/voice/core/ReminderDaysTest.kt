package dev.kuntal.cockpit.voice.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/** Night M1 and M17: the day of a reminder wherever it stands, and the night that runs past midnight. The clock is Tue 22 Dec, 14:00. */
class ReminderDaysTest {
    private val zone = "Asia/Kolkata"
    private fun ms(day: Int, h: Int, m: Int = 0) = LocalDateTime.of(2026, 12, day, h, m).atZone(ZoneId.of(zone)).toInstant().toEpochMilli()
    private var now = ms(22, 14)
    private fun ctx() = PlanContext(Lang.En, nowMs = { now }, zone = zone)
    private fun cmd(s: String) = LocalGrammar.parse(s)?.command as MegCommand.SetReminder

    /** "22 17:00 | call rahul": the day of December, the clock and the words kept. */
    private fun set(out: Outcome): String {
        val e = (out as Outcome.Done).effects.single() as Effect.Remind
        val t = Instant.ofEpochMilli(e.atMs).atZone(ZoneId.of(zone))
        return "%d %02d:%02d".format(t.dayOfMonth, t.hour, t.minute) + (e.text?.let { " | $it" } ?: "")
    }
    private fun check(vararg want: Pair<String, String>) = want.forEach { (s, w) -> assertEquals(s, w, set(Planner.plan(cmd(s), ctx()))) }

    @Test fun theDayIsHeardWhereverItStands() = check(
        "kal shaam ko 5 baje yaad dilana" to "23 17:00",
        "kal subah ko 8 baje yaad dilana" to "23 08:00",
        "remind me tomorrow to call rahul at 6 pm" to "23 18:00 | call rahul",
        "remind me to pay the bill on friday at 5 pm" to "25 17:00 | pay the bill",
        "kal rahul ko call karna 6 baje yaad dilana" to "23 06:00 | rahul ko call karna",
        "remind me day after tomorrow at 9" to "24 09:00",
        "parso subah 8 baje yaad dilana" to "24 08:00",
        "kal 5 baje shaam ko yaad dilana" to "23 17:00",
        "set a reminder for 8 tomorrow night" to "23 20:00",
        "remind me at 6 to call rahul tomorrow" to "23 06:00 | call rahul",
        "remind me in 3 days at 9 to renew the pass" to "25 09:00 | renew the pass",
        "3 din baad subah 9 baje yaad dilana" to "25 09:00",
        "friday ko 5 baje yaad dilana" to "25 17:00",
        "remind me next monday at 10 to file the return" to "28 10:00 | file the return",
        "remind me tomorrow at 4" to "23 16:00",
        "remind me tomorrow at 8" to "23 08:00",
        "remind me at 6 to pick up the cake" to "22 18:00 | pick up the cake",
        "remind me on tuesday at 5" to "22 17:00",
        "remind me on tuesday at 1 pm" to "29 13:00",
    )

    @Test fun atHalfPastEightInTheMorningTheNightIsStillTheNight() {
        now = ms(22, 8, 30)
        check("raat ko 9 baje yaad dilana" to "22 21:00")
    }

    @Test fun theNightRunsPastMidnight() {
        check("remind me at 12 tonight" to "23 00:00", "remind me tonight at 12" to "23 00:00", "raat 12 baje yaad dilana" to "23 00:00",
            "raat 1 baje yaad dilana" to "23 01:00", "remind me at 1 at night" to "23 01:00", "remind me at midnight" to "23 00:00",
            "remind me at noon" to "23 12:00", "remind me tomorrow night at 12" to "24 00:00", "kal raat 1 baje yaad dilana" to "24 01:00",
            "remind me at 12 pm" to "23 12:00", "remind me tonight at 9" to "22 21:00", "aadhi raat ko yaad dilana" to "23 00:00")
        now = ms(22, 23, 50)
        check("remind me at 12 tonight" to "23 00:00", "raat 1 baje yaad dilana" to "23 01:00")
        now = ms(22, 0, 20)
        check("raat 1 baje yaad dilana" to "22 01:00", "remind me at noon" to "22 12:00")
    }

    /** "Tomorrow at 12" is lunch time; only the night's 12 is midnight. */
    @Test fun twelveOnALaterDayIsNoon() {
        check("remind me tomorrow at 12 to call the bank" to "23 12:00 | call the bank", "kal 12 baje yaad dilana" to "23 12:00",
            "remind me tomorrow at 12:30" to "23 12:30", "remind me on friday at 12" to "25 12:00", "remind me tomorrow night at 12" to "24 00:00",
            "remind me today at 12" to "23 00:00", "kal paune ek baje yaad dilana" to "23 12:45")
        now = ms(22, 10)
        check("paune 1 baje khana yaad dilana" to "22 12:45 | khana", "dopahar paune ek baje yaad dilana" to "22 12:45",
            "raat paune ek baje yaad dilana" to "23 00:45")
    }

    /** She keeps one reminder by day: a date or a repeat is told so, never set for the next such hour. */
    @Test fun aDateOrARepeatIsNotSetForTheNextSuchHour() {
        fun no(s: String, again: Boolean) = assertEquals(s, Outcome.Say(ReminderBeyond.says(ReminderWhen.Beyond(again), Lang.En)), Planner.plan(cmd(s), ctx()))
        listOf("remind me on 5 january at 9 am to pay rent", "remind me at 9 am on january 5th to pay rent", "5 january ko subah 9 baje yaad dilana",
            "remind me on the 5th of january to pay rent", "remind me on the 5th at 9 am", "remind me at 9 am to pay rent on 5 january").forEach { no(it, false) }
        listOf("remind me every day at 9 to take medicine", "har roz 9 baje dawai yaad dilana", "remind me at 9 daily to take medicine", "remind me at 9 to take medicine every day",
            "remind me every monday at 9 to put the bins out", "har 2 ghante mein paani yaad dilana").forEach { no(it, true) }
        check("remind me at 6 to book tickets for 5 january" to "22 18:00 | book tickets for 5 january",
            "remind me at 6 to renew the pass before 5 january" to "22 18:00 | renew the pass before 5 january",
            "remind me at 7 that rent is due on 5 january" to "22 19:00 | rent is due on 5 january",
            "roz ki dawai 9 baje yaad dilana" to "22 21:00 | roz ki dawai", "remind me at 6 about the 5 january meeting" to "22 18:00 | the 5 january meeting")
        // the time is plainly said: the date at the end is of the thing to do
        check("remind me in 20 minutes to book the flight on 5 january" to "22 14:20 | book the flight on 5 january",
            "remind me 20 minutes from now to book the flight on 5 january" to "22 14:20 | book the flight on 5 january",
            "remind me tomorrow at 9 to call mom about the wedding on 5 january" to "23 09:00 | call mom about the wedding on 5 january",
            "remind me tonight at 9 to ask about the party on the 5th" to "22 21:00 | ask about the party on the 5th",
            "remind me at 6 to book tickets for 5 and 6 january" to "22 18:00 | book tickets for 5 and 6 january")
        assertEquals("the hour is asked", SaidDay(ReminderDay(1)), cmd("remind me tomorrow to call mom about the wedding on 5 january").day)
        // beside the time, or with only a day of its own, it still says when; and a repeat is a repeat
        listOf("remind me tomorrow at 9 on 5 january to pay rent", "remind me on 5 and 6 january at 9 to pay rent", "remind me to pay rent on 5 january").forEach { no(it, false) }
        listOf("remind me tomorrow at 9 to take medicine every day", "paani har 2 ghante mein yaad dilana", "har 2 ghante ke baad paani yaad dilana",
            "remind me to drink water every 2 hours").forEach { no(it, true) }
        val q = Question.ReminderWhen("pay rent")
        listOf("every day at 9", "5 january").forEach { assertEquals(it, q, (Planner.answer(q, it, ctx()) as Outcome.Ask).question) }
    }

    @Test fun aDayWithNoTimeWaitsForTheTime() {
        val ask = Planner.plan(cmd("remind me tomorrow to call rahul"), ctx()) as Outcome.Ask
        assertEquals("23 18:00 | call rahul", set(Planner.answer(ask.question, "6 pm", ctx())))
        assertEquals("a day in the answer wins", "24 09:00 | call rahul", set(Planner.answer(ask.question, "parso 9 baje", ctx())))
        val night = Planner.plan(cmd("remind me tomorrow night to lock the gate"), ctx()) as Outcome.Ask
        assertEquals("23 22:00 | lock the gate", set(Planner.answer(night.question, "10", ctx())))
    }

    /** Words of what is to be done keep their day; a day she cannot place beside a time is asked about. */
    @Test fun aDayInTheThingToDoIsNotTheDayOfTheReminder() {
        check("remind me at 6 to buy tickets for tomorrow" to "22 18:00 | buy tickets for tomorrow",
            "8 baje raat ka khana banana yaad dilana" to "22 20:00 | raat ka khana banana",
            "remind me at 5 about the monday meeting" to "22 17:00 | the monday meeting")
        assertNull(cmd("remind me at 6 that tomorrow is a holiday").time)
        assertNull(cmd("remind me at 5 kal ki meeting").time)
    }
}
