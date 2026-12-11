package dev.kuntal.cockpit.data

import dev.kuntal.cockpit.vehicle.FaultReport
import dev.kuntal.cockpit.vehicle.SessionCsv
import dev.kuntal.cockpit.vehicle.VehicleSample
import dev.kuntal.cockpit.vehicle.canbox.CanboxReading
import dev.kuntal.cockpit.vehicle.canbox.ClimateReading
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.io.Writer
import java.time.ZoneId

/** Stress review of the features added after the chaos review: Canbox mapping, fault codes, real media sessions, trip CSV, recorder. */
class CanboxMappingHostileTest {
    private val climate = ClimateReading(
        power = true, acOn = true, recirc = false, auto = false, dual = false, defrost = false, face = true, mid = false, feet = false,
        fan = 15, setC = null, setRightC = null, lo = false, hi = false,
    )

    @Test fun anImpossibleOutsideTemperatureIsHiddenNotShown() {
        // the signed byte gives -128..127; 0x80 / 0x7F are typical "not available" fillers, and nobody drives at -128 C
        for (bad in listOf(-128.0, -41.0, 86.0, 127.0)) assertNull("$bad", FrameCanboxSource.toState(CanboxReading(climate = climate, outsideC = bad)).outsideC)
        for (ok in listOf(-40.0, -5.0, 0.0, 49.0, 85.0)) assertEquals(ok, FrameCanboxSource.toState(CanboxReading(outsideC = ok)).outsideC!!, 0.0)
    }

    @Test fun fanAndRadarExtremesStayInsideTheScreensScales() {
        val s = FrameCanboxSource.toState(CanboxReading(climate = climate, rearRadar = listOf(3, 3, 3, 3)))
        assertEquals(7, s.climate!!.fan)
        assertEquals(listOf(0, 0, 0, 0), s.radar!!.front); assertEquals(0.6, s.radar!!.nearestRearM!!, 0.0)
        assertNull(FrameCanboxSource.toState(CanboxReading()).radar)
    }

    /** A Canbox that repeats the hold frame while the key is down must start Meg once, not once per frame. */
    @Test fun aRepeatedPickupHoldStartsListeningOnce() {
        val hold = { seq: Long -> KeyPress(KeyPress.PICKUP, KeyPress.HOLD, seq) }
        val stream = listOf(null, KeyPress(KeyPress.PICKUP, 1, 1), hold(2), hold(3), hold(4), KeyPress(KeyPress.PICKUP, 0, 5), hold(6), KeyPress(0x53, 2, 7), hold(8))
        var prev: KeyPress? = null
        var starts = 0
        for (k in stream) { if (KeyPress.startsPickupHold(prev, k)) starts++; prev = k }
        assertEquals(3, starts)
    }
}

class FaultCodesHostileTest {
    @Test fun anUnreadableStoredListIsNotReportedAsNoFaults() {
        val hub = MutableStateFlow<FaultReport?>(FaultReport(stored = null, pending = emptyList(), readAtMs = 1))
        assertNull("stored codes unknown: the screen must not say 'No fault codes'", ObdDiagSource(hub).faults())
        hub.value = FaultReport(stored = null, pending = listOf("P0171"), readAtMs = 2)
        assertEquals(listOf("P0171"), ObdDiagSource(hub).faults()!!.map { it.code })
    }

    @Test fun oddCodesGetATitleAndAFamilyWithoutThrowing() {
        for (c in listOf("", "P", "U3FFF", "P0000", "X1234", "P03010", "p0300", "\u0000")) {
            DtcText.title(c); DtcText.family(c)
        }
        assertEquals("Network fault", DtcText.title("U3FFF"))
    }
}

class MediaSessionHostileTest {
    private val snap = SessionSnapshot("com.example.player", "T", "A", "B", durationMs = 200_000, positionMs = 0, playing = true)

    @Test fun absurdDurationsAndPositionsDoNotOverflow() {
        for (d in listOf(Long.MAX_VALUE, Long.MIN_VALUE, -1L, 0L, 1L, Int.MAX_VALUE * 1000L + 999)) for (p in listOf(Long.MAX_VALUE, Long.MIN_VALUE, -1L, 0L)) {
            val s = SessionMapping.toState(snap.copy(durationMs = d, positionMs = p))!!
            assertTrue("d=$d p=$p dur=${s.track!!.durationSec}", s.track!!.durationSec >= 0)
            assertTrue("d=$d p=$p pos=${s.positionSec}", s.positionSec >= 0)
            if (s.track!!.durationSec > 0) assertTrue(s.positionSec <= s.track!!.durationSec)
            assertTrue(s.progress in 0.0..1.0)
            MediaFmt.clock(s.positionSec); MediaFmt.remaining(s.remainingSec)
        }
        // a player that reports Long.MAX_VALUE as "unknown" must not turn into a 2.1-billion-second track
        assertTrue(SessionMapping.toState(snap.copy(durationMs = Long.MAX_VALUE))!!.track!!.durationSec <= SessionMapping.MAX_DURATION_SEC)
        // 2^32 + 100 seconds used to wrap to a 100-second track
        assertEquals(0, SessionMapping.toState(snap.copy(durationMs = ((1L shl 32) + 100) * 1000))!!.track!!.durationSec)
    }

    @Test fun hostilePlaybackSpeedsAndTimes() {
        for (speed in listOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, -2f, 0f, 1e30f)) {
            val p = SessionMapping.positionNow(10_000, 1_000, 6_000, speed, playing = true)
            assertTrue("$speed -> $p", p >= 0)
            SessionMapping.toState(snap.copy(positionMs = p))
        }
    }

    @Test fun aQueueOfBlankTitlesAndAHugeQueueAreSafe() {
        val q = List(5_000) { "" to "" }
        val s = SessionMapping.toState(snap.copy(queue = q, activeQueueIndex = 4_999))!!
        assertEquals(4_999, s.index); assertEquals("T", s.track!!.title)
    }

    /** Zero-length tracks (a live stream in the queue) on repeat used to spin advance() forever. */
    @Test fun zeroLengthTracksNeverHangTheReducer() {
        val zero = Track("Live", "", "", 0)
        for (rep in RepeatMode.values()) for (shuffle in listOf(false, true)) {
            val s = MediaState(queue = listOf(zero, zero), playing = true, repeat = rep, shuffle = shuffle)
            MediaReducer.advance(s, 10)
            MediaReducer.advance(s.copy(queue = listOf(zero)), 10)
        }
    }
}

class TripCsvHostileTest {
    private val utc = ZoneId.of("UTC")
    private fun trip(id: Long, start: Long, km: Double = 12.3456) =
        TripRecord(id, start, start + 1_800_000, km, 40.0, 120.0, 0.95, null, emptyList(), emptyList())

    @Test fun zeroTripsIsJustTheHeader() {
        assertEquals("start,end,distance_km,avg_kmh,top_kmh,max_boost_bar,fuel_l_est,demo\n", TripCsv.build(emptyList(), utc))
    }

    @Test fun everyRowHasTheSameShapeAndNoCellCanBeAFormula() {
        val hostile = listOf(
            trip(1, 0), trip(2, 1_765_000_000_123), trip(3, -86_400_000), trip(4, 1_765_000_000_000, km = Double.NaN),
            trip(5, 1_765_000_000_000, km = Double.NEGATIVE_INFINITY), trip(6, 1_765_000_000_000, km = -1.0),
        )
        val lines = TripCsv.build(hostile, utc).trimEnd('\n').split('\n')
        val stamps = Regex("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}[+-]\\d{2}:\\d{2}|\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}Z")
        for (l in lines.drop(1)) {
            val c = l.split(',')
            assertEquals(l, 8, c.size)
            assertTrue(l, stamps.matches(c[0]) && stamps.matches(c[1]))
            for (cell in c.drop(2)) assertTrue("cell '$cell' in $l", cell.isEmpty() || cell == "true" || cell == "false" || Regex("-?\\d+(\\.\\d+)?").matches(cell))
        }
    }

    @Test fun aDstFallBackHourIsNotAmbiguous() {
        // 02:30 happens twice in Europe/Berlin on 2026-10-25; the two trips must be told apart in the file
        val berlin = ZoneId.of("Europe/Berlin")
        val first = java.time.ZonedDateTime.of(2026, 10, 25, 2, 30, 0, 0, berlin).withEarlierOffsetAtOverlap().toInstant().toEpochMilli()
        val second = first + 3_600_000
        val rows = TripCsv.build(listOf(trip(1, first), trip(2, second)), berlin).split('\n')
        assertEquals("2026-10-25T02:30:00+02:00", rows[1].substringBefore(','))
        assertEquals("2026-10-25T02:30:00+01:00", rows[2].substringBefore(','))
    }

    @Test fun aHundredThousandTripsExportInReasonableTime() {
        val many = List(100_000) { trip(it.toLong(), 1_700_000_000_000 + it * 3_600_000L) }
        TripCsv.build(many.take(1_000), utc)                    // warm-up
        val t0 = System.nanoTime()
        val csv = TripCsv.build(many, ZoneId.of("Asia/Kolkata"))
        val ms = (System.nanoTime() - t0) / 1_000_000
        println("STRESS trips: 100k trips -> ${csv.length / 1024} KiB CSV in $ms ms")
        assertEquals(100_001, csv.count { it == '\n' })
        assertTrue("$ms ms", ms < 5_000)
    }
}

class SessionRecorderHostileTest {
    @get:Rule val tmp = TemporaryFolder()

    /** Writes until [budget] characters are used up, then fails like a full disk. */
    private class FullDisk(private val inner: Writer, var budget: Int) : Writer() {
        override fun write(cbuf: CharArray, off: Int, len: Int) { if (len > budget) throw IOException("ENOSPC"); budget -= len; inner.write(cbuf, off, len) }
        override fun flush() = inner.flush()
        override fun close() = inner.close()
    }

    private fun s(t: Long) = VehicleSample(t, rpm = 800.0)

    @Test fun aFullDiskKeepsWhatWasWrittenAndDoesNotReopenTheSameFile() {
        var opens = 0
        val r = SessionRecorder(tmp.root, flushEvery = 1, writerFor = { f -> opens++; FullDisk(f.bufferedWriter(), budget = 200) })
        for (t in 1L..50L) r.accept(s(t)) { "session-same-second.csv" }
        assertEquals("one file, opened once, until the link drops", 1, opens)
        val back = File(tmp.root, "session-same-second.csv").useLines { SessionCsv.read(it) }
        assertTrue("the lines written before the disk filled up survive: ${back.size}", back.size >= 5)
        r.stop()
        r.accept(s(100)) { "session-same-second.csv" }
        assertEquals("a new connection tries again", 2, opens)
    }

    @Test fun twoSessionsInTheSameSecondAreTwoFiles() {
        val r = SessionRecorder(tmp.root, flushEvery = 1)
        r.accept(s(1)) { "session-x.csv" }; r.stop()
        r.accept(s(2)) { "session-x.csv" }; r.stop()
        assertEquals(2, r.files().size)
        assertEquals(listOf(1L, 2L).toSet(), r.files().flatMap { f -> f.useLines { SessionCsv.read(it) }.map { it.tsMs } }.toSet())
        assertTrue(r.files().all { dev.kuntal.cockpit.DevLaunch.safeName(it.name) == it.name })     // still replayable through the hook
    }

    @Test fun anUnwritableFolderIsTriedOncePerConnectionNotPerSample() {
        var opens = 0
        val r = SessionRecorder(tmp.root, writerFor = { opens++; throw IOException("read-only") })
        for (t in 1L..100L) r.accept(s(t)) { "session-1.csv" }
        assertEquals(1, opens); assertFalse(r.recording)
    }

    @Test fun aKeepOfZeroIsTreatedAsOne() {
        val r = SessionRecorder(tmp.root, keep = 0)
        r.accept(s(1)) { "a.csv" }; r.stop(); r.accept(s(2)) { "b.csv" }; r.stop()
        assertEquals(listOf("b.csv"), r.files().map { it.name })
    }
}
