package dev.kuntal.cockpit.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Absurd inputs to the smoothing step and the glide loop: a bad reading or a bad frame time must never stick or burn frames. */
class SmootherHostileTest {
    private class Stop : RuntimeException()

    /** Frames the glide loop drew before it settled (or [max] when it never did); the final value. */
    private fun glide(start: Float, goal: () -> Float, max: Int = 2_000, tau: Float = 0.07f, onFrame: (Int) -> Unit = {}): Pair<Float, Int> {
        var v = start; var t = 0L; var n = 0
        runCatching {
            runBlocking {
                Smoother.glide(
                    goal = goal, value = { v }, set = { v = it }, tauSec = tau,
                    frame = { if (n == max) throw Stop(); onFrame(n); n++; t += Smoother.NOMINAL_FRAME_NS; t },
                    awaitMove = { throw Stop() },
                )
            }
        }.onFailure { if (it !is Stop) throw it }
        return v to n
    }

    @Test fun aNaNFrameTimeDoesNotPoisonTheValue() {
        assertEquals(10f, Smoother.step(10f, 20f, Float.NaN, 0.07f), 0f)
    }

    @Test fun aNaNReadingHoldsTheValueAndAValidOneAfterItIsReachedAgain() {
        assertEquals(10f, Smoother.step(10f, Float.NaN, 0.016f, 0.07f), 0f)
        // a value that already went NaN (or infinite) recovers on the next good reading instead of staying NaN forever
        assertEquals(20f, Smoother.step(Float.NaN, 20f, 0.016f, 0.07f), 0f)
        assertEquals(20f, Smoother.step(Float.POSITIVE_INFINITY, 20f, 0.016f, 0.07f), 0f)
    }

    @Test fun aZeroNegativeOrNaNTauMeansNoSmoothingNotAnExplosion() {
        for (tau in listOf(0f, -0.07f, Float.NaN, Float.NEGATIVE_INFINITY)) {
            assertEquals("tau $tau", 20f, Smoother.step(10f, 20f, 0.016f, tau), 0f)
        }
    }

    @Test fun huge_opposite_values_do_not_overflow_to_infinity() {
        val v = Smoother.step(-3e38f, 3e38f, 0.016f, 0.07f)
        assertTrue("was $v", v.isFinite())
    }

    @Test fun aLargeValueOneUlpFromItsGoalStillSettles() {
        // 10 000 000 and 10 000 001 are neighbouring floats: a 20 % step rounds back to where it was, so the old loop drew frames forever
        val (v, n) = glide(1e7f, { 1e7f + 1f })
        assertEquals(1e7f + 1f, v, 0f)
        assertTrue("drew $n frames", n < 100)
    }

    @Test fun aLargeValueWithASlowTauStillSettles() {
        val (v, n) = glide(1e6f, { 1e6f + 3f }, tau = 1f)
        assertEquals(1e6f + 3f, v, 0f)
        assertTrue("drew $n frames", n < 1_000)
    }

    @Test fun aNaNGoalIdlesAndTheNextRealGoalIsReached() {
        // a NaN goal never equals the value, so the loop scheduled a frame forever (and the value turned NaN for good)
        val (v, n) = glide(5f, { Float.NaN })
        assertEquals(5f, v, 0f)
        assertEquals(0, n)
        // the next real reading wakes it (awaitMove returns) and the value glides there
        var goal = Float.NaN; var v2 = 5f; var t = 0L; var woken = 0
        runCatching {
            runBlocking {
                Smoother.glide(
                    goal = { goal }, value = { v2 }, set = { v2 = it }, tauSec = 0.07f,
                    frame = { t += Smoother.NOMINAL_FRAME_NS; t },
                    awaitMove = { if (woken++ == 0) goal = 50f else throw Stop() },
                )
            }
        }.onFailure { if (it !is Stop) throw it }
        assertEquals(50f, v2, 0f)
    }

    @Test fun tinyFramesStillGlideRatherThanJump() {
        // one nanosecond frames move the value by less than its float resolution; that must not snap it to the goal
        val v = Smoother.step(100f, 200f, 1e-9f, 0.07f)
        assertTrue("was $v", v < 101f)
    }
}
