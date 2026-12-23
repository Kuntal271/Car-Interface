package dev.kuntal.cockpit.data

import dev.kuntal.cockpit.vehicle.FaultReport
import dev.kuntal.cockpit.vehicle.SessionCsv
import dev.kuntal.cockpit.vehicle.VehicleSample
import dev.kuntal.cockpit.vehicle.canbox.CanboxReading
import dev.kuntal.cockpit.vehicle.canbox.ClimateReading
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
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
        assertNull("fan 15 is not a level: unknown, not the top speed (STRESS-14)", s.climate!!.fan)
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
        assertEquals("start,end,distance_km,avg_kmh,top_kmh,max_boost_bar,fuel_l_est,demo,route\n", TripCsv.build(emptyList(), utc))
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
            assertEquals(l, 9, c.size)                     // the last one: the trip's name ("Home to Work"), empty here
            assertTrue(l, stamps.matches(c[0]) && stamps.matches(c[1]))
            for (cell in c.drop(2).dropLast(1)) assertTrue("cell '$cell' in $l", cell.isEmpty() || cell == "true" || cell == "false" || Regex("-?\\d+(\\.\\d+)?").matches(cell))
            assertTrue("the name cell: ${c.last()}", c.last().isEmpty() || Regex("[A-Z][a-z]+( [a-z]+ [A-Z][a-z]+| and back)?").matches(c.last()))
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
        val back = r.files().single().useLines { SessionCsv.read(it) }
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
        assertEquals(listOf("000002-b.csv"), r.files().map { it.name })
    }
}

/** STRESS-13 / 14 on the app side: what the Car, Parking and Home screens get from odd Canbox values. */
class CanboxDisplayHostileTest {
    private fun climate(fan: Int = 3, setC: Double? = null, lo: Boolean = false, hi: Boolean = false, f: Boolean = false, fanValid: Boolean = true) = ClimateReading(
        power = true, acOn = true, recirc = false, auto = false, dual = false, defrost = false, face = true, mid = false, feet = false,
        fan = fan, setC = setC, setRightC = null, lo = lo, hi = hi, fahrenheit = f, fanValid = fanValid,
    )

    @Test fun radarFillerLevelsAreClearNotNear() {
        // a source that passes raw 0xFF (or any level outside 0..3) must not light every arc or report 0.6 m
        val s = FrameCanboxSource.toState(CanboxReading(rearRadar = listOf(255, 255, 255, 255), frontRadar = listOf(4, -1, 0x80, 2)))
        assertEquals(listOf(0, 0, 0, 0), s.radar!!.rear); assertNull(s.radar!!.nearestRearM); assertNull(s.radar!!.rearIndex)
        assertEquals("Clear", Radar.place(s.radar!!.rearIndex))
        assertEquals(listOf(0, 0, 0, 2), s.radar!!.front); assertEquals(1.2, s.radar!!.nearestFrontM!!, 0.0)
    }

    @Test fun loAndHiShowAsWordsNotAsANumberOrADash() {
        val lo = FrameCanboxSource.toState(CanboxReading(climate = climate(lo = true))).climate!!
        val hi = FrameCanboxSource.toState(CanboxReading(climate = climate(hi = true))).climate!!
        for (tu in TempUnit.values()) { assertEquals("LO", lo.setText(tu)); assertEquals("HI", hi.setText(tu)) }
        assertEquals("HI", HomeContent.live(HomeContent.EMPTY, null, CanboxState(climate = hi)).climate.value)
        assertNull("no unit after a word", HomeContent.live(HomeContent.EMPTY, null, CanboxState(climate = hi)).climate.unit)
        val unknown = FrameCanboxSource.toState(CanboxReading(climate = climate())).climate!!
        assertNull(unknown.setText(TempUnit.C))
    }

    @Test fun aFahrenheitCarShowsItsOwnWholeDegrees() {
        // the decoder hands over 72 F as 22.22 C, unrounded; shown in F it is 72.0 again, not 71.6
        val c = FrameCanboxSource.toState(CanboxReading(climate = climate(setC = (72 - 32) / 1.8, f = true))).climate!!
        assertEquals("72.0", c.setText(TempUnit.F)); assertEquals("22.2", c.setText(TempUnit.C))
    }

    @Test fun anOutOfRangeFanIsUnknownEverywhere() {
        for (fan in listOf(8, 15)) {
            val c = FrameCanboxSource.toState(CanboxReading(climate = climate(fan = fan, fanValid = false))).climate!!
            assertNull(c.fan)
            assertEquals("Fan \u2013", HomeContent.live(HomeContent.EMPTY, null, CanboxState(climate = c)).climate.subtitle)
        }
        assertEquals(7, FrameCanboxSource.toState(CanboxReading(climate = climate(fan = 7))).climate!!.fan)
    }
}

/** STRESS-16 on the app side: reports that finish out of order never take the screen back to an older read. */
class FaultHubOrderHostileTest {
    @Test fun anOlderReportDoesNotReplaceANewerOne() {
        try {
            FaultHub.clear()
            FaultHub.publish(FaultReport(stored = listOf("P0299"), pending = listOf("P0171"), readAtMs = 200))
            FaultHub.publish(FaultReport(stored = listOf("P0420"), pending = emptyList(), readAtMs = 100))
            assertEquals(listOf("P0299"), FaultHub.reports.value!!.stored); assertEquals(listOf("P0171"), FaultHub.reports.value!!.pending)
            FaultHub.publish(FaultReport(stored = emptyList(), pending = emptyList(), readAtMs = 300))
            assertEquals(emptyList<String>(), FaultHub.reports.value!!.stored)
            FaultHub.clear()                   // a new adapter starts again from nothing
            FaultHub.publish(FaultReport(stored = listOf("P0420"), pending = null, readAtMs = 1))
            assertEquals(listOf("P0420"), FaultHub.reports.value!!.stored)
        } finally { FaultHub.clear() }
    }
}

/** STRESS-18: seeking in a live stream, and media access taken away while the app runs. */
class MediaAccessHostileTest {
    private val live = SessionSnapshot("com.example.radio", "Live", "Station", null, durationMs = 0, positionMs = 3_600_000, playing = true)

    @Test fun aLiveStreamCannotBeSeekedAndASeekChangesNothing() {
        val s = SessionMapping.toState(live)!!
        assertFalse(s.canSeek)
        assertNull("no seek is sent to the player", MediaReducer.seekTarget(s, 0))
        assertEquals("the position is not thrown back to 0:00", s, MediaReducer.seek(s, 0))
        for (bad in listOf(Long.MAX_VALUE, -1L)) assertFalse(SessionMapping.toState(live.copy(durationMs = bad))!!.canSeek)
        // a player that does not offer seeking at all
        val noSeek = SessionMapping.toState(live.copy(durationMs = 200_000, seekable = false))!!
        assertFalse(noSeek.canSeek); assertNull(MediaReducer.seekTarget(noSeek, 10))
        // a normal track still seeks, clamped to its length
        val track = SessionMapping.toState(live.copy(durationMs = 200_000, positionMs = 0))!!
        assertTrue(track.canSeek); assertEquals(200, MediaReducer.seekTarget(track, 9_999)); assertEquals(0, MediaReducer.seekTarget(track, -5))
        assertNull(MediaReducer.seekTarget(null, 5))
        // the demo player too
        val m = MockMediaSource(MediaState(queue = listOf(Track("Live", "", "", 0)), positionSec = 42, playing = true))
        m.seekTo(0); assertEquals(42, m.state.value!!.positionSec)
    }

    @Test fun revokedAccessDropsThePlayerAndARegrantPicksItUpAgain() = kotlinx.coroutines.test.runTest {
        var granted = true
        var registered = 0; var released = 0; var checks = 0
        var state: String? = null
        var access = false
        val resumes = kotlinx.coroutines.channels.Channel<Unit>(kotlinx.coroutines.channels.Channel.CONFLATED)
        fun resume() { resumes.trySend(Unit); runCurrent() }
        val job = launch {
            SessionAccess.run(
                register = { if (granted) { registered++; state = "player"; true } else false },
                stillAllowed = { checks++; granted },
                release = { released++ },
                onLost = { state = null; access = false },
                onGranted = { access = true },
                awaitResume = { resumes.receive() },
            )
        }
        runCurrent(); assertTrue(access); assertEquals("player", state); assertEquals(1, registered)
        advanceTimeBy(60_000); assertEquals("no polling while the app stays in front", 0, checks)
        granted = false                             // the owner turns notification access off in Settings...
        resume()                                    // ...and comes back: the resume check notices
        assertFalse(access); assertNull("no stale player on screen", state); assertEquals(1, released)
        advanceTimeBy(30_000); assertEquals("waiting, not re-registering", 1, registered)
        resume(); assertEquals("still refused: asked once at the resume, no retry loop", 1, registered); assertFalse(access)
        granted = true                              // back from Settings: picked up again without a restart
        resume()
        assertTrue(access); assertEquals("player", state); assertEquals(2, registered)
        job.cancel(); runCurrent()
        assertEquals("cancelling releases the subscription", 2, released)
    }
}

/** STRESS-19: a head unit that records before NTP has set the clock (it reads 1970). */
class SessionRecorderClockHostileTest {
    @get:Rule val tmp = TemporaryFolder()
    private fun s(t: Long) = VehicleSample(t, rpm = 800.0)

    @Test fun filesKeepTheirRecordingOrderWhateverTheClockSays() {
        val r = SessionRecorder(tmp.root, keep = 3)
        // real date, then a reboot before NTP (1970), then NTP again, then 1970 again
        val wall = listOf(1_765_000_000_000L, 12_000L, 1_765_000_900_000L, 5_000L, 13_000L)
        wall.forEachIndexed { i, ms -> r.accept(s(i + 1L)) { SessionRecorder.nameFor(ms, java.time.ZoneOffset.UTC) }; r.stop() }
        val kept = r.files()
        assertEquals("the three most recent recordings, newest first", listOf(5L, 4L, 3L), kept.map { SessionRecorder.seqOf(it.name) })
        assertEquals(listOf(5L, 4L, 3L), kept.map { f -> f.useLines { SessionCsv.read(it) }.single().tsMs })
        assertTrue(kept.first().name.endsWith("-session-noclock.csv"))
        assertTrue(kept.all { dev.kuntal.cockpit.DevLaunch.safeName(it.name) == it.name })
    }

    @Test fun legacyFilesAreOlderThanNumberedOnesAndSequenceSurvivesRetention() {
        File(tmp.root, "session-20991231-235959.csv").writeText(SessionCsv.HEADER + "\n")     // a pre-numbering file with a future date
        val r = SessionRecorder(tmp.root, keep = 2)
        r.accept(s(1)) { "session-noclock.csv" }; r.stop()
        assertEquals(listOf("000001-session-noclock.csv", "session-20991231-235959.csv"), r.files().map { it.name })
        r.accept(s(2)) { "session-noclock.csv" }; r.stop()
        assertEquals("the legacy file goes first, not the 1970 one", listOf("000002-session-noclock.csv", "000001-session-noclock.csv"), r.files().map { it.name })
        repeat(3) { r.accept(s(10L + it)) { "x.csv" }; r.stop() }
        assertEquals(listOf(5L, 4L), r.files().map { SessionRecorder.seqOf(it.name) })
    }

    @Test fun theNameFromTheClock() {
        assertEquals("session-noclock.csv", SessionRecorder.nameFor(0))
        assertEquals("session-noclock.csv", SessionRecorder.nameFor(-1))
        assertEquals("session-noclock.csv", SessionRecorder.nameFor(SessionRecorder.CLOCK_SANE_MS - 1))
        assertEquals("session-20251209-183000.csv", SessionRecorder.nameFor(1_765_305_000_000, java.time.ZoneOffset.UTC))
        assertEquals(0L, SessionRecorder.seqOf("session-1.csv")); assertEquals(42L, SessionRecorder.seqOf("000042-session-1.csv"))
        assertEquals(0L, SessionRecorder.seqOf("99999999999999999999-x.csv"))
    }
}

/** STRESS-17: the trips waiting for the save dialog survive the activity being recreated, as ids. */
class PendingExportHostileTest {
    private fun trip(id: Long) = TripRecord(id, id * 1_000, id * 1_000 + 60_000, 1.0, 40.0, 80.0, null, null, emptyList(), emptyList())

    @Test fun idsRoundTripThroughABundleSafeArrayAndResolveAgainstTheStore() {
        val store = MemoryTripStore().apply { listOf(1L, 2L, 3L).forEach { add(trip(it)) } }
        val ids = TripSelection.ids(listOf(trip(3), trip(1), trip(3)))
        assertEquals(listOf(3L, 1L), ids.toList())
        // what a recreated activity sees: a fresh store read, same ids -> same trips, in the order picked
        assertEquals(listOf(3L, 1L), TripSelection.resolve(ids.copyOf(), store).map { it.id })
        // a trip deleted while the dialog was open is skipped, not exported as a stale copy
        store.delete(3)
        assertEquals(listOf(1L), TripSelection.resolve(ids, store).map { it.id })
        assertEquals(emptyList<TripRecord>(), TripSelection.resolve(LongArray(0), store))
        assertEquals(emptyList<TripRecord>(), TripSelection.resolve(longArrayOf(99), store))
    }
}

