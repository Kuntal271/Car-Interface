package dev.kuntal.cockpit.monkey

import dev.kuntal.cockpit.data.FileTripStore
import dev.kuntal.cockpit.data.TripRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** The monkey's breaks in the trip history file, without a screen (docs/teams/findings/monkey.md). Red until the area's builder fixes them. */
class TripFileFindingsTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun trip(id: Long, at: Long) = TripRecord(id, at, at + 600_000, 12.0, 40.0, 80.0, null, null, emptyList(), emptyList())

    /**
     * A head unit starts in 1970 until the GPS or the network sets its clock. With a full history the drive just finished, dated
     * 1970, was the oldest of all and the cap threw it away as it was saved (Meg's notes had the same: MegMemoryHostileTest).
     */
    @Test fun aDriveFinishedBeforeTheClockWasSetIsKeptWhenTheHistoryIsFull() {
        val s = FileTripStore(tmp.newFile("trips.tsv"), maxTrips = 3)
        repeat(3) { s.add(trip(it + 1L, DEC_2026 + it * DAY)) }
        s.add(trip(90_000, 90_000))
        assertTrue("the newest drive is gone: ${s.all().map { it.id }}", s.all().any { it.id == 90_000L })
    }

    /** One line twice in the file: the fuel log keeps one (FileFuelLog.load), the trips kept both, and counted the kilometres twice. */
    @Test fun aLineTwiceInTheFileIsOneTrip() {
        val f = tmp.newFile("trips.tsv")
        val line = FileTripStore.encode(trip(DEC_2026, DEC_2026)) + "\n"
        f.writeText(line + line)
        assertEquals("one trip, once", 1, FileTripStore(f).all().size)
    }

    private companion object {
        const val DEC_2026 = 1_796_000_000_000L
        const val DAY = 86_400_000L
    }
}
