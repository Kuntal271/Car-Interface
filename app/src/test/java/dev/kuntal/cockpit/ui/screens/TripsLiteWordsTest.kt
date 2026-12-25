package dev.kuntal.cockpit.ui.screens

import dev.kuntal.cockpit.data.GpsWait
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Night C43: Lite's empty Trips list does not promise recording while location is not allowed, approximate or off. */
class TripsLiteWordsTest {
    @Test fun `each thing in the way is named, and only a searching GPS gets the promise`() {
        assertTrue(needsGps(GpsWait.NotAllowed).contains("not allowed"))
        assertTrue(needsGps(GpsWait.Approximate).contains("precise"))
        assertTrue(needsGps(GpsWait.SwitchedOff).contains("switched off"))
        for (w in listOf(GpsWait.NotAllowed, GpsWait.Approximate, GpsWait.SwitchedOff)) assertFalse(needsGps(w).contains("Open Cockpit when you set off"))
        assertTrue(needsGps(GpsWait.Searching).contains("Open Cockpit when you set off"))
    }
}
