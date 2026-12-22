package dev.kuntal.cockpit.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Test

/** Cockpit Lite's Home header (design's review): a quiet greeting by the hour instead of "No GPS yet · Trip A 0.0 km" again. */
class LiteGreetingTest {
    @Test fun byTheHour() {
        assertEquals("Good morning", HomeParts.greeting(5))
        assertEquals("Good morning", HomeParts.greeting(11))
        assertEquals("Good afternoon", HomeParts.greeting(12))
        assertEquals("Good evening", HomeParts.greeting(17))
        assertEquals("Good evening", HomeParts.greeting(22))
        assertEquals("Drive safe tonight", HomeParts.greeting(23))
        assertEquals("Drive safe tonight", HomeParts.greeting(2))
    }
}
