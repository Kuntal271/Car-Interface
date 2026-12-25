package dev.kuntal.cockpit.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

/** Night review L20: the start-up screen greets the fixed days, and nothing else, never on an unknown date. */
class GreetingsTest {
    @Test fun theFixedDays() {
        assertEquals("Merry Christmas", Greetings.of(LocalDate.of(2026, 12, 25)))
        assertEquals("Happy New Year", Greetings.of(LocalDate.of(2027, 1, 1)))
        assertEquals("Happy Republic Day", Greetings.of(LocalDate.of(2027, 1, 26)))
        assertEquals("Happy Independence Day", Greetings.of(LocalDate.of(2027, 8, 15)))
    }

    @Test fun anyOtherDayOrNoDateHasNone() {
        assertNull(Greetings.of(LocalDate.of(2026, 12, 24)))
        assertNull(Greetings.of(LocalDate.of(2027, 3, 14)))
        assertNull(Greetings.of(null))
    }
}
