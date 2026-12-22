package dev.kuntal.cockpit.data

import dev.kuntal.cockpit.vehicle.VehicleSample
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/** The GPS as the only source of speed (Cockpit Lite): honest while it looks, in a tunnel, at a standstill and when it is gone. */
@OptIn(ExperimentalCoroutinesApi::class)
class GpsSpeedTest {
    private var fixAt: Long? = null          // when the last fix came, on the test's clock
    private var mps = 0.0
    private var allowed = true
    private var held = 0
    private val seen = mutableListOf<VehicleSample>()
    private var ended: Throwable? = null

    private fun TestScope.source() = GpsSpeed(
        start = { if (allowed) held++; allowed }, stop = { held-- },
        speed = { fixAt?.let { mps to currentTime - it } }, now = { currentTime },
    )

    private fun TestScope.run() = launch { try { source().samples().collect { seen += it } } catch (e: IOException) { ended = e } }

    /** [sec] seconds with a fresh fix each second at [kmh]. */
    private fun TestScope.drive(sec: Int, kmh: Double) = repeat(sec) { fixAt = currentTime; mps = kmh / 3.6; advanceTimeBy(1_000) }

    @Test fun oncePerSecondTheGpsSpeedInKmh() = runTest {
        val job = run()
        drive(10, 54.0)
        assertTrue("about one a second, saw ${seen.size}", seen.size in 9..11)
        assertEquals(54.0, seen.last().speedKmh!!, 1e-6)
        assertNull("nothing the GPS cannot know", seen.last().rpm)
        job.cancelAndJoin()
        assertEquals("the GPS is let go with the last reader", 0, held)
    }

    @Test fun lookingForTheSkyIsNoReadingHoweverLongItTakes() = runTest {
        val job = run()
        advanceTimeBy(20 * 60_000L)
        assertEquals(emptyList<VehicleSample>(), seen); assertNull(ended)
        drive(3, 30.0)
        assertEquals(30.0, seen.last().speedKmh!!, 1e-6)
        job.cancelAndJoin()
    }

    @Test fun aFixRememberedFromThisMorningIsNotASpeedAndDoesNotStopTheSearch() = runTest {
        advanceTimeBy(60 * 60_000L)
        fixAt = 0; mps = 20.0
        val job = run()
        advanceTimeBy(5 * 60_000L)
        assertEquals("72 km/h in the garage", emptyList<VehicleSample>(), seen); assertNull(ended)
        job.cancelAndJoin()
    }

    @Test fun aTunnelIsADashAndThenTheSpeedAgain() = runTest {
        val job = run()
        drive(5, 60.0)
        advanceTimeBy(60_000)
        assertNull("never the last speed as if it were live", seen.last().speedKmh)
        assertNull(ended)
        drive(2, 45.0)
        assertEquals(45.0, seen.last().speedKmh!!, 1e-6)
        job.cancelAndJoin()
    }

    @Test fun standingStillIsZeroNotAWalk() = runTest {
        val job = run()
        drive(5, 2.4)
        assertTrue(seen.isNotEmpty() && seen.all { it.speedKmh == 0.0 })
        job.cancelAndJoin()
    }

    @Test fun goneForGoodEndsItAsAnAdapterThatWentAway() = runTest {
        run()
        drive(5, 60.0)
        advanceTimeBy(GpsSpeed.LOST_MS + 5_000); runCurrent()
        assertNotNull(ended); assertEquals(0, held)
    }

    @Test fun notAllowedIsALostLinkToTryAgain() = runTest {
        allowed = false
        run(); runCurrent()
        assertNotNull(ended); assertEquals(0, held)
    }
}
