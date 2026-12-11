package dev.kuntal.cockpit.vehicle

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** Stress review: mode 03 / 07 replies from a hostile or broken adapter. */
class DtcHostileTest {
    private val code = Regex("[PCBU][0-3][0-9A-F]{3}")

    @Test fun oddHexCountsAreSkippedNotMisaligned() {
        assertNull(DtcParser.parse("03", "43 02 01 33 01 7"))
        assertNull(DtcParser.parse("03", "00C\r0: 43 05 01 33 01 71\r1: 02 99 04 56 C1 00 A"))
        // one damaged ECU line does not hide the healthy ECU's answer
        assertEquals(listOf("P0133"), DtcParser.parse("03", "43 01 01 33\r43 01 01 7"))
    }

    @Test fun noDataVariantsAndErrorsMixedIn() {
        assertEquals(emptyList<String>(), DtcParser.parse("03", "no data\r\r>"))
        assertEquals(emptyList<String>(), DtcParser.parse("03", "BUS INIT: ...OK\rNO DATA"))
        assertEquals(listOf("P0133"), DtcParser.parse("03", "NO DATA\r43 01 01 33"))
        assertNull(DtcParser.parse("03", "STOPPED"))
        assertNull(DtcParser.parse("03", "7F 03 11"))                    // negative response: not an answer, not "no codes"
        assertNull(DtcParser.parse("03", ""))
        assertNull(DtcParser.parse("03", "\u0000\u0000\u0000"))
    }

    @Test fun paddingAndAllOnesAreHandled() {
        assertEquals(emptyList<String>(), DtcParser.parse("03", "43 03 00 00 00 00 00 00"))
        // 0xFFFF is a legal bit pattern (U3FFF); it must at least be a well-formed code, never a crash
        val ff = DtcParser.parse("03", "43 01 FF FF")!!
        assertEquals(listOf("U3FFF"), ff)
    }

    @Test fun aMultiFrameReplyWithAMissingContinuationTakesWhatArrived() {
        val raw = "00C\r0: 43 05 01 33 01 71\r"
        assertEquals(listOf("P0133", "P0171"), DtcParser.parse("03", raw))
        // continuation lines out of order or repeated are still bounded by the byte count
        val dup = "00A\r0: 43 04 01 33 01 71\r1: 02 99 04 56 00 00 00\r1: 02 99 04 56 00 00 00"
        assertEquals(listOf("P0133", "P0171", "P0299", "P0456"), DtcParser.parse("03", dup))
    }

    @Test fun hundredsOfCodesAreCappedAndFast() {
        // 0xFF codes claimed, four multi-frame ECUs worth of continuation lines (the 8 KiB reply cap of the transport is the real bound)
        val sb = StringBuilder()
        repeat(4) { ecu ->
            sb.append("200\r")
            val bytes = ArrayList<Int>().apply { add(0x43); add(0xFF); for (i in 0 until 255) { add((ecu shl 4) or (i shr 8)); add(i and 0xFF) } }
            bytes.chunked(7).forEachIndexed { k, c -> sb.append("%X:".format(k % 16)).append(c.joinToString(" ") { "%02X".format(it) }).append('\r') }
        }
        val t0 = System.nanoTime()
        val got = DtcParser.parse("03", sb.toString())!!
        val ms = (System.nanoTime() - t0) / 1_000_000
        assertEquals(64, got.size)
        assertTrue(got.all { code.matches(it) })
        assertTrue("parse took $ms ms", ms < 1_000)
    }

    @Test fun fuzzNeverThrowsAndOnlyReturnsWellFormedCodes() {
        val rnd = Random(5)
        val alphabet = "0123456789ABCDEFabcdef :\r\n>NODATA?\u0000ÿ43"
        repeat(20_000) {
            val raw = String(CharArray(rnd.nextInt(0, 120)) { alphabet[rnd.nextInt(alphabet.length)] })
            for (mode in listOf("03", "07")) {
                val got = DtcParser.parse(mode, raw)
                got?.forEach { c -> assertTrue("$raw -> $c", code.matches(c)) }
                assertTrue((got?.size ?: 0) <= 64)
            }
        }
    }
}
