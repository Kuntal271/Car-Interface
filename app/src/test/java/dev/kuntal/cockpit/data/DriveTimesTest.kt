package dev.kuntal.cockpit.data

import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.ZoneId
import java.time.ZonedDateTime

/** Honest arrival times from the driver's own drives (the owner's traffic round): the rules, with the clock given in. */
class DriveTimesTest {
    @get:Rule val tmp = TemporaryFolder()
    private val zone = ZoneId.of("Asia/Kolkata")
    private fun at(day: Int, hour: Int) = ZonedDateTime.of(2026, 12, day, hour, 10, 0, 0, zone).toInstant().toEpochMilli()
    private val tuesday6pm = at(22, 18)
    private fun drive(ratio: Double, startMs: Long = tuesday6pm, routerS: Double = 1_200.0) = GuidedDrive(startMs, routerS, routerS * ratio)

    @After fun clean() = DriveTimeBook.resetForTest()

    @Test fun nothingBeforeFiveDrivesInTheBand() {
        val four = List(4) { drive(1.6, at(15 + it, 18)) }
        assertNull(DriveTimes.factor(four, tuesday6pm, zone))
        assertEquals(ShownTime(1_200.0, false), DriveTimes.shown(1_200.0, tuesday6pm, zone, four))
        assertEquals(1.6, DriveTimes.factor(four + drive(1.6, at(14, 18)), tuesday6pm, zone)!!, 1e-9)
    }

    @Test fun theMedianNotTheMeanOneJamDayDoesNotMoveIt() {
        val drives = listOf(1.3, 1.4, 1.5, 1.4, 2.9).map { drive(it) }
        assertEquals(1.4, DriveTimes.factor(drives, tuesday6pm, zone)!!, 1e-9)
        val shown = DriveTimes.shown(1_000.0, tuesday6pm, zone, drives)
        assertTrue(shown.learned); assertEquals(1_400.0, shown.seconds, 1e-6)
    }

    @Test fun heldBetweenPointEightAndThree() {
        assertEquals(3.0, DriveTimes.factor(List(5) { drive(4.5) }, tuesday6pm, zone)!!, 1e-9)
        assertEquals(0.8, DriveTimes.factor(List(5) { drive(0.5) }, tuesday6pm, zone)!!, 1e-9)
    }

    @Test fun hourBandsAndTheWeekendAreLearnedApart() {
        val evenings = List(5) { drive(1.8, at(15 + it % 3, 18)) }        // weekdays, 6 pm (15 to 17 Dec: Tue to Thu)
        assertNull("Tuesday 9 am is another band", DriveTimes.factor(evenings, at(22, 9), zone))
        assertNull("Sunday 6 pm is the weekend", DriveTimes.factor(evenings, at(20, 18), zone))
        assertEquals(1.8, DriveTimes.factor(evenings, at(23, 17), zone)!!, 1e-9)
    }

    @Test fun drivesThatDoNotCount() {
        assertFalse("the simulator", DriveTimes.counts(drive(1.5).copy(simulated = true)))
        assertFalse("a long stop for tea", DriveTimes.counts(drive(1.5).copy(longestStopS = 900.0)))
        assertFalse("ten minutes in one go is a stop", DriveTimes.counts(drive(1.5).copy(longestStopS = 600.0)))
        assertTrue("red lights of a minute each are traffic, however many", DriveTimes.counts(drive(2.0).copy(longestStopS = 60.0)))
        assertFalse("routed again far away: another trip", DriveTimes.counts(drive(1.5).copy(rerouteFarM = 5_000.0)))
        assertFalse("too short to tell", DriveTimes.counts(drive(1.5, routerS = 90.0)))
        assertTrue(DriveTimes.counts(drive(1.5).copy(longestStopS = 60.0, rerouteFarM = 300.0)))
        val book = List(5) { drive(1.5).copy(simulated = true) }
        assertNull("five simulator drives teach nothing", DriveTimes.factor(book, tuesday6pm, zone))
    }

    private val now: (() -> Unit) -> Unit = { it() }          // the file work at once, not on the log's own thread

    @Test fun theBookKeepsOnlyWhatCountsOnTheUnitAndWipes() {
        val f = tmp.newFile("drive-times.tsv")
        f.writeText("garbage\n1\t2\n")
        DriveTimeBook.useFile(f, now)
        assertEquals("damaged lines are dropped", 0, DriveTimeBook.log.all().size)
        repeat(5) { DriveTimeBook.finished(drive(1.5, at(15 + it, 18))) }
        DriveTimeBook.finished(drive(1.5).copy(simulated = true))
        assertEquals(5, DriveTimeBook.log.all().size)
        assertEquals("read back from the file", 5, FileDriveTimeLog(f, now).all().size)
        DriveTimeBook.wipe()
        assertEquals(0, DriveTimeBook.log.all().size)
        assertEquals(0, FileDriveTimeLog(f, now).all().size)
    }

    /** An engine cut while writing: the write goes to a temporary file and is renamed whole, so the drives on file are never half. */
    @Test fun writtenWholeThroughATemporaryFile() {
        val f = tmp.newFile("drive-times.tsv")
        val log = FileDriveTimeLog(f, now)
        repeat(3) { log.add(drive(1.4, at(15 + it, 18))) }
        java.io.File(f.path + ".tmp").writeText("1\t2\t3")               // what a cut halfway through the next write leaves
        assertEquals("the file is the last whole write", 3, FileDriveTimeLog(f, now).all().size)
        log.add(drive(1.4, at(19, 18)))
        assertFalse("no stray temporary file after a write", java.io.File(f.path + ".tmp").exists())
        assertEquals(4, FileDriveTimeLog(f, now).all().size)
    }

    /** A line written before the rule changed (the fourth number was the sum of the stands) still reads, and still counts. */
    @Test fun anOldLineStillReads() {
        val f = tmp.newFile("drive-times.tsv")
        f.writeText("$tuesday6pm\t1200.0\t1800.0\t420.0\t0.0\t0\n")
        val d = FileDriveTimeLog(f, now).all().single()
        assertEquals(420.0, d.longestStopS, 0.0)
        assertTrue(DriveTimes.counts(d))
    }

    /** The file is never read or written on the caller's thread: the log hands every file job to its own. */
    @Test fun theFileWorkIsHandedAway() {
        val jobs = mutableListOf<() -> Unit>()
        val log = FileDriveTimeLog(tmp.newFile("drive-times.tsv")) { jobs += it }
        log.add(drive(1.4))
        assertEquals("the first read and the write, queued, none run here", 2, jobs.size)
        assertEquals("the drive is in memory at once", 1, log.all().size)
        jobs.forEach { it() }
        assertEquals(1, log.all().size)
    }

    /** A stop on the way, or a restart in the middle: the router's time and the real one are not of the same road. */
    @Test fun aChangedDriveNeverReachesTheBook() {
        DriveTimeBook.finished(drive(1.5).copy(changed = true))
        assertEquals(0, DriveTimeBook.log.all().size)
    }

    @Test fun aDriveKeptBeforeTheFileIsThereGoesIntoIt() {
        DriveTimeBook.finished(drive(1.5))
        DriveTimeBook.useFile(File.createTempFile("drive-times", ".tsv").also { it.delete(); it.deleteOnExit() }) { it() }
        assertEquals(1, DriveTimeBook.log.all().size)
    }

    @Test fun theWordsNeverSayTraffic() = assertFalse("traffic" in DriveTimes.WORDS.lowercase())

    /** The time left used to jump when the clock passed 21:00 on the way: a drive belongs to the hour it began, as those kept do. */
    @Test fun theBandIsTheDrivesStartAllTheWay() {
        val evenings = List(5) { drive(1.8, at(15 + it % 3, 18)) }
        val began = ZonedDateTime.of(2026, 12, 22, 20, 40, 0, 0, zone).toInstant().toEpochMilli()
        val at2059 = began + 19 * 60_000L
        val at2101 = began + 21 * 60_000L
        assertEquals(ShownTime(1_800.0, true), DriveTimes.shown(1_000.0, at2059, zone, evenings, began))
        assertEquals(ShownTime(1_800.0, true), DriveTimes.shown(1_000.0, at2101, zone, evenings, began))
        assertEquals("begun late, the late band", ShownTime(1_000.0, false), DriveTimes.shown(1_000.0, at2101 + 1, zone, evenings, at2101))
        assertEquals("no drive on: now", ShownTime(1_000.0, false), DriveTimes.shown(1_000.0, at2101, zone, evenings))
        assertEquals("begun before the clock was set: now", ShownTime(1_800.0, true), DriveTimes.shown(1_000.0, at2059, zone, evenings, 60_000L))
    }
}
