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
