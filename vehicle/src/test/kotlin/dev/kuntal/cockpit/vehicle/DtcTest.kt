package dev.kuntal.cockpit.vehicle

import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DtcTest {
    @Test fun decodesTheFourSystemLetters() {
        assertEquals("P0133", DtcParser.code(0x01, 0x33))
        assertEquals("C0300", DtcParser.code(0x43, 0x00))
        assertEquals("B1234", DtcParser.code(0x92, 0x34))
        assertEquals("U0100", DtcParser.code(0xC1, 0x00))
        assertEquals("P2A0F", DtcParser.code(0x2A, 0x0F))
    }

    @Test fun singleFrameWithAndWithoutSpaces() {
        assertEquals(listOf("P0133", "P0171"), DtcParser.parse("03", "43 02 01 33 01 71"))
        assertEquals(listOf("P0133", "P0171"), DtcParser.parse("03", "430201330171\r\r>"))
        assertEquals(listOf("P0299"), DtcParser.parse("07", "47 01 02 99"))
    }

    @Test fun noCodesIsAnEmptyListNotNull() {
        assertEquals(emptyList<String>(), DtcParser.parse("03", "43 00"))
        assertEquals(emptyList<String>(), DtcParser.parse("03", "NO DATA"))
        assertEquals(emptyList<String>(), DtcParser.parse("07", "SEARCHING...\rNO DATA\r"))
    }

    @Test fun multiFrameIsJoinedAndTrimmedToItsByteCount() {
        val raw = "00C\r0: 43 05 01 33 01 71\r1: 02 99 04 56 C1 00 AA\r"
        assertEquals(listOf("P0133", "P0171", "P0299", "P0456", "U0100"), DtcParser.parse("03", raw))
    }

    @Test fun severalEcusAreMergedWithoutDuplicates() {
        assertEquals(listOf("P0133", "U0100"), DtcParser.parse("03", "43 01 01 33\r43 02 C1 00 01 33"))
    }

    @Test fun garbageAndErrorsAreNullAndTheWrongModeIsIgnored() {
        assertNull(DtcParser.parse("03", "CAN ERROR"))
        assertNull(DtcParser.parse("03", "?"))
        assertNull(DtcParser.parse("03", "43 0Z 01"))
        assertNull(DtcParser.parse("03", "47 01 01 33"))          // a pending reply to a stored request is not an answer
        assertNull(DtcParser.parse("04", "44"))
    }

    @Test fun aCountLargerThanThePayloadTakesWhatIsThere() {
        assertEquals(listOf("P0133"), DtcParser.parse("03", "43 09 01 33 01"))
    }

    @Test fun paddingZerosAreNotCodes() {
        assertEquals(listOf("P0133"), DtcParser.parse("03", "43 03 01 33 00 00 00 00"))
    }

    @Test fun aLiveSessionReportsFaultsAndStillSendsOnlyAllowedCommands() = runTest {
        val t = FakeTransport(mapOf(
            "0100" to "41 00 BE 3F A8 13", "0120" to "41 20 00 00 00 00", "010C" to "41 0C 1A F8", "010D" to "41 0D 32",
            "03" to "43 01 02 99", "07" to "NO DATA",
        ))
        val got = mutableListOf<FaultReport>()
        var clock = 0L
        ElmClient(t, now = { clock += 100; clock }, minCycleMs = 0, onFaults = { got += it }, faultPeriodMs = 1_000).samples().take(30).toList()
        assertTrue("read at connect and again later: ${got.size}", got.size >= 2)
        assertEquals(listOf("P0299"), got[0].stored); assertEquals(emptyList<String>(), got[0].pending)
        assertTrue(t.sent.all { CommandGuard.isAllowed(it) })
        assertTrue("never clears codes", "04" !in t.sent)
    }

    @Test fun withoutACallbackTheSessionNeverAsksForFaults() = runTest {
        val t = FakeTransport(mapOf("0100" to "41 00 BE 3F A8 13", "0120" to "41 20 00 00 00 00", "010C" to "41 0C 1A F8"))
        ElmClient(t, now = { 1L }).samples().take(3).toList()
        assertTrue(t.sent.none { it == "03" || it == "07" })
    }
}
