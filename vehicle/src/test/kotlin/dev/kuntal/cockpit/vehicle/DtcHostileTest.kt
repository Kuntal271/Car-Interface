package dev.kuntal.cockpit.vehicle

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    // ---- STRESS-15: the multi-frame answers of two ECUs interleaved on the bus were stitched into one ----
    // engine 7E8: 10 codes' worth (P0133 P0171 P0299 P0456); transmission 7E9: P0700 P0715 P0720 P0730
    private val ecm = listOf("7E8 10 0A 43 04 01 33 01 71", "7E8 21 02 99 04 56 00 00 00")
    private val tcm = listOf("7E9 10 0A 43 04 07 00 07 15", "7E9 21 07 20 07 30 00 00 00")

    @Test fun interleavedMultiFrameAnswersAreReassembledPerSender() {
        val want = listOf("P0133", "P0171", "P0299", "P0456", "P0700", "P0715", "P0720", "P0730")
        val interleavings = listOf(
            listOf(ecm[0], tcm[0], ecm[1], tcm[1]), listOf(ecm[0], tcm[0], tcm[1], ecm[1]), listOf(tcm[0], ecm[0], ecm[1], tcm[1]),
            ecm + tcm,
        )
        for (lines in interleavings) assertEquals(lines.toString(), want.toSet(), DtcParser.parse("03", lines.joinToString("\r"))!!.toSet())
        // 29-bit headers and a single-frame ECU in the middle
        val long = listOf("18DAF110 10 0A 43 04 01 33 01 71", "7EA 04 43 01 C1 00", "18DAF110 21 02 99 04 56 00 00 00")
        assertEquals(setOf("P0133", "P0171", "P0299", "P0456", "U0100"), DtcParser.parse("03", long.joinToString("\r"))!!.toSet())
    }

    @Test fun aSequenceGapDropsThatSendersMessageNotTheOthers() {
        // 7E8's consecutive frame says index 2 where 1 was due: a frame went missing, its bytes would shift every code after it
        val gap = listOf(ecm[0], tcm[0], "7E8 22 02 99 04 56 00 00 00", tcm[1])
        assertEquals(listOf("P0700", "P0715", "P0720", "P0730"), DtcParser.parse("03", gap.joinToString("\r")))
        // only a broken message: no answer at all, which is "not read", never "no codes"
        assertNull(DtcParser.parse("03", listOf(ecm[0], "7E8 23 02 99 04 56 00 00 00").joinToString("\r")))
        // a new first frame from the same sender restarts its message: the abandoned half is not glued to the new one
        val restart = listOf("7E8 10 0A 43 04 0F FF 0F FF", ecm[0], ecm[1])
        assertEquals(listOf("P0133", "P0171", "P0299", "P0456"), DtcParser.parse("03", restart.joinToString("\r")))
    }

    @Test fun headerlessInterleavedFramesAreDroppedNotStitched() {
        // without headers two ECUs' frames cannot be told apart: "00A 0: 00A 0: 1: 1:" used to mix both answers into one
        val mixed = "00A\r0: 43 04 01 33 01 71\r00A\r0: 43 04 07 00 07 15\r1: 02 99 04 56 00 00 00\r1: 07 20 07 30 00 00 00"
        assertNull(DtcParser.parse("03", mixed))
        // a single-frame ECU after them is still read
        assertEquals(listOf("U0100"), DtcParser.parse("03", "$mixed\r43 01 C1 00"))
        // an index out of order in a headerless message drops it too
        assertNull(DtcParser.parse("03", "00A\r0: 43 04 01 33 01 71\r2: 02 99 04 56 00 00 00"))
    }

    // ---- STRESS-16: a second fault read started while one was running took the other's replies ----
    /** An adapter with real header state whose fault memory changes on every read ("generation" n: stored P0n00, pending P0n01). */
    private class ChangingCar : Transport {
        val sent = mutableListOf<String>()
        var headers = false
        private var generation = 0
        override suspend fun open() {}
        override suspend fun close() {}
        override suspend fun exchange(cmd: String): String {
            sent += cmd
            kotlinx.coroutines.delay(10)                      // the bus takes time: another coroutine gets to run in between
            return when (cmd) {
                "ATH1" -> { headers = true; generation++; "OK" }
                "ATH0" -> { headers = false; "OK" }
                "03" -> "7E8 04 43 01 0$generation 00"
                "07" -> "7E8 04 47 01 0$generation 01"
                else -> "NO DATA"
            }
        }
    }

    @Test fun twoFaultReadsAtOnceAreSerialisedAndNeverMixed() = kotlinx.coroutines.test.runTest {
        val car = ChangingCar()
        val client = ElmClient(car)
        val reports = (1..4).map { async { client.readFaults() } }.awaitAll()
        for (r in reports) {
            val gen = r.stored!!.single().substring(2, 3)
            assertEquals("stored and pending from the same read: $r", "P0${gen}01", r.pending!!.single())
        }
        assertEquals("every read saw its own generation", 4, reports.map { it.stored }.toSet().size)
        assertEquals("one read after the other", List(4) { listOf("ATH1", "03", "07", "ATH0") }.flatten(), car.sent)
        assertFalse("headers are off again for mode 01 polling", car.headers)
    }

    @Test fun aFailedFaultReadStillTurnsHeadersOff() = kotlinx.coroutines.test.runTest {
        val car = object : Transport {
            val sent = mutableListOf<String>()
            override suspend fun open() {}
            override suspend fun close() {}
            override suspend fun exchange(cmd: String): String { sent += cmd; if (cmd == "07") throw java.io.IOException("timeout"); return "OK" }
        }
        assertTrue(runCatching { ElmClient(car).readFaults() }.exceptionOrNull() is java.io.IOException)
        assertEquals(listOf("ATH1", "03", "07", "ATH0"), car.sent)
    }
}
