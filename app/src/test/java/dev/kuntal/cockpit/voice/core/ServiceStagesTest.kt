package dev.kuntal.cockpit.voice.core

import dev.kuntal.cockpit.data.ServiceDates
import dev.kuntal.cockpit.data.ServiceDue
import dev.kuntal.cockpit.data.ServiceRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

/** Night M6 (the timing belt and coolant) and M21 (the reminder says what is new, not the whole list every day). */
class ServiceStagesTest {
    private val zone = ZoneOffset.UTC
    private val today = LocalDate.of(2026, 12, 24)
    private val say = ServiceReplies(Lang.En)
    private fun cmd(s: String) = LocalGrammar.parse(s)?.command
    private fun linesOn(d: LocalDate, vararg r: ServiceRecord) = ServiceDue.lines(r.toList(), null, emptyList(), ServiceDates.noon(d, zone), zone)
    private val done = ServiceDates.noon(LocalDate.of(2026, 12, 1), zone)
    private val changed = arrayOf(ServiceRecord(ServiceItems.TIMING_BELT, done), ServiceRecord(ServiceItems.COOLANT, done))

    @Test fun `the belt and the coolant are recorded by voice, and a top-up or the oil is neither`() {
        listOf("timing belt changed", "I got the timing belt replaced", "cam belt changed", "timing belt change ho gaya")
            .forEach { assertEquals(it, MegCommand.MarkServiced(ServiceItems.TIMING_BELT), cmd(it)) }
        listOf("coolant changed", "coolant flushed", "coolant change karwaya", "got the coolant replaced")
            .forEach { assertEquals(it, MegCommand.MarkServiced(ServiceItems.COOLANT), cmd(it)) }
        assertTrue("topped up", cmd("coolant topped up") !is MegCommand.MarkServiced)
        assertEquals(MegCommand.MarkServiced(ServiceItems.OIL), cmd("oil change done"))
        assertTrue("a question", cmd("is the timing belt changed") !is MegCommand.MarkServiced)
    }

    @Test fun `a belt can be dated eight years back, an oil change cannot`() {
        val ctx = PlanContext(Lang.En, nowMs = { ServiceDates.noon(today, zone) }, zone = "UTC")
        val belt = Planner.plan(cmd("timing belt changed 8 years ago")!!, ctx) as Outcome.Done
        assertEquals(listOf<Effect>(MarkServicedAt(ServiceItems.TIMING_BELT, today.minusYears(8).toEpochDay())), belt.effects)
        assertTrue(Planner.plan(cmd("oil change done 8 years ago")!!, ctx) is Outcome.Say)
        assertEquals(today.minusYears(12), ServiceDates.range(ServiceItems.COOLANT, today).start)
    }

    @Test fun `never recorded on a car past ten years, they are due by age in words and never by a count`() {
        val old = linesOn(today).filter { it.byAge }
        assertEquals(listOf(ServiceItems.COOLANT, ServiceItems.TIMING_BELT), old.map { it.item })
        assertTrue(old.all { it.daysLeft == null && it.kmLeft == null && it.state == DueState.Unknown })
        assertTrue("nine years old", linesOn(LocalDate.of(2024, 6, 1)).none { it.byAge })
        assertTrue("recorded", linesOn(today, *changed).none { it.byAge })
        assertTrue(say.report(linesOn(today)).startsWith("The coolant and timing belt are due by age if never changed. Check the manual."))
        val first = ServiceStages.next(linesOn(today), emptyMap())
        assertEquals("Service reminder: the coolant and timing belt are due by age if never changed. Check the manual.", say.reminder(first.news))
        assertNull("once, not every morning", say.reminder(ServiceStages.next(linesOn(today.plusDays(1)), first.told).news))
    }

    @Test fun `with only the PUC due, the hint records the PUC`() {
        val l = listOf(ServiceLine(ServiceItems.PUC, DueState.Due, daysLeft = 0))
        assertEquals("Service reminder: PUC certificate due today. Say \"got the PUC\" when you've had it done.", say.reminder(l))
        for (item in ServiceItems.ALL) for (lang in Lang.entries)
            assertEquals("$item $lang", MegCommand.MarkServiced(item), cmd(ServiceItems.sayDone(item, lang)))
    }

    @Test fun `a PUC running out is told seven times in thirty days, not thirty`() {
        var told = emptyMap<String, ServiceStage>()
        val until = today.plusDays(15)
        val puc = ServiceRecord(ServiceItems.PUC, done, untilMs = ServiceDates.noon(until, zone))
        val days = (0..29L).filter { n ->
            val news = ServiceStages.next(linesOn(today.plusDays(n), puc, *changed), told)
            told = news.told
            say.reminder(news.news) != null
        }
        assertEquals("14, 7, 3 and 1 days before, the day, then weekly", listOf(1L, 8, 12, 14, 15, 22, 29), days)
    }

    @Test fun `by distance it is told at 500, 100, due and each 500 over, and a new record starts again`() {
        var told = emptyMap<String, ServiceStage>()
        fun news(km: Int): Boolean {
            val state = if (km <= 0) DueState.Due else if (km <= 500) DueState.Soon else DueState.Ok
            val n = ServiceStages.next(listOf(ServiceLine(ServiceItems.TYRES, state, kmLeft = km)), told)
            told = n.told
            return n.news.isNotEmpty()
        }
        val heard = listOf(900, 480, 300, 90, 20, 110, 0, -200, -499, -500, -700, -1_000).filter(::news)
        assertEquals("a reading that jumps back is not news", listOf(480, 90, 0, -500, -1_000), heard)
        assertEquals(false, news(9_800))                       // rotated
        assertEquals(true, news(450))
    }

    @Test fun `stored stages are read back, and rubbish is not`() {
        assertEquals(ServiceStage(5, 2), ServiceStage.of(ServiceStage(5, 2).code()))
        listOf("", "5", "a:b", "-1:2", "1:2:3").forEach { assertNull(it, ServiceStage.of(it)) }
    }
}
