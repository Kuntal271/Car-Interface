package dev.kuntal.cockpit.data

import dev.kuntal.cockpit.ui.screens.DriveExtras
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

/** The Boost face's list of 0-100 runs: a run keeps its number when older ones are let go, and its day is the calendar's. */
class RunLabelTest {
    private var day = LocalDate.of(2026, 12, 24)

    @Test fun theFifthRunIsRunFive() {
        val x = DriveExtras(today = { day })
        for (s in listOf(12.6, 12.8, 12.5, 12.3, 12.1)) x.finished(s)
        assertEquals(listOf("Run 5 \u00B7 today", "Run 4 \u00B7 today", "Run 3 \u00B7 today", "Run 2 \u00B7 today"), x.runs.map { it.label(day) })
        assertEquals(12.1, x.runs.first().seconds, 0.0)
    }

    @Test fun aRunFromBeforeMidnightIsYesterdays() {
        val x = DriveExtras(today = { day })
        x.finished(12.6)                                      // at 23:50
        day = day.plusDays(1)                                 // at 00:10, on a unit that slept instead of shutting down
        x.finished(12.4)
        assertEquals(listOf("Run 2 \u00B7 today", "Run 1 \u00B7 yesterday"), x.runs.map { it.label(day) })
        assertEquals("Run 1 \u00B7 3 days ago", x.runs.last().label(day.plusDays(2)))
    }

    @Test fun aClockSetLaterMakesNoAbsurdDays() {
        val run = Run(12.6, 1, LocalDate.of(1970, 1, 1))      // made before the unit had the time from the satellites
        assertEquals("Run 1 \u00B7 earlier", run.label(day))
        assertEquals("Run 1 \u00B7 today", Run(12.6, 1, day.plusDays(1)).label(day))
    }
}
