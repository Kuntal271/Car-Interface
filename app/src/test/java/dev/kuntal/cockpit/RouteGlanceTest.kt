package dev.kuntal.cockpit

import org.junit.Assert.assertEquals
import org.junit.Test

/** Home's minutes are asked at every fix, and working them out goes through every drive kept. */
class RouteGlanceTest {
    @Test fun theTimeIsWorkedOutOnceAMinute() {
        var asked = 0
        val t = MinuteTime { asked++; it * 1.6 }
        assertEquals(1_920.0, t.of(1_200.0), 1e-9)
        for (s in 1_259 downTo 1_200) t.of(s.toDouble())
        assertEquals(1, asked)
        t.of(1_199.0)
        assertEquals(2, asked)
    }
}
