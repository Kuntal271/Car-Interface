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

    // ---- qa-drive round 6: 59, 60 and the pad ---------------------------------------------------------------------------------

    private fun f(day: Int, odo: Int?, litres: Double = 30.0, demo: Boolean = false) = FuelFill(day.toLong() + 1, day * day.toLong() + day * 86_400_000L, litres, 3_200, odo, demo = demo)

    /** 59: 58,290 typed for 53,290 is 5,450 km on 30 L: asked, not kept in silence. */
    @Test fun moreKmThanTheFuelSinceCouldDriveIsAskedAbout() {
        val before = OdoRule.before(listOf(f(0, 52_840)), newLitres = 30.0)
        assertTrue(OdoForm.save(58_290, before, null, SpeedUnit.KMH) is OdoSave.Ask)
        assertEquals("450 km on 30 L is a car", OdoSave.Store(53_290), OdoForm.save(53_290, before, null, SpeedUnit.KMH))
        assertEquals("a fill without a reading in between counts its litres", 60.0, OdoRule.before(listOf(f(0, 52_840), f(1, null)), 30.0).litresSince, 0.01)
    }

    /** 60: one wrong reading kept; the next right one is asked about, not refused, and the mileage comes back from the right pairs. */
    @Test fun aRightReadingCanWinOverAMistypedOneKept() {
        val fills = listOf(f(0, 52_840), f(7, 58_290))
        val before = OdoRule.before(fills, 30.0)
        assertTrue("the last reading looked wrong", before.doubtful)
        val r = OdoForm.save(53_740, before, null, SpeedUnit.KMH)
        assertTrue("$r", r is OdoSave.Ask)
        assertEquals("Save again keeps it", OdoSave.Store(53_740), OdoForm.save(53_740, before, 53_740, SpeedUnit.KMH))
        val right = OdoRule.before(listOf(f(0, 52_840), f(7, 53_290)), 30.0)
        val low = OdoForm.save(53_000, right, null, SpeedUnit.KMH)
        assertTrue("below a reading that looked right: refused, with the way out: $low", low is OdoSave.Refuse && "Delete last" in low.says)
    }

    @Test fun theDemosFillsAreNoReference() {
        assertEquals(null, OdoRule.last(listOf(f(0, 48_214, demo = true))))
        assertEquals(30.0, OdoRule.before(listOf(f(0, 52_840), f(1, null, demo = true)), 30.0).litresSince, 0.01)
    }

    @Test fun thePadsFirstDigitReplacesTheReadingItOpenedWith() {
        assertEquals("5", OdoForm.key("52840", '5', fresh = true))
        assertEquals("back edits it", "5284", OdoForm.key("52840", OdoForm.BACK, fresh = true))
        assertEquals("then it types on", "528405", OdoForm.key("52840", '5', fresh = false))
    }
}
