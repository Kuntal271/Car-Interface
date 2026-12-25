package dev.kuntal.cockpit.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Night findings S4 and S17: one range everywhere. The low-fuel banner gives the figure Meg and Cruise give, rounded to 5 km. */
class OneRangeTest {
    @Test fun theBannerSaysAboutHowFarIsLeftWithTheLoggedMileage() {
        val q = OverlayQueue()
        OverlayWatch(q).fuel(9.0, 0, kmPerL = 11.0)                   // 9 % of 45 L at 11 km/L = 44.6 km
        assertEquals(Overlay.LowFuel(9, 45), q.shown(0).single())
    }

    @Test fun withoutAMileageNoInventedFigure() {
        val q = OverlayQueue()
        OverlayWatch(q).fuel(9.0, 0)
        assertNull((q.shown(0).single() as Overlay.LowFuel).rangeKm)
    }

    @Test fun homesRangeIsMegsAndCruises() {
        // what Home now draws (FuelEstimate.range with the log's mileage) is the very figure Meg's car facts and Cruise use
        assertEquals(307, Math.round(FuelEstimate.range(62.0, 11.0)!!.km).toInt())
        assertNull("no mileage known: a dash, never 6.6 km per percent", FuelEstimate.range(62.0, null))
    }
}
