package dev.kuntal.cockpit.data

import dev.kuntal.cockpit.vehicle.VehicleSample
import dev.kuntal.cockpit.vehicle.VehicleSource
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/** What the link shows when a source ends, flaps or fails with something that is not the adapter's fault. */
@OptIn(ExperimentalCoroutinesApi::class)
class VehicleRepositoryLinkTest {
    /** Answers [answers] times, [periodMs] apart, then fails with [failure]; counts its starts and their times. */
    private class Flapping(val now: () -> Long, val answers: Int, val failure: Throwable = IOException("gone"), val periodMs: Long = 50) : VehicleSource {
        val starts = mutableListOf<Long>()
        override fun samples(): Flow<VehicleSample> = flow {
            starts += now()
            repeat(answers) { emit(VehicleSample(tsMs = now(), speedKmh = 10.0)); delay(periodMs) }
            throw failure
        }
    }

    @Test fun aSimulatorThatEndsNeverReadsLost() = runTest {
        val src = object : VehicleSource {
            override fun samples(): Flow<VehicleSample> = flow { emit(VehicleSample(tsMs = currentTime, speedKmh = 5.0)) }     // a replay file played to its end
        }
        val links = mutableListOf<Link>()
        val job = launch { VehicleRepository(src, simulated = true).states().collect { links += it.link } }
        advanceTimeBy(20_000); job.cancel()
        assertTrue("links: ${links.distinct()}", links.all { it == Link.Simulated })
    }

    @Test fun anAdapterThatAnswersOnceAndDropsBacksOff() = runTest {
        val src = Flapping({ currentTime }, answers = 1)
        val job = launch { VehicleRepository(src, simulated = false).states().collect { } }
        advanceTimeBy(40_000); job.cancel()
        val gaps = src.starts.zipWithNext { a, b -> b - a }
        // one answer each time was enough to go back to 1 s: a full re-initialisation every second for ever
        assertTrue("gaps $gaps", gaps.size >= 4 && gaps[3] >= 8_000)
    }

    @Test fun aSteadyLinkThatDropsRetriesQuicklyAgain() = runTest {
        val src = Flapping({ currentTime }, answers = 800)       // 40 s of answers, then a drop
        val job = launch { VehicleRepository(src, simulated = false).states().collect { } }
        advanceTimeBy(200_000); job.cancel()
        val gaps = src.starts.zipWithNext { a, b -> b - a }
        assertTrue("after a steady link the first retry is quick: $gaps", gaps.all { it <= 40_000 + 1_100 })
    }

    @Test fun aFailureThatIsNotTheAdaptersIsReportedAndStillRetried() = runTest {
        val bug = IllegalStateException("parser bug")
        val src = Flapping({ currentTime }, answers = 2, failure = bug)
        val reported = mutableListOf<Throwable>()
        val job = launch { VehicleRepository(src, simulated = false, onError = { reported += it }).states().collect { } }
        advanceTimeBy(5_000); job.cancel()
        assertTrue("reported: $reported", reported.isNotEmpty() && reported.all { it === bug })
        assertTrue("still retried: ${src.starts}", src.starts.size >= 2)
    }

    @Test fun anAdapterIoErrorIsNormalAndNotReported() = runTest {
        val reported = mutableListOf<Throwable>()
        val src = Flapping({ currentTime }, answers = 2)
        val job = launch { VehicleRepository(src, simulated = false, onError = { reported += it }).states().collect { } }
        advanceTimeBy(5_000); job.cancel()
        assertEquals(emptyList<Throwable>(), reported)
    }

    @Test fun resettingTripAWhileTheAdapterIsAwayShowsAtOnce() = runTest {
        val src = Flapping({ currentTime }, answers = 200)          // 10 s at 10 km/h, then the adapter is gone for good
        val last = mutableListOf<VehicleUiState>()
        val job = launch { VehicleRepository(src, simulated = false).states().collect { last += it } }
        advanceTimeBy(10_500)
        assertTrue(last.last().trip.distanceKm > 0.0)
        TripResets.a.set(true)
        advanceTimeBy(500)
        job.cancel()
        TripResets.a.set(false)
        assertEquals("the reset shows without waiting for the next answer", 0.0, last.last().trip.distanceKm, 0.0)
    }
}
