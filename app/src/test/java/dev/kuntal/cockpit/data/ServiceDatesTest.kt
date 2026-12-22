package dev.kuntal.cockpit.data

import dev.kuntal.cockpit.voice.core.DueState
import dev.kuntal.cockpit.voice.core.ServiceItems
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.LocalDate
import java.time.ZoneId

/** Item 2, the data: a service dated as it really was, and an insurance or PUC paper by the day it runs out. */
class ServiceDatesTest {
    @get:Rule val dir = TemporaryFolder()
    private val zone = ZoneId.of("Asia/Kolkata")
    private val today = LocalDate.of(2026, 12, 22)
    private val now = ServiceDates.noon(today, zone)

    @Test fun `a job is dated on the day set, never in the future, and keeps the odometer only for today`() {
        val past = ServiceDates.record(ServiceItems.OIL, LocalDate.of(2026, 10, 1), today, zone, odoKm = 48_000)
        assertEquals(ServiceDates.noon(LocalDate.of(2026, 10, 1), zone), past.doneMs)
        assertNull("the odometer that day is not known", past.odoKm)
        val ahead = ServiceDates.record(ServiceItems.OIL, today.plusDays(9), today, zone, odoKm = 48_000)
        assertEquals("a date ahead is today", now, ahead.doneMs)
        assertEquals(48_000, ahead.odoKm)
    }

    @Test fun `insurance set by the day it runs out is due on that day, ahead or gone`() {
        val r = ServiceDates.record(ServiceItems.INSURANCE, LocalDate.of(2027, 3, 15), today, zone, null)
        val line = ServiceDue.line(r, null, emptyList(), now, zone)
        assertEquals(83, line.daysLeft)                                            // 22 Dec 2026 to 15 Mar 2027
        val lapsed = ServiceDates.record(ServiceItems.PUC, LocalDate.of(2026, 11, 22), today, zone, null)
        val l2 = ServiceDue.line(lapsed, null, emptyList(), now, zone)
        assertEquals(-30, l2.daysLeft); assertEquals(DueState.Due, l2.state)
    }

    @Test fun `the picker's range stops a job at today and lets a paper run two years either way`() {
        assertEquals(today, ServiceDates.range(ServiceItems.BRAKES, today).endInclusive)
        assertEquals(today.plusYears(2), ServiceDates.range(ServiceItems.PUC, today).endInclusive)
        assertEquals(today.minusYears(5), ServiceDates.clamp(ServiceItems.OIL, LocalDate.of(1990, 1, 1), today))
    }

    @Test fun `records saved by the old version still load, and the new field survives the file`() {
        val f = dir.newFile("service.tsv")
        f.writeText("oil\t1765000000000\t48000\ninsurance\t1765000000000\t-\n")              // three columns: the old format
        val old = FileServiceLog(f).all().associateBy { it.item }
        assertEquals(48_000, old.getValue("oil").odoKm); assertNull(old.getValue("insurance").untilMs)

        val log = FileServiceLog(f)
        log.put(ServiceDates.record(ServiceItems.INSURANCE, LocalDate.of(2027, 3, 15), today, zone, null))
        val back = FileServiceLog(f).all().single { it.item == ServiceItems.INSURANCE }
        assertEquals(ServiceDates.noon(LocalDate.of(2027, 3, 15), zone), back.untilMs)
    }

    @Test fun `a runs-out date on an item that does not run out is ignored, not a due date`() {
        assertNull(FileServiceLog.decode("oil\t1765000000000\t-\t1800000000000")!!.untilMs)
    }
}
