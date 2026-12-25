package dev.kuntal.cockpit.voice

import dev.kuntal.cockpit.voice.core.ActForms
import dev.kuntal.cockpit.voice.core.Effect
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.LocalGrammar
import dev.kuntal.cockpit.voice.core.MarkServicedAt
import dev.kuntal.cockpit.voice.core.MarkServicedOn
import dev.kuntal.cockpit.voice.core.MegCommand
import dev.kuntal.cockpit.voice.core.Outcome
import dev.kuntal.cockpit.voice.core.PlanContext
import dev.kuntal.cockpit.voice.core.Planner
import dev.kuntal.cockpit.voice.core.SaidDate
import dev.kuntal.cockpit.voice.core.ServiceDateTalk
import dev.kuntal.cockpit.voice.core.ServiceItems
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/** Item 2, by voice: a service said with its date is stored on that date and her reply names it. */
class ServiceDateTalkTest {
    private fun cmd(s: String) = LocalGrammar.parse(s)?.command
    private val today = LocalDate.of(2026, 12, 22)
    private fun ctx(day: LocalDate = today, lang: Lang = Lang.En) =
        PlanContext(lang, nowMs = { day.atTime(10, 0).atZone(ZoneId.of("Asia/Kolkata")).toInstant().toEpochMilli() }, zone = "Asia/Kolkata")

    @Test fun `the dated phrases read their item and their date`() {
        val expect = mapOf(
            "insurance renewed last month" to MarkServicedOn(ServiceItems.INSURANCE, SaidDate.MonthsAgo(1)),
            "oil change done in October" to MarkServicedOn(ServiceItems.OIL, SaidDate.OnDay(10, null)),
            "PUC 3 din pehle karwaya" to MarkServicedOn(ServiceItems.PUC, SaidDate.DaysAgo(3)),
            "had the brakes checked three weeks ago" to MarkServicedOn(ServiceItems.BRAKES, SaidDate.DaysAgo(21)),
            "air filter changed on 5th October" to MarkServicedOn(ServiceItems.AIR_FILTER, SaidDate.OnDay(10, 5)),
            "Hey Meg, oil change done yesterday" to MarkServicedOn(ServiceItems.OIL, SaidDate.DaysAgo(1)),
            "pichhle mahine insurance renew karwaya" to MarkServicedOn(ServiceItems.INSURANCE, SaidDate.MonthsAgo(1)),
            "oil change done some time back" to MarkServicedOn(ServiceItems.OIL, SaidDate.Unreadable),
        )
        for ((s, c) in expect) assertEquals(s, c, cmd(s))
        assertEquals("no date is still today", MegCommand.MarkServiced(ServiceItems.OIL), cmd("oil change done"))
    }

    @Test fun `the date is the latest such day that is not ahead`() {
        assertEquals(LocalDate.of(2026, 10, 1), ServiceDateTalk.resolve(SaidDate.OnDay(10, null), today))
        assertEquals(LocalDate.of(2025, 10, 1), ServiceDateTalk.resolve(SaidDate.OnDay(10, null), LocalDate.of(2026, 5, 3)))
        assertEquals(LocalDate.of(2026, 11, 22), ServiceDateTalk.resolve(SaidDate.MonthsAgo(1), today))
        assertEquals(null, ServiceDateTalk.resolve(SaidDate.OnDay(2, 31), today))
    }

    @Test fun `her reply names the day she noted, and the planner stores that day`() {
        val out = Planner.plan(MarkServicedOn(ServiceItems.INSURANCE, SaidDate.MonthsAgo(1)), ctx()) as Outcome.Done
        assertEquals(listOf<Effect>(MarkServicedAt(ServiceItems.INSURANCE, LocalDate.of(2026, 11, 22).toEpochDay())), out.effects)
        assertTrue(out.says, out.says.startsWith("Noted: insurance renewal on 22 November 2026."))
        assertTrue(out.says, out.says.contains("due by 22 November 2027"))
    }

    @Test fun `a date she cannot read is asked for, and nothing is stored as today`() {
        for (on in listOf(SaidDate.Unreadable, SaidDate.OnDay(2, 31))) {
            val out = Planner.plan(MarkServicedOn(ServiceItems.OIL, on), ctx())
            assertTrue("$on: $out", out is Outcome.Say && out.says.contains("Service screen"))
        }
        val hi = Planner.plan(MarkServicedOn(ServiceItems.OIL, SaidDate.Unreadable), ctx(lang = Lang.Hinglish)) as Outcome.Say
        assertTrue(hi.says, hi.says.contains("kab hua"))
    }

    @Test fun `the chat's act form for a dated service is the serviced form`() {
        assertEquals("serviced", ActForms.of(MarkServicedOn(ServiceItems.OIL, SaidDate.DaysAgo(2))))
    }

    /** PM: "renewed for one year" says how long it runs, not when it was done: noted today, not asked about. */
    @Test fun `a length of cover is not a date`() {
        for (s in listOf("insurance renewed for one year", "insurance renewed for 1 year", "PUC renewed for 6 months", "insurance ek saal ke liye renew karwaya")) {
            assertTrue(s, cmd(s) is MegCommand.MarkServiced)
        }
        assertEquals(MarkServicedOn(ServiceItems.INSURANCE, SaidDate.MonthsAgo(1)), cmd("insurance renewed for one year last month"))
    }

    /** "Till June" is when it runs out: kept as the day it was done, it was overdue at once. */
    @Test fun `the day it runs out is not the day it was done`() {
        for (s in listOf("PUC renewed till June", "got the PUC renewed, valid till June", "insurance renewed until 5 March", "insurance renewed up to the end of march",
            "insurance June tak renew ho gaya")) {
            assertEquals(s, SaidDate.Unreadable, (cmd(s) as? MarkServicedOn)?.on)
        }
        assertEquals(SaidDate.DaysAgo(1), (cmd("PUC renewed yesterday, valid till June") as MarkServicedOn).on)
        assertEquals(MarkServicedOn(ServiceItems.OIL, SaidDate.OnDay(10, null)), cmd("oil change done in October"))
    }

    @Test fun `a weekday said is asked about, never kept as today`() {
        for (s in listOf("Sunday ko oil change karwaya", "somvaar ko oil change karwaya", "got the oil changed on Sunday")) {
            assertEquals(s, MarkServicedOn(ServiceItems.OIL, SaidDate.Unreadable), cmd(s))
        }
    }

    @Test fun `what she tells the driver to say she understands, for every item`() {
        for (item in ServiceItems.ALL) for (lang in listOf(Lang.En, Lang.Hinglish)) {
            val said = (Planner.plan(MarkServicedOn(item, SaidDate.Unreadable), ctx(lang = lang)) as Outcome.Say).says
            val hint = said.substringAfter('"').substringBefore('"')
            assertEquals(hint, MarkServicedOn(item, SaidDate.OnDay(10, null)), cmd(hint))
        }
    }

    @Test fun `a year said is the year stored`() {
        assertEquals(LocalDate.of(2024, 3, 5), ServiceDateTalk.resolve((cmd("oil change done on 5 march 2024") as MarkServicedOn).on, today))
        assertEquals(LocalDate.of(2025, 3, 1), ServiceDateTalk.resolve((cmd("tyres rotated in march 2025") as MarkServicedOn).on, today))
        assertEquals(MarkServicedOn(ServiceItems.OIL, SaidDate.Unreadable), cmd("oil change done in 2024"))
    }
}
