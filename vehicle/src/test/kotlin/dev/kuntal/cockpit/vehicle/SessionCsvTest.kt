package dev.kuntal.cockpit.vehicle

import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionCsvTest {
    @Test fun headerFollowsTheSampleFieldsInDeclarationOrder() {
        val fields = VehicleSample::class.java.declaredFields.map { it.name }.filter { it in SessionCsv.COLUMNS }
        assertEquals(SessionCsv.COLUMNS, fields)
        assertEquals(SessionCsv.COLUMNS.size, VehicleSample::class.java.declaredFields.count { !it.isSynthetic && it.name != "Companion" })
    }

    @Test fun aDriveCycleRoundTripsExactly() {
        val drive = (0 until 600).map { DriveCycle.at(it * 50L) }
        val back = SessionCsv.read(SessionCsv.write(drive).lineSequence())
        assertEquals(drive, back)
    }

    @Test fun nullsAreEmptyCells() {
        val s = VehicleSample(tsMs = 5, rpm = 800.0, batteryV = 12.6)
        assertEquals("5,800,,,,,,,,,,,12.6", SessionCsv.line(s))
        assertEquals(s, SessionCsv.parse(SessionCsv.line(s)))
    }

    @Test fun headerBlankCutOffAndHostileLinesAreSkipped() {
        assertNull(SessionCsv.parse(SessionCsv.HEADER)); assertNull(SessionCsv.parse(""))
        assertNull(SessionCsv.parse("12,800,50"))                         // cut off mid-recording
        assertNull(SessionCsv.parse("12,NaN,,,,,,,,,,,"))
        assertNull(SessionCsv.parse("12,Infinity,,,,,,,,,,,"))
        assertNull(SessionCsv.parse("x,1,,,,,,,,,,,"))
        val text = SessionCsv.HEADER + "\n1,800,,,,,,,,,,,\n12,8\n2,900,,,,,,,,,,,\n"
        assertEquals(listOf(800.0, 900.0), SessionCsv.read(text.lineSequence()).map { it.rpm })
    }

    @Test fun replayKeepsTheOriginalSpacingCapsGapsAndRestamps() = runTest {
        val rec = listOf(VehicleSample(1_000, rpm = 1.0), VehicleSample(1_100, rpm = 2.0), VehicleSample(9_000, rpm = 3.0))
        val waits = mutableListOf<Long>()
        var clock = 500L
        val out = ReplaySource(rec, speedFactor = 2.0, loop = false, now = { clock++ }, maxGapMs = 2_000, sleep = { waits += it }).samples().toList()
        assertEquals(listOf(1.0, 2.0, 3.0), out.map { it.rpm })
        assertEquals(listOf(50L, 1_000L), waits)                         // 100 ms at 2x, the 7.9 s pause capped at 2 s at 2x
        assertEquals(listOf(500L, 501L, 502L), out.map { it.tsMs })
    }

    @Test fun replayLoopsAndAnEmptyRecordingEndsAtOnce() = runTest {
        val rec = listOf(VehicleSample(0, rpm = 1.0), VehicleSample(10, rpm = 2.0))
        assertEquals(listOf(1.0, 2.0, 1.0, 2.0, 1.0), ReplaySource(rec, sleep = {}).samples().take(5).toList().map { it.rpm })
        assertTrue(ReplaySource(emptyList(), sleep = {}).samples().toList().isEmpty())
    }
}
