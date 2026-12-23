package dev.kuntal.cockpit.settings

import dev.kuntal.cockpit.CockpitCopyIo
import dev.kuntal.cockpit.CockpitCore
import dev.kuntal.cockpit.daily.DailyBase
import dev.kuntal.cockpit.data.CopyFormat
import dev.kuntal.cockpit.data.FileTripStore
import dev.kuntal.cockpit.data.TripRecord
import dev.kuntal.cockpit.monkey.MonkeyHarness
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor

/**
 * qa-monkey's round 3, breaks 17 and 18 (docs/teams/findings/monkey.md, their MonkeyRound3Test as written): a copy into a full
 * history keeps the unit's own trips and adds what it says, twice adds nothing; a copy made while a drive is still being written
 * holds it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class CopyFullHistoryTest : DailyBase() {
    private fun trip(start: Long, km: Double) = TripRecord(start, start, start + 600_000, km, 40.0, 80.0, null, null, emptyList(), emptyList())
    private fun copyOf(trips: List<TripRecord>): CopyFormat.Read.Ok {
        val text = CopyFormat.write("phone", mapOf("trips" to trips.map(FileTripStore::encode)))
        return CopyFormat.read(text.length.toLong()) { text } as CopyFormat.Read.Ok
    }

    /** The unit's history is full; a copy brings older trips. What she says was added must be there, and the unit's own must stay. */
    @Test fun aCopyBroughtIntoAFullHistoryAddsWhatItSaysAndKeepsTheUnitsOwn() {
        settings { it.copy(demoData = false) }
        val now = System.currentTimeMillis()
        val store = CockpitCore.get(app).trips
        val own = List(FULL) { trip(now - it * DAY / 4, 10.0 + it) }
        own.forEach(store::add)
        val phone = List(20) { trip(now - (100 + it) * DAY, 500.0 + it) }
        val added = CockpitCopyIo.bringIn(app, copyOf(phone))
        val ids = store.all().map { it.id }.toSet()
        assertEquals("the unit's own trips that went", 0, own.count { it.id !in ids })
        assertEquals("said to be added, and there", added.trips, phone.count { it.id in ids })
    }

    /** "Brought in twice it adds nothing the second time" (CopyMerge), also when the history is full. */
    @Test fun aCopyBroughtInTwiceIntoAFullHistoryAddsNothingTheSecondTime() {
        settings { it.copy(demoData = false) }
        val now = System.currentTimeMillis()
        List(FULL) { trip(now - it * DAY / 4, 10.0 + it) }.forEach(CockpitCore.get(app).trips::add)
        val copy = copyOf(List(20) { trip(now - (100 + it) * DAY, 500.0 + it) })
        CockpitCopyIo.bringIn(app, copy)
        assertEquals("the second time", 0, CockpitCopyIo.bringIn(app, copy).trips)
    }

    /** The stores write their files behind the screen; the copy is made from the files. A trip on screen must be in the copy. */
    @Test fun aCopySavedRightAfterADriveHoldsThatDrive() {
        settings { it.copy(demoData = false) }
        val core = CockpitCore.get(app)
        val writer = CockpitCore::class.java.getDeclaredField("writer").apply { isAccessible = true }.get(core) as Executor
        val busy = CountDownLatch(1)
        writer.execute { busy.await() }                   // a slow stick or flash: the write waits its turn
        val t = trip(System.currentTimeMillis() - 700_000, 33.3)
        try {
            core.trips.add(t)
            assertTrue("in the history on screen", core.trips.all().any { it.id == t.id })
            val text = CockpitCopyIo.make(app)
            assertTrue("the copy lacks the last drive", FileTripStore.encode(t) in text)
        } finally { busy.countDown() }
    }

    private companion object {
        const val FULL = 200
        const val DAY = 86_400_000L
    }
}
