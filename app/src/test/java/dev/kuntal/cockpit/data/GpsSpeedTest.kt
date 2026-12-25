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

    /** Night C23: fixes at 0, 1 and 4 s at 60, 60 and 38 km/h are a firm slowing over three seconds, not a hard stop in one. */
    @Test fun aLateFixIsDatedWhenItWasTakenAndIsNoHardStop() = runTest {
        val job = run()
        drive(30, 60.0)                                              // a steady drive first: the habits have a reference
        fixAt = currentTime; mps = 60 / 3.6; advanceTimeBy(1_000)
        advanceTimeBy(2_000)                                         // no new fix for three seconds: the last one read again
        fixAt = currentTime; mps = 38 / 3.6; advanceTimeBy(1_000)
        drive(30, 38.0)
        job.cancelAndJoin()
        assertTrue("stamps never go back", seen.zipWithNext().all { (a, b) -> b.tsMs >= a.tsMs })
        val r = TripRecorder()
        seen.forEach { r.accept(it) }
        assertEquals(0, r.flush()!!.habits!!.hardBrakes)
    }

    @Test fun aTrueHardStopIsStillOne() = runTest {
        val job = run()
        drive(30, 60.0)
        for (k in listOf(40.0, 20.0, 5.0)) drive(1, k)               // 20 km/h a second
        drive(20, 0.0)
        job.cancelAndJoin()
        val r = TripRecorder()
        seen.forEach { r.accept(it) }
        assertEquals(1, r.flush()!!.habits!!.hardBrakes)
    }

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

    private var speedless = false

    private fun TestScope.feedSource(next: suspend () -> Unit = { kotlinx.coroutines.delay(GpsSpeed.EVERY_MS) }) = GpsSpeed(
        start = { true }, stop = { }, speed = { fixAt?.takeUnless { speedless }?.let { mps to currentTime - it } }, now = { currentTime },
        fixAge = { fixAt?.let { currentTime - it } }, next = next,
    )

    private fun TestScope.runFeed(s: GpsSpeed) = launch { try { s.samples().collect { seen += it } } catch (e: IOException) { ended = e } }

    @Test fun fixesThatComeWithoutASpeedAreADashNotTheLastSpeed() = runTest {
        val job = runFeed(feedSource())
        drive(5, 60.0)
        speedless = true; drive(1, 60.0)
        speedless = false; drive(2, 60.0)
        assertTrue("one odd fix is no dash: $seen", seen.all { it.speedKmh != null })
        speedless = true; drive(10, 60.0)
        assertNull(seen.last().speedKmh)
        drive(5 * 60, 60.0)                                          // a receiver that gives none while the car stands
        assertNull("the fixes still come: not lost", ended)
        speedless = false; drive(2, 45.0)
        assertEquals(45.0, seen.last().speedKmh!!, 1e-6)
        job.cancelAndJoin()
    }

    @Test fun noFixAtAllStillEndsItWhateverTheLastOnesCarried() = runTest {
        runFeed(feedSource())
        drive(5, 60.0)
        speedless = true; drive(10, 60.0)
        advanceTimeBy(GpsSpeed.LOST_MS + 5_000); runCurrent()
        assertNotNull(ended)
    }

    /** Lite's speedometer was up to a second behind the fix, and now and then one was missed. */
    @Test fun eachFixIsReadAsItComesAndNoneIsMissed() = runTest {
        val fixes = kotlinx.coroutines.flow.MutableStateFlow(-1L)
        val shown = mutableListOf<Long>()
        val job = launch { feedSource(GpsSpeed.after(fixes)).samples().collect { seen += it; if (it.speedKmh != null) shown += currentTime } }
        advanceTimeBy(900)
        val came = mutableListOf<Long>()
        repeat(600) { i ->
            fixAt = currentTime; mps = (30 + i % 50) / 3.6; came += currentTime; fixes.value = currentTime
            advanceTimeBy(1_000L + if (i % 2 == 0) 40 else -40)
        }
        job.cancelAndJoin()
        val late = came.map { at -> shown.filter { it >= at }.minOrNull()?.minus(at) }
        assertTrue("ms after the fix: ${late.distinct()}", late.all { it != null && it <= 50 })
        assertEquals("every fix once", came, seen.filter { it.speedKmh != null }.map { it.tsMs }.distinct())
    }

    @Test fun waitingForFixesATunnelIsStillADashAndGoneIsStillGone() = runTest {
        val fixes = kotlinx.coroutines.flow.MutableStateFlow(-1L)
        runFeed(feedSource(GpsSpeed.after(fixes)))
        repeat(5) { fixAt = currentTime; mps = 60 / 3.6; fixes.value = currentTime; advanceTimeBy(1_000) }
        advanceTimeBy(20_000)
        assertNull(seen.last().speedKmh); assertNull(ended)
        advanceTimeBy(GpsSpeed.LOST_MS); runCurrent()
        assertNotNull(ended)
    }
}
