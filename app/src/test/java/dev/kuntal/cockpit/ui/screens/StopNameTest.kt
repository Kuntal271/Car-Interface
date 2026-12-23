package dev.kuntal.cockpit.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Test

/** A stop's chip shows the place, not its address: three long names were cut to "Bharat Petroleum, 10…". */
class StopNameTest {
    @Test fun theNameUpToTheFirstComma() {
        assertEquals("Bharat Petroleum", stopName("Bharat Petroleum, 100 Feet Road, Indiranagar"))
        assertEquals("Cubbon Park", stopName("  Cubbon Park , Kasturba Road"))
    }

    @Test fun aNameWithoutAPlaceBeforeItsCommaIsKeptWhole() {
        assertEquals("Indiranagar", stopName("Indiranagar"))
        assertEquals(", 12th Main", stopName(", 12th Main"))
        assertEquals("", stopName(""))
    }
}
