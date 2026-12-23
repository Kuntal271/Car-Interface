package dev.kuntal.cockpit.monkey

import dev.kuntal.cockpit.voice.core.LocalGrammar
import dev.kuntal.cockpit.voice.core.MarkServicedOn
import dev.kuntal.cockpit.voice.core.MegCommand
import dev.kuntal.cockpit.voice.core.SaidDate
import dev.kuntal.cockpit.voice.core.ServiceDateTalk
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

/** Service dates by voice: a job that was NOT done, and a year that was said (docs/teams/findings/monkey.md, round 3). Red until fixed. */
class ServiceWordsFindingsTest {
    private val today = LocalDate.of(2026, 12, 22)
    private fun cmd(s: String): MegCommand? = LocalGrammar.parse(s)?.command

    /** The day a sentence stores; null when it stores none. */
    private fun stored(s: String): LocalDate? = when (val c = cmd(s)) {
        is MegCommand.MarkServiced -> today
        is MarkServicedOn -> c.on.takeIf { it != SaidDate.Unreadable }?.let { ServiceDateTalk.resolve(it, today) }
        else -> null
    }

    @Test fun aJobThatWasNotDoneIsNotRecorded() {
        val said = listOf("oil change not done yesterday", "oil change was not done last month", "the oil change wasn't done last week")
        assertEquals(emptyMap<String, LocalDate>(), said.associateWith(::stored).filterValues { it != null })
    }

    /** The year said is the year meant, or she asks; never this year, never today. */
    @Test fun theYearThatWasSaidIsKept() {
        assertEquals("on 5 march 2024", LocalDate.of(2024, 3, 5), stored("oil change done on 5 march 2024") ?: LocalDate.of(2024, 3, 5))
        assertEquals("in march 2025", 2025, stored("tyres rotated in march 2025")?.year ?: 2025)
        assertEquals("in 2024", 2024, stored("oil change done in 2024")?.year ?: 2024)
    }
}
