package dev.kuntal.cockpit.data

import dev.kuntal.cockpit.voice.core.DueState
import dev.kuntal.cockpit.voice.core.ServiceItems
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.LocalDate
import java.time.ZoneOffset

/** What is left until each service item, by the odometer or the trips, and by the date; whichever is first decides. */
class ServiceTest {
    @get:Rule val tmp = TemporaryFolder()
    private val zone = ZoneOffset.UTC
    private fun ms(y: Int, m: Int, d: Int) = LocalDate.of(y, m, d).atTime(12, 0).toInstant(zone).toEpochMilli()
    private val now = ms(2026, 12, 13)
    private fun trip(at: Long, km: Double) = TripRecord(at, at, at + 3_600_000, km, 40.0, 80.0, null, null, emptyList(), emptyList())

    @Test fun oilByTheOdometer() {
        val l = ServiceDue.line(ServiceRecord(ServiceItems.OIL, ms(2026, 6, 1), 40_000), 49_700, emptyList(), now, zone)
        assertEquals(300, l.kmLeft)
        assertEquals(DueState.Soon, l.state)
        assertEquals(170, l.daysLeft)
    }

    @Test fun withoutAnOdometerTheTripsCount() {
        val done = ms(2026, 11, 1)
        val l = ServiceDue.line(ServiceRecord(ServiceItems.TYRES, done), null, listOf(trip(ms(2026, 10, 30), 500.0), trip(ms(2026, 11, 5), 1_200.0)), now, zone)
        assertEquals(8_800, l.kmLeft)
        assertNull(l.daysLeft)                                 // tyres go by distance only
        assertEquals(DueState.Ok, l.state)
    }

    @Test fun datesDecideForPapers() {
        val puc = ServiceDue.line(ServiceRecord(ServiceItems.PUC, ms(2026, 5, 13)), null, emptyList(), now, zone)
        assertEquals(-30, puc.daysLeft); assertEquals(DueState.Due, puc.state)
        val ins = ServiceDue.line(ServiceRecord(ServiceItems.INSURANCE, ms(2025, 12, 27)), null, emptyList(), now, zone)
        assertEquals(14, ins.daysLeft); assertEquals(DueState.Soon, ins.state)
    }

    @Test fun neverRecordedIsUnknown() {
        val lines = ServiceDue.lines(emptyList(), null, emptyList(), now, zone)
        assertEquals(ServiceItems.ALL, lines.map { it.item })
        assertEquals(setOf(DueState.Unknown), lines.map { it.state }.toSet())
    }

    @Test fun demoShowsOneOfEach() {
        val d = CockpitData(true, MemoryTripStore(), nowMs = now, zone = zone)
        val lines = ServiceDue.lines(d.service.all(), 48_214, emptyList(), now, zone).associateBy { it.item }
        assertEquals(DueState.Due, lines.getValue(ServiceItems.PUC).state)
        assertEquals(DueState.Soon, lines.getValue(ServiceItems.INSURANCE).state)
        assertEquals(DueState.Soon, lines.getValue(ServiceItems.OIL).state)
        assertEquals(286, lines.getValue(ServiceItems.OIL).kmLeft)
        assertEquals(DueState.Ok, lines.getValue(ServiceItems.TYRES).state)
    }

    @Test fun theOwnersRecordReplacesTheDemoOne() {
        val real = MemoryServiceLog()
        val d = CockpitData(true, MemoryTripStore(), nowMs = now, zone = zone, realService = real)
        d.service.put(ServiceRecord(ServiceItems.PUC, now))
        val puc = d.service.all().single { it.item == ServiceItems.PUC }
        assertEquals(now, puc.doneMs); assertEquals(false, puc.demo)
        assertEquals(ServiceItems.ALL.size, d.service.all().size)
    }

    @Test fun fileKeepsTheLatestOfEachItem() {
        val f = tmp.newFile("service.tsv")
        val log = FileServiceLog(f)
        log.put(ServiceRecord(ServiceItems.OIL, 1, 100))
        log.put(ServiceRecord(ServiceItems.OIL, 2, 200))
        log.put(ServiceRecord(ServiceItems.PUC, 3))
        f.appendText("rubbish\nwarp_drive\t5\t-\n")
        val back = FileServiceLog(f).all().associateBy { it.item }
        assertEquals(setOf(ServiceItems.OIL, ServiceItems.PUC), back.keys)
        assertEquals(ServiceRecord(ServiceItems.OIL, 2, 200), back[ServiceItems.OIL])
        assertNull(back[ServiceItems.PUC]?.odoKm)
    }
}
