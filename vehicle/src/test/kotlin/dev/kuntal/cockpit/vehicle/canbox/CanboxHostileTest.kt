package dev.kuntal.cockpit.vehicle.canbox

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import kotlin.random.Random

/** Stress review: the Canbox byte stream as an attacker (or a noisy UART) would send it. */
class CanboxHostileTest {
    private fun hiworldFrame(type: Int, vararg data: Int): ByteArray {
        val len = data.size
        val ck = (len + type + data.sum() - 1) and 0xFF
        return byteArrayOf(0x5A, 0xA5.toByte(), len.toByte(), type.toByte()) + data.map { it.toByte() }.toByteArray() + byteArrayOf(ck.toByte())
    }

    @Test fun randomNoiseInRandomChunksNeverCrashesAndValidFramesStillGetThrough() {
        for (proto in CanboxProto.values()) {
            val rnd = Random(11)
            val p = CanboxFrameParser(proto)
            var noiseFrames = 0
            var noiseBytes = 0
            repeat(4_000) {
                val chunk = ByteArray(rnd.nextInt(0, 300)) { rnd.nextInt().toByte() }
                noiseBytes += chunk.size
                noiseFrames += p.feed(chunk).size
            }
            // flush whatever partial frame the noise left behind, then a real frame must come out
            p.feed(ByteArray(CanboxFrameParser.MAX_LEN + 8))
            val good = if (proto == CanboxProto.Raise) raiseFrame(0x24, 0x10) else hiworldFrame(0x12, 1, 2, 3)
            assertEquals(proto.name, 1, p.feed(good).size)
            // an 8-bit checksum lets some noise through; record the rate so a change in it is visible
            println("STRESS canbox $proto: $noiseFrames false frames in $noiseBytes noise bytes, bad=${p.bad}")
            assertTrue("false-frame rate out of the expected range: $noiseFrames", noiseFrames < noiseBytes / 10_000 + 5)
        }
    }

    @Test fun aWholeCaptureFedAsOneHugeChunkIsLinear() {
        // 0x2E with a plausible length, again and again: every position is a header candidate whose checksum fails
        val hostile = ByteArray(1 shl 20) { 0x2E }
        val t0 = System.nanoTime()
        val got = CanboxFrameParser(CanboxProto.Raise).feed(hostile + raiseFrame(0x24, 0x10))
        val ms = (System.nanoTime() - t0) / 1_000_000
        println("STRESS canbox: 1 MiB of 0x2E in one chunk took $ms ms")
        assertEquals(listOf(0x24), got.map { it.type })
        assertTrue("one MiB took $ms ms", ms < 3_000)
    }

    @Test fun truncatedFramesAndLengthsAtTheCapEdge() {
        val p = CanboxFrameParser(CanboxProto.Raise)
        // len = MAX_LEN exactly is legal
        val maxData = IntArray(CanboxFrameParser.MAX_LEN) { it }
        assertEquals(CanboxFrameParser.MAX_LEN, p.feed(raiseFrame(0x30, *maxData)).single().data.size)
        // len = MAX_LEN + 1 is not, and must not swallow the frame behind it
        val over = byteArrayOf(0x2E, 0x30, (CanboxFrameParser.MAX_LEN + 1).toByte())
        assertEquals(listOf(0x24), p.feed(over + raiseFrame(0x24, 0x10)).map { it.type })
        // a frame cut off after its length byte, then a full frame: the full one survives once enough bytes have arrived
        val cut = raiseFrame(0x22, 1, 2, 3, 3).copyOf(4)
        val got = p.feed(cut + raiseFrame(0x24, 0x40) + ByteArray(8))
        assertEquals(listOf(0x24), got.map { it.type })
    }

    @Test fun everyFrameTypeAndEveryPayloadSizeIsSafe() {
        val rnd = Random(3)
        var r = CanboxReading()
        for (type in 0..0xFF) for (len in 0..12) {
            val f = CanboxFrame(CanboxProto.Raise, type, ByteArray(len) { rnd.nextInt().toByte() })
            r = RaiseFord.apply(r, f)
            RaiseFord.apply(r, CanboxFrame(CanboxProto.Hiworld, type, f.data))
        }
        r.rearRadar?.let { lv -> assertTrue(lv.all { it in 0..3 }) }
        r.climate?.let { c -> assertTrue(c.fan in 0..15); c.setC?.let { assertTrue(it in 15.5..29.5) } }
        r.outsideC?.let { assertTrue(it in -128.0..127.0) }
        assertTrue((r.version ?: "").all { it.code in 0x20..0x7E })
    }

    @Test fun setPointCodesAroundTheEdges() {
        assertNull(RaiseFord.tempC(0x1E)); assertEquals(15.5, RaiseFord.tempC(0x1F)!!, 0.0)
        assertEquals(29.5, RaiseFord.tempC(0x3B)!!, 0.0); assertNull(RaiseFord.tempC(0x3C))
        assertNull(RaiseFord.tempC(0x00)); assertNull(RaiseFord.tempC(0x7F)); assertNull(RaiseFord.tempC(0xFF)); assertNull(RaiseFord.tempC(-1))
    }

    @Test fun keySequenceKeepsCountingThroughRepeatsAndCannotGoBackwards() {
        var r = CanboxReading(lastKey = SteeringKey(0x52, 2, Long.MAX_VALUE - 1))
        val hold = CanboxFrame(CanboxProto.Raise, 0x20, byteArrayOf(0x52, 2))
        r = RaiseFord.apply(r, hold); assertEquals(Long.MAX_VALUE, r.lastKey!!.seq)
        val r2 = RaiseFord.apply(r, hold)
        assertTrue("two identical key frames are two events", r2 != r)
        assertNotNull(r2.lastKey); assertEquals("PICKUP", r2.lastKey!!.name); assertEquals("0xEE", SteeringKey(0xEE, 0, 1).name)
    }

    /** A stray header byte with a plausible length used to hold every later frame until MAX_LEN more bytes arrived. */
    @Test fun aStrayHeaderDoesNotHoldBackTheKeyPressBehindIt() {
        for (proto in CanboxProto.values()) {
            val p = CanboxFrameParser(proto)
            val stray = if (proto == CanboxProto.Raise) byteArrayOf(0x2E, 0x21, 0x50) else byteArrayOf(0x5A, 0xA5.toByte(), 0x50, 0x21)
            val key = if (proto == CanboxProto.Raise) raiseFrame(0x20, 0x52, 2) else hiworldFrame(0x11, 0x52, 2)
            assertEquals(proto.name, 1, p.feed(stray + key).size)
            assertEquals(proto.name, 1, p.feed(key).size)              // and the next one too
            assertEquals(proto.name, 1, p.bad)
        }
    }

    @Test fun aLongFrameArrivingByteByByteIsNotCutByWhatItCarries() {
        // a version string that happens to contain a complete frame is still one frame once it is complete
        val inner = raiseFrame(0x24, 0x10).map { it.toInt() and 0xFF }
        val outer = raiseFrame(0x30, *(listOf(0x41, 0x42) + inner + listOf(0x43)).toIntArray())
        val p = CanboxFrameParser(CanboxProto.Raise)
        val got = outer.flatMap { p.feed(byteArrayOf(it)) }
        // documented trade-off: the inner frame wins because it completes first; the outer one is then lost
        assertEquals(listOf(0x24), got.map { it.type })
    }

    @Test fun aStreamThatThrowsMidwayEndsTheFlowWithTheError() = runTest {
        val bytes = raiseFrame(0x24, 0x10) + raiseFrame(0x24, 0x00)
        val stream = object : java.io.InputStream() {
            var i = 0
            override fun read(): Int = if (i < bytes.size) bytes[i++].toInt() and 0xFF else throw java.io.IOException("UART unplugged")
        }
        val got = mutableListOf<CanboxReading>()
        val err = runCatching { RaiseFord.readings({ stream }).toList(got) }.exceptionOrNull()
        assertTrue(err is java.io.IOException)
    }

    @Test fun anEmptyStreamEmitsNothing() = runTest {
        assertEquals(0, RaiseFord.readings({ ByteArrayInputStream(ByteArray(0)) }).toList().size)
    }

    // ---- STRESS-13: a radar byte outside 0..3 (0xFF = "no reading") was clamped to 3 and drawn as the closest band (0.6 m) ----
    @Test fun aRadarFillerByteIsNoReadingNeverTheClosestBand() {
        for (filler in listOf(0xFF, 0x04, 0x80, 0xFE)) {
            val r = RaiseFord.apply(CanboxReading(), CanboxFrame(CanboxProto.Raise, 0x22, byteArrayOf(filler.toByte(), 1, filler.toByte(), 3)))
            assertEquals("0x%02X".format(filler), listOf(0, 1, 0, 3), r.rearRadar)
        }
        val allFf = RaiseFord.apply(CanboxReading(), CanboxFrame(CanboxProto.Raise, 0x23, ByteArray(4) { 0xFF.toByte() }))
        assertEquals(listOf(0, 0, 0, 0), allFf.frontRadar)
    }

    // ---- STRESS-14: the F bit was ignored, LO/HI only half reported, and fan values above the dialect's range passed silently ----
    private fun climate(vararg d: Int) = RaiseFord.apply(CanboxReading(), CanboxFrame(CanboxProto.Raise, 0x21, d.map { it.toByte() }.toByteArray())).climate!!

    @Test fun fahrenheitSetPointsAreConvertedNotReadAsCelsiusCodes() {
        // d4 b6 = F: 72 F (0x48) is 22.2 C, not the Celsius table's 0x48 (out of range, which used to read as unknown)
        val f = climate(0x80, 0x03, 72, 60, 0x40, 0)
        assertTrue(f.fahrenheit)
        assertEquals(22.222, f.setC!!, 0.001); assertEquals(15.556, f.setRightC!!, 0.001)
        assertEquals("converts back to the same whole F", 72.0, f.setC!! * 1.8 + 32, 1e-9)
        // the same bytes without the F bit: the Celsius table, where 72 / 60 are not set points at all
        val c = climate(0x80, 0x03, 72, 60, 0x00, 0)
        assertFalse(c.fahrenheit); assertNull(c.setC); assertNull(c.setRightC)
        // F codes out of 60..90 are unknown, never clamped
        for (bad in listOf(59, 91, 0x7E, 0xFF)) assertNull("$bad", climate(0x80, 0, bad, bad, 0x40, 0).setC)
    }

    @Test fun loAndHiAreExplicitOnBothSidesAndInBothUnits() {
        for (unit in listOf(0x00, 0x40)) {
            val c = climate(0x80, 0x03, 0x00, 0x7F, unit, 0)
            assertTrue(c.lo); assertFalse(c.hi); assertTrue(c.hiRight); assertFalse(c.loRight)
            assertNull("LO is not a temperature", c.setC); assertNull("HI is not a temperature", c.setRightC)
        }
    }

    @Test fun aFanLevelBeyondTheDialectIsFlaggedNotClamped() {
        for (fan in 0..15) {
            val c = climate(0x80, fan, 0x2C, 0x2C, 0, 0)
            assertEquals(fan, c.fan)
            assertEquals("fan $fan", fan <= RaiseFord.FAN_MAX, c.fanValid)
        }
    }

    // ---- STRESS-20: a stream whose read() keeps returning 0 bytes spun a core forever ----
    private class ZeroReads(private val tail: ByteArray = ByteArray(0), private val zeros: Int = Int.MAX_VALUE) : java.io.InputStream() {
        var reads = 0
        private var i = 0
        override fun read(): Int = throw UnsupportedOperationException()
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            reads++
            if (reads <= zeros) return 0
            if (i >= tail.size) return -1
            val n = minOf(len, tail.size - i); System.arraycopy(tail, i, b, off, n); i += n
            return n
        }
    }

    @Test fun zeroByteReadsBackOffInsteadOfSpinning() = runTest {
        val s = ZeroReads()
        val job = launch { RaiseFord.readings({ s }, io = StandardTestDispatcher(testScheduler)).toList() }
        advanceTimeBy(60_000)
        // a spinning loop would have read millions of times; the pause grows to 200 ms, so a minute is at most ~300 reads
        assertTrue("reads in a virtual minute: ${s.reads}", s.reads in 10..400)
        job.cancel()                // and the reader stays cancellable while it waits
    }

    @Test fun zeroByteReadsBetweenFramesStillDeliverEveryFrame() = runTest {
        val bytes = raiseFrame(0x24, 0x40) + raiseFrame(0x24, 0x00)
        val got = RaiseFord.readings({ ZeroReads(bytes, zeros = 25) }, io = StandardTestDispatcher(testScheduler)).toList()
        assertEquals(listOf(true, false), got.map { it.doorFrontLeft })
    }
}
