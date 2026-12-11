package dev.kuntal.cockpit.vehicle

import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Stress review: recorded sessions that are short, out of order, damaged or huge. */
class ReplayHostileTest {
    private fun s(t: Long) = VehicleSample(tsMs = t, rpm = 800.0)

    /** A recording cut after one line (connect, one poll, link lost) looped with no pause: the collector's thread never got a break. */
    @Test fun aOneLineRecordingLoopsAtTheCycleFloorNotFlatOut() = runTest {
        val sleeps = mutableListOf<Long>()
        ReplaySource(listOf(s(5)), now = { 0 }, sleep = { sleeps += it }).samples().take(100).toList()
        assertEquals(99, sleeps.size)
        assertTrue(sleeps.all { it >= MIN_CYCLE_MS })
    }

    @Test fun timestampsThatRepeatOrGoBackwardsStillPause() = runTest {
        val sleeps = mutableListOf<Long>()
        ReplaySource(listOf(s(100), s(100), s(50), s(60)), loop = false, now = { 0 }, sleep = { sleeps += it }).samples().toList()
        assertEquals(listOf(MIN_CYCLE_MS, MIN_CYCLE_MS, 10L), sleeps)
    }

    @Test fun aLoopedRecordingPausesBetweenTheEndAndTheStart() = runTest {
        val sleeps = mutableListOf<Long>()
        ReplaySource(listOf(s(0), s(500)), now = { 0 }, sleep = { sleeps += it }).samples().take(4).toList()
        assertEquals(listOf(500L, MIN_CYCLE_MS, 500L), sleeps)
    }

    @Test fun aDamagedFileYieldsOnlyItsGoodLinesAndAHugeOneIsBounded() {
        val good = SessionCsv.line(s(1))
        val lines = sequenceOf(SessionCsv.HEADER, "\u0000\u0000", good, good.dropLast(3), "1,".repeat(10_000), "9".repeat(5_000) + ",,,,,,,,,,,,", good)
        assertEquals(2, SessionCsv.read(lines).size)
        // ten hours at 25 Hz; the replay must not try to hold more than it can show
        val t0 = System.nanoTime()
        val many = SessionCsv.read(generateSequence(0L) { it + 40 }.take(900_000).map { SessionCsv.line(VehicleSample(it, 800.0, 50.0, 90.0)) })
        val ms = (System.nanoTime() - t0) / 1_000_000
        println("STRESS replay: parsing 900k lines kept ${many.size} samples in $ms ms")
        assertTrue(many.size <= SessionCsv.MAX_REPLAY)
    }
}
