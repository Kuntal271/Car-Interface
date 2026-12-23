package dev.kuntal.cockpit.monkey

import dev.kuntal.cockpit.CockpitCore
import dev.kuntal.cockpit.daily.DailyBase
import dev.kuntal.cockpit.daily.HomeDriver
import dev.kuntal.cockpit.data.FuelFill
import dev.kuntal.cockpit.data.OdoForm
import dev.kuntal.cockpit.data.OdoSave
import dev.kuntal.cockpit.data.SpeedUnit
import dev.kuntal.cockpit.data.WallClock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode

/** The fuel panel's odometer pad under fast fingers, miles, and a change of units while it is open. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class OdoPadFindingsTest : DailyBase() {
    private val fuel get() = CockpitCore.get(app).fuel
    private fun open(last: Int?): HomeDriver {
        settings { it.copy(demoData = false) }
        val at = System.currentTimeMillis() - 86_400_000L
        if (last != null) fuel.add(FuelFill(at, at, 20.0, 2_100, last))
        val d = drive("Trips")
        d.tap("Fuel log")
        assertTrue("${d.texts()}", d.waitFor { d.has("Save fill-up") })
        d.tapAt(814f + 78 + 85, 540f)                                 // the odometer's figure opens the pad
        assertTrue("the pad: ${d.texts()}", d.waitFor { d.has("Leave out") && d.has("Cancel") && d.has("7") })
        return d
    }
    private fun key(c: Char): Pair<Float, Float> {
        val i = if (c == '0') 10 else c - '1'
        return 816f + (i % 3) * 104 + 48 to 384f + (i / 3) * 72 + 32
    }

    /** Six digits typed faster than the screen draws (a slow frame on the unit): all six are there. */
    @Test fun digitsTypedWithinOneFrameAreAllKept() {
        val d = open(null)
        "528473".forEach { c -> val (x, y) = key(c); val (px, py) = d.m.px(x, y); d.m.tapPx(px, py, 0) }
        d.settle()
        assertTrue("typed 528473, the pad shows ${d.texts().filter { t -> t.any(Char::isDigit) }}", d.has("528,473"))
    }

    /** The control: a frame drawn after each digit, as fast as a hand can go, and all are there. */
    @Test fun digitsTypedAsFastAsAHandCanAreAllKept() {
        val d = open(null)
        "528473".forEach { c -> val (x, y) = key(c); d.m.tapDesign(x, y, 16); d.settle(32) }
        assertTrue("the pad shows ${d.texts().filter { t -> t.any(Char::isDigit) }}", d.has("528,473"))
        d.tap("Save fill-up"); d.settle()
        assertEquals(528_473, fuel.all().single().odoKm)
    }

    /**
     * The clock still reads 1970: the fill-up is refused, and the form must keep what was typed (it says "nothing is lost"). Runs only on
     * a machine whose clock is before 2024, so it is skipped in the gate; qa-monkey runs it with the clock moved.
     */
    @Test fun aFillUpRefusedForTheClockStaysInTheForm() {
        Assume.assumeFalse(WallClock.plausible(System.currentTimeMillis()))
        val d = open(null)
        "52847".forEach { c -> val (x, y) = key(c); d.m.tapDesign(x, y, 16); d.settle(32) }
        d.tap("Save fill-up"); d.settle()
        assertTrue("nothing was stored", fuel.all().isEmpty())
        assertTrue("the odometer typed is gone from the form: ${d.texts()}", d.has("52,847"))
    }

    /** In miles: the figure on the panel typed again (or left as the pad filled it in) is not "below the last fill-up's". */
    @Test fun inMilesTheLastReadingItselfIsNotRefused() {
        val refused = (10_000..60_000).filter { km ->
            OdoForm.save(OdoForm.typedKm(OdoForm.digitsOf(km, SpeedUnit.MPH), SpeedUnit.MPH), km, null, SpeedUnit.MPH) !is OdoSave.Store
        }
        assertEquals("of 50,001 readings, first ${refused.take(3)}", 0, refused.size)
    }

    /** The pad open at 8,000 km, "switch to miles" to Meg, then the tick: 8,000 miles would be 12,875 km. */
    @Test fun aChangeOfUnitsWhileThePadIsOpenKeepsTheReading() {
        val d = open(8_000)
        assertTrue("8,000 km: ${d.texts()}", d.has("8,000"))
        settings { it.copy(speedUnit = SpeedUnit.MPH) }
        d.settle()
        d.tap("Save fill-up"); d.settle()
        val stored = fuel.all().maxBy { it.atMs }.odoKm
        assertTrue("stored $stored km for an odometer at 8,000 km", stored == null || stored in 7_998..8_002)
    }
}
