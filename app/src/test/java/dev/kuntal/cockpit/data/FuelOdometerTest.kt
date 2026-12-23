package dev.kuntal.cockpit.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The odometer in the fuel form: one rule with the voice ([OdoRule]), what Save does with it, and which mileage it makes. */
class FuelOdometerTest {
    private val day = 86_400_000L

    @Test fun lowerThanTheLastFillIsRefusedInWords() {
        val r = OdoForm.save(52_000, lastKm = 52_840, confirmed = null, u = SpeedUnit.KMH)
        assertTrue("$r", r is OdoSave.Refuse && "52,840 km" in r.says)
    }

    @Test fun aJumpThatCannotBeTrueIsAskedThenKept() {
        val ask = OdoForm.save(82_840, lastKm = 52_840, confirmed = null, u = SpeedUnit.KMH)
        assertTrue("$ask", ask is OdoSave.Ask && "30,000 km" in (ask as OdoSave.Ask).says)
        assertEquals("Save again keeps it", OdoSave.Store(82_840), OdoForm.save(82_840, 52_840, confirmed = 82_840, u = SpeedUnit.KMH))
        assertTrue("a different reading is asked again", OdoForm.save(82_850, 52_840, confirmed = 82_840, u = SpeedUnit.KMH) is OdoSave.Ask)
    }

    @Test fun leftOutAndOrdinaryReadingsAreStored() {
        assertEquals(OdoSave.Store(null), OdoForm.save(null, 52_840, null, SpeedUnit.KMH))
        assertEquals(OdoSave.Store(53_300), OdoForm.save(53_300, 52_840, null, SpeedUnit.KMH))
        assertEquals("the first one ever", OdoSave.Store(52_840), OdoForm.save(52_840, null, null, SpeedUnit.KMH))
        assertTrue(OdoForm.save(5, null, null, SpeedUnit.KMH) is OdoSave.Refuse)
    }

    @Test fun inMilesTheFormSpeaksMiles() {
        assertEquals("10 mi a tap", 16, OdoForm.stepKm(SpeedUnit.MPH))
        val r = OdoForm.save(52_000, 52_840, null, SpeedUnit.MPH)
        assertTrue("$r", r is OdoSave.Refuse && "32,833 mi" in r.says)
    }

    @Test fun theLastReadingIsTheNewestFillsWithOne() {
        val fills = listOf(FuelFill(1, 1 * day, 30.0, null, 50_000), FuelFill(2, 2 * day, 30.0, null, 50_400), FuelFill(3, 3 * day, 20.0, null, null))
        assertEquals(50_400, OdoRule.last(fills))
        assertNull(OdoRule.last(listOf(FuelFill(1, day, 30.0, null, null))))
    }

    /** Lite with the app closed recorded 120 km of the 600 driven: the odometers give the true mileage, and the screen says so. */
    @Test fun twoFillsWithOdometersMakeTheMileageAndSaySo() {
        val trips = listOf(TripRecord(1, day + 1_000, day + 2_000, 120.0, 40.0, 80.0, null, null, emptyList(), emptyList()))
        val withOdo = listOf(FuelFill(1, day, 40.0, null, 50_000), FuelFill(2, 2 * day, 40.0, null, 50_600))
        val s = FuelStats.of(withOdo, trips, 3 * day)
        assertEquals(15.0, s.kmPerL!!, 0.01)
        assertEquals(MileageFrom.Odometer, s.from)
        val without = withOdo.map { it.copy(odoKm = null) }
        assertEquals("today's way: the trips", MileageFrom.Trips, FuelStats.of(without, trips, 3 * day).from)
        val mixed = listOf(FuelFill(1, day, 40.0, null, 50_000), FuelFill(2, 2 * day, 40.0, null, null))
        assertEquals("one with, one without: the trips", MileageFrom.Trips, FuelStats.of(mixed, trips, 3 * day).from)
    }

    @Test fun theVoiceRangeIsTheFormsRange() {
        assertEquals(OdoCheck.OutOfRange, OdoRule.check(OdoRule.MIN_KM - 1, null))
        assertEquals(OdoCheck.Ok, OdoRule.check(OdoRule.MAX_KM, null))
    }

    @Test fun theNumberPadTypesSevenDigitsAtMostWithABackKey() {
        var d = ""
        for (k in "052840") d = OdoForm.key(d, k)
        assertEquals("no leading zero", "52840", d)
        assertEquals("52,840", OdoForm.typedShown(d))
        d = OdoForm.key(d, OdoForm.BACK)
        assertEquals("5284", d)
        for (k in "99999") d = OdoForm.key(d, k)
        assertEquals("7 digits at most", "5284999", d)
        assertEquals(5_284_999, OdoForm.typedKm(d, SpeedUnit.KMH))
        assertTrue("and the rule refuses it on Save", OdoForm.save(OdoForm.typedKm(d, SpeedUnit.KMH), null, null, SpeedUnit.KMH) is OdoSave.Refuse)
        assertNull(OdoForm.typedKm("", SpeedUnit.KMH))
    }

    @Test fun inMilesThePadTypesMiles() {
        assertEquals(80_467, OdoForm.typedKm("50000", SpeedUnit.MPH))
        assertEquals("50000", OdoForm.digitsOf(80_467, SpeedUnit.MPH))
    }
}
