package dev.kuntal.cockpit.voice

import dev.kuntal.cockpit.voice.core.LocalGrammar
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Backlog 7: the reminders' settings by voice reach the settings the rule reads, now that their rows are built. "Remind me when I go
 * over 80" does not yet (the grammar gives nothing): sent to team meg, who own the grammar.
 */
class DriveReminderWordsTest {
    private fun cmd(s: String) = LocalGrammar.parse(s)?.command?.toString()

    @Test fun theDriversWordsReachTheReminders() {
        val said = listOf(
            "speed reminder 100", "speed reminder off", "break reminder off", "break reminder 3 hours",
            "turn off the break reminder",
        )
        val heard = said.associateWith { cmd(it) }
        assertEquals(emptyMap<String, String?>(), heard.filterValues { it == null || "Reminder" !in it && "reminder" !in it })
    }
}
