package dev.kuntal.cockpit.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** Google's documented Maps URL for a map on the traffic layer (developers.google.com/maps/documentation/urls/get-started). */
class TrafficViewTest {
    @Test fun centredOnTheCar() = assertEquals(
        "https://www.google.com/maps/@?api=1&map_action=map&center=12.97160,77.59460&zoom=13&layer=traffic",
        TrafficView.url(LatLon(12.9716, 77.5946)),
    )

    @Test fun noFixNoCentre() {
        assertEquals("https://www.google.com/maps/@?api=1&map_action=map&zoom=13&layer=traffic", TrafficView.url(null))
        assertFalse("center" in TrafficView.url(LatLon(Double.NaN, 0.0)))
    }
}
