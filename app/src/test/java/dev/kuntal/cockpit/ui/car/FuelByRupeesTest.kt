package dev.kuntal.cockpit.ui.car

import dev.kuntal.cockpit.ui.screens.litresFor
import dev.kuntal.cockpit.ui.screens.loggedNotice
import dev.kuntal.cockpit.ui.screens.stepLitres
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Night review C7: what a fill bought by rupees comes to, and the litres stepper from a fraction. */
class FuelByRupeesTest {
    @Test fun twoThousandRupeesAt105IsAbout19Litres() {
        assertEquals(19.0, litresFor(2_000, 105.0)!!, 0.001)
        assertEquals(29.5, litresFor(3_150, 3_200 / 30.0)!!, 0.001)
        assertNull("nothing paid is no fill", litresFor(0, 105.0))
    }

    @Test fun fromAFractionTheStepperGoesToTheWholeLitre() {
        assertEquals(19.0, stepLitres(18.9, +1), 0.0)
        assertEquals(18.0, stepLitres(18.9, -1), 0.0)
        assertEquals(31.0, stepLitres(30.0, +1), 0.0)
        assertEquals("Logged 18.9 L for \u20B92,000", loggedNotice(18.9, 2_000))
    }
}
