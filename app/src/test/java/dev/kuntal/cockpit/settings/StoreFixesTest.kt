package dev.kuntal.cockpit.settings

import dev.kuntal.cockpit.data.FileFuelLog
import dev.kuntal.cockpit.data.FileTripStore
import dev.kuntal.cockpit.data.FuelFill
import dev.kuntal.cockpit.data.TripRecord
import dev.kuntal.cockpit.data.TwoTapDelete
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * The trip and fuel logs found by qa-monkey: a record saved while the unit's clock read 1970 was thrown away at once when the history
 * was full; the same line twice in the file was two records with one id; and a two-tap delete removed whatever was current at the
 * second tap.
 */
class StoreFixesTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun trip(id: Long, startMs: Long) = TripRecord(id, startMs, startMs + 600_000, 10.0, 30.0, 70.0, null, null, emptyList(), emptyList())

    @Test fun aDriveThatEndsWhileTheClockReads1970IsKeptWhenTheHistoryIsFull() {
        val store = FileTripStore(tmp.newFile("trips.tsv"), maxTrips = MAX)
        repeat(MAX) { store.add(trip(it + 1L, NOW + it * HOUR)) }
        store.add(trip(999, 60_000))                                  // the clock not set yet: 1 January 1970
        val ids = store.all().map { it.id }
        assertEquals(MAX, ids.size)
        assertTrue("the drive just saved is there", 999L in ids)
        assertTrue("the oldest other trip made room", 1L !in ids)
        assertTrue("and it is still there after a restart", 999L in FileTripStore(tmp.root.resolve("trips.tsv"), maxTrips = MAX).all().map { it.id })
    }

    @Test fun aFillLoggedWhileTheClockReads1970IsKeptWhenTheLogIsFull() {
        val log = FileFuelLog(tmp.newFile("fuel.tsv"))
        repeat(FileFuelLog.MAX_FILLS) { log.add(FuelFill(it + 1L, NOW + it * HOUR, 30.0)) }
        log.add(FuelFill(999, 60_000, 20.0))
        val ids = log.all().map { it.id }
        assertEquals(FileFuelLog.MAX_FILLS, ids.size)
        assertTrue(999L in ids)
        assertTrue(1L !in ids)
    }

    @Test fun theSameTripLineTwiceIsOneTripAndDeletingItLeavesNone() {
        val f = tmp.newFile("trips.tsv")
        val line = FileTripStore.encode(trip(7, NOW))
        f.writeText("$line\n$line\n" + FileTripStore.encode(trip(8, NOW + HOUR)) + "\n")
        val store = FileTripStore(f)
        assertEquals(listOf(8L, 7L), store.all().map { it.id })
        store.delete(7)
        assertEquals(listOf(8L), FileTripStore(f).all().map { it.id })
    }

    @Test fun confirmDeletesTheRecordThatWasArmedNeverOneSavedInBetween() {
        // Delete on trip 1, a new trip 2 saved and shown, Confirm: trip 2 is armed, nothing deleted
        val first = TwoTapDelete.tap(null, 1)
        assertEquals(TwoTapDelete.Tap(armed = 1, delete = null), first)
        val second = TwoTapDelete.tap(first.armed, 2)
        assertEquals(TwoTapDelete.Tap(armed = 2, delete = null), second)
        assertEquals("the second tap on the same record deletes it", TwoTapDelete.Tap(null, 2), TwoTapDelete.tap(second.armed, 2))
        assertEquals("nothing to delete: nothing armed", TwoTapDelete.Tap(null, null), TwoTapDelete.tap(5, null))
    }

    private companion object {
        const val MAX = 20
        const val NOW = 1_766_000_000_000L
        const val HOUR = 3_600_000L
    }
}
