package dev.kuntal.cockpit.vehicle.canbox

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import kotlin.random.Random

private fun hex(s: String) = s.split(Regex("\\s+")).filter { it.isNotEmpty() }.let { p -> if (p.size == 1 && p[0].length > 2) p[0].chunked(2) else p }.map { it.toInt(16).toByte() }.toByteArray()

fun raiseFrame(type: Int, vararg data: Int): ByteArray {
    val body = byteArrayOf(type.toByte(), data.size.toByte()) + data.map { it.toByte() }.toByteArray()
    val ck = (body.sumOf { it.toInt() and 0xFF } and 0xFF) xor 0xFF
    return byteArrayOf(0x2E) + body + byteArrayOf(ck.toByte())
}

class CanboxFrameParserTest {
    private data class Golden(val name: String, val proto: CanboxProto, val raw: ByteArray, val type: Int, val data: ByteArray)

    /** The same file the Python decoder's tests read, so both parsers agree on every frame. */
    private val golden: List<Golden> by lazy {
        var d: File? = File(System.getProperty("user.dir")).absoluteFile
        while (d != null && !File(d, "settings.gradle.kts").exists()) d = d.parentFile
        File(d, "tools/canbox_golden.tsv").readLines().filter { it.isNotBlank() && !it.startsWith("#") }.map { l ->
            val c = l.split('\t')
            Golden(c[0], if (c[1] == "raise") CanboxProto.Raise else CanboxProto.Hiworld, hex(c[2]), c[3].toInt(16), hex(c[4]))
        }
    }

    @Test fun everyGoldenFrameParsesToItsTypeAndData() {
        assertTrue(golden.size >= 5)
        for (g in golden) {
            val f = CanboxFrameParser(g.proto).feed(g.raw)
            assertEquals(g.name, 1, f.size)
            assertEquals(g.name, g.type, f[0].type)
            assertTrue(g.name, f[0].data.contentEquals(g.data))
        }
    }

    @Test fun backToBackOneByteAtATimeAndWithAcksBetween() {
        val raise = golden.filter { it.proto == CanboxProto.Raise }
        val stream = raise.flatMap { it.raw.toList() + listOf(0xFF.toByte()) }.toByteArray()
        val p = CanboxFrameParser(CanboxProto.Raise)
        val got = stream.flatMap { p.feed(byteArrayOf(it)) }
        assertEquals(raise.map { it.type }, got.map { it.type })
    }

    @Test fun resyncAfterGarbageAndABadChecksum() {
        val g22 = golden.first { it.name == "xda_22" }.raw.copyOf(); g22[g22.size - 1] = (g22.last().toInt() xor 1).toByte()
        val p = CanboxFrameParser(CanboxProto.Raise)
        val got = p.feed(byteArrayOf(0x00, 0xFF.toByte(), 0x13) + g22 + golden.first { it.name == "xda_23" }.raw)
        assertEquals(listOf(0x23), got.map { it.type })
        assertTrue(p.bad >= 1)
    }

    @Test fun aHugeLengthByteDoesNotStall() {
        val got = CanboxFrameParser(CanboxProto.Raise).feed(byteArrayOf(0x2E, 0x41, 0xFF.toByte()) + golden.first { it.name == "hangup" }.raw)
        assertEquals(listOf(0x20), got.map { it.type })
    }

    @Test fun hiworldSplitHeaderAcrossChunks() {
        val raw = golden.first { it.proto == CanboxProto.Hiworld }.raw
        val p = CanboxFrameParser(CanboxProto.Hiworld)
        assertTrue(p.feed(byteArrayOf(0x99.toByte(), raw[0])).isEmpty())
        assertEquals(1, p.feed(raw.copyOfRange(1, raw.size)).size)
    }

    @Test fun randomNoiseNeverCrashesAndBufferStaysBounded() {
        val rnd = Random(7)
        val p = CanboxFrameParser(CanboxProto.Raise)
        repeat(2_000) { p.feed(ByteArray(rnd.nextInt(1, 64)) { rnd.nextInt().toByte() }) }
        assertEquals(1, p.feed(golden.first().raw).size + p.feed(ByteArray(0)).size)
    }
}

class RaiseFordTest {
    private fun read(vararg frames: ByteArray): CanboxReading {
        val p = CanboxFrameParser(CanboxProto.Raise)
        return p.feed(frames.fold(ByteArray(0)) { a, b -> a + b }).fold(CanboxReading()) { r, f -> RaiseFord.apply(r, f) }
    }

    @Test fun nothingIsKnownBeforeAFrameSaysSo() {
        val r = read()
        assertNull(r.climate); assertNull(r.doorRearLeft); assertNull(r.rearRadar); assertNull(r.outsideC)
    }

    @Test fun doorsFromTheFordBitLayout() {
        val r = read(raiseFrame(0x24, 0b0001_1000, 0))           // b4 rear left, b3 tailgate
        assertEquals(true, r.doorRearLeft); assertEquals(true, r.tailgate)
        assertEquals(false, r.doorFrontLeft); assertEquals(false, r.doorFrontRight); assertEquals(false, r.doorRearRight)
        assertEquals(true, read(raiseFrame(0x24, 0x40)).doorFrontLeft); assertEquals(true, read(raiseFrame(0x24, 0x80)).doorFrontRight)
    }

    @Test fun climateSetPointsFanModesAndOutsideTemp() {
        // power + A/C + recirc; face + fan 3; left 22.0 C (0x2C), right HI; outside -5 C
        val r = read(raiseFrame(0x21, 0b1110_0000, 0b1000_0011, 0x2C, 0x7F, 0, 0xFB))
        val c = r.climate!!
        assertTrue(c.power); assertTrue(c.acOn); assertTrue(c.recirc); assertFalse(c.auto)
        assertTrue(c.face); assertFalse(c.feet); assertEquals(3, c.fan)
        assertEquals(22.0, c.setC!!, 0.0); assertNull(c.setRightC)
        assertEquals(-5.0, r.outsideC!!, 0.0)
        assertTrue(read(raiseFrame(0x21, 0x80, 0, 0x00, 0, 0, 20)).climate!!.lo)
    }

    @Test fun theRealXdaClimateFrameDecodes() {
        val r = read(hex("2E 21 05 00 10 00 00 00 C9"))
        // only five data bytes: too short for the Ford layout (six), so nothing is invented
        assertNull(r.climate)
    }

    @Test fun radarLevelsOutOfRangeReadAsClearAndParkAssistFlagsRead() {
        // 7 is not a level of this dialect: no reading (clear), not the closest band (STRESS-13)
        val r = read(raiseFrame(0x22, 0, 1, 7, 2), raiseFrame(0x23, 0, 0, 0, 0), raiseFrame(0x25, 0b0000_1000))
        assertEquals(listOf(0, 1, 0, 2), r.rearRadar); assertEquals(listOf(0, 0, 0, 0), r.frontRadar)
        assertEquals(true, r.rearRadarOn); assertEquals(false, r.frontRadarOn)
    }

    @Test fun steeringKeysVersionAndBacklight() {
        val r = read(raiseFrame(0x20, 0x53, 1), raiseFrame(0x20, 0x66, 1), raiseFrame(0x30, *"RZC-FD-1.2\u0001".map { it.code }.toIntArray()), raiseFrame(0x14, 9))
        assertEquals("PLAY/PAUSE", r.lastKey!!.name); assertEquals(2L, r.lastKey!!.seq)
        assertEquals("RZC-FD-1.2", r.version); assertEquals(9, r.backlight)
    }

    @Test fun readingsFromAStreamEmitOnlyChanges() = runTest {
        val bytes = raiseFrame(0x24, 0x10) + raiseFrame(0x24, 0x10) + raiseFrame(0x24, 0x00)
        val got = RaiseFord.readings({ ByteArrayInputStream(bytes) }).toList()
        assertEquals(listOf(true, false), got.map { it.doorRearLeft })
    }
}
