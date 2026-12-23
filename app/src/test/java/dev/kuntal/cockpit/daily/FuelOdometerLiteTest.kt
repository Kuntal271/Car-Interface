package dev.kuntal.cockpit.daily

import dev.kuntal.cockpit.data.FileFuelLog
import dev.kuntal.cockpit.monkey.MonkeyHarness
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import java.io.File

/**
 * Lite, an empty fuel log, through the real MainActivity: the odometer typed on the fuel panel's own number pad (no Canbox, no
 * earlier reading), at the first fill-up and the next, and the mileage then comes from the odometer. On the S24 too.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
open class FuelOdometerLiteTest : DriveWeekRig() {
    @Before fun clean() = cleanRecords()

    private val fuel get() = FileFuelLog(File(app.filesDir, "fuel.tsv"))

    /** Design coordinates: the odometer's figure (between the stepper's - and +), and the pad's keys (3 a row, 96 x 64, 8 apart). */
    private fun HomeDriver.openPad() = tapAt(814f + 78 + 85, 512f + 28)
    private fun HomeDriver.key(k: Char) {
        val i = when (k) { '<' -> 9; '0' -> 10; '=' -> 11; else -> "123456789".indexOf(k) }
        tapAt(816f + (i % 3) * 104 + 48, 384f + (i / 3) * 72 + 32)
    }
    private fun HomeDriver.type(s: String) = s.forEach { key(it) }

    @Test fun firstFillThenSecondTypedOnThePadAndTheMileageIsFromTheOdometer() {
        lite()
        val d = drive("Trips")
        d.tap("Fuel log")
        assertTrue("${d.texts()}", d.waitFor { d.has("Save fill-up") })
        assertTrue("nowhere to start: it says how: ${d.texts()}", d.has("Tap the odometer to type it, or say it to Meg"))
        d.openPad()
        assertTrue("the pad, in place: ${d.texts()}", d.has("Leave out") && d.has("Cancel") && d.has("7"))
        d.type("52840=")
        assertTrue("${d.texts()}", d.has("52,840"))
        d.tap("Save fill-up"); d.settle(1_000)
        assertEquals(listOf<Int?>(52_840), fuel.all().map { it.odoKm })

        d.openPad()
        assertTrue("it starts from the last reading: ${d.texts()}", d.has("52,840"))
        d.type("<<<<<53290=")
        d.tap("Save fill-up"); d.settle(1_000)
        assertEquals(setOf<Int?>(52_840, 53_290), fuel.all().map { it.odoKm }.toSet())
        assertTrue("450 km on 30 L, and it says from what: ${d.texts()}", d.waitFor { d.has("Mileage \u00B7 odometer") && d.has("15.0") })
    }

    @Test fun lowerTypedIsRefusedInWordsAndLeaveOutIsOneTap() {
        lite()
        val d = drive("Trips")
        d.tap("Fuel log")
        assertTrue(d.waitFor { d.has("Save fill-up") })
        d.openPad(); d.type("52840="); d.tap("Save fill-up"); d.settle(1_000)
        d.openPad(); d.type("<<<<<52000="); d.tap("Save fill-up"); d.settle(1_000)
        assertEquals("not stored", 1, fuel.all().size)
        assertTrue("${d.texts()}", d.texts().any { "52,840 km" in it && "Delete last and log it again" in it })
        assertTrue("the form keeps it: ${d.texts()}", d.has("52,000"))
        d.tap("Leave out"); d.tap("Save fill-up"); d.settle(1_000)
        assertEquals("saved without it", listOf<Int?>(null, 52_840), fuel.all().sortedByDescending { it.atMs }.map { it.odoKm })
    }
}

@Config(sdk = [30], qualifiers = MonkeyHarness.PHONE)
class FuelOdometerLitePhoneTest : FuelOdometerLiteTest()
