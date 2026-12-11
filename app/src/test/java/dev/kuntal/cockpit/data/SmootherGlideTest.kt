package dev.kuntal.cockpit.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The frame loop behind smoothed(): it must keep moving when samples arrive faster than frames, and idle when settled. */
class SmootherGlideTest {
    private class Stop : RuntimeException()

    /** Run the loop for [frames] frames of [frameMs]; [onFrame] runs before each frame (a new sample, say). Returns frames drawn. */
    private fun run(start: Float, goal: () -> Float, frames: Int, frameMs: Long, light: Boolean = false, onFrame: () -> Unit = {}): Pair<Float, Int> {
        var v = start; var t = 0L; var n = 0
        runCatching {
            runBlocking {
                Smoother.glide(
                    goal = goal, value = { v }, set = { v = it }, tauSec = 0.07f,
                    frame = { if (n == frames) throw Stop(); n++; onFrame(); t += frameMs * 1_000_000; t },
                    awaitMove = { throw Stop() },
                    light = { light },
                )
            }
        }.onFailure { if (it !is Stop) throw it }
        return v to n
    }

    @Test fun keepsMovingWhenSamplesArriveFasterThanFrames() {
        // 20 Hz samples, 10 fps frames: a new goal lands before every frame. The old collectLatest loop restarted on each one and froze.
        var goal = 1f
        val (v, _) = run(0f, { goal }, frames = 20, frameMs = 100) { goal = 3000f + goal % 7 }
        assertTrue("value moved to the goal, was $v", v > 2900f)
    }

    @Test fun movesOnTheFirstFrame() {
        val (v, n) = run(0f, { 100f }, frames = 1, frameMs = 16)
        assertEquals(1, n)
        assertTrue(v > 0f)
    }

    @Test fun settledValueSchedulesNoFrames() {
        val (v, n) = run(42f, { 42f }, frames = 10, frameMs = 16)
        assertEquals(0, n); assertEquals(42f, v, 0f)
    }

    @Test fun lightModeStepsEverySecondFrameAtTheSameSpeed() {
        val full = run(0f, { 100f }, frames = 6, frameMs = 16).first
        val light = run(0f, { 100f }, frames = 6, frameMs = 16, light = true).first
        assertEquals(full, light, 1f)
    }
}
