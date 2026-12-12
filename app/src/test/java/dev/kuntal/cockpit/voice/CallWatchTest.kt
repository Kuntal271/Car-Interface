package dev.kuntal.cockpit.voice

import dev.kuntal.cockpit.voice.core.CallWatch
import org.junit.Assert.assertEquals
import org.junit.Test

/** A call that starts while Meg listens, thinks or talks ends her turn; a finished turn stops watching. */
class CallWatchTest {
    private val queue = ArrayDeque<Pair<Runnable, Long>>()
    private var calling = false
    private var ended = 0
    private val watch = CallWatch({ calling }, { r, ms -> queue.addLast(r to ms) }) { ended++ }

    private fun tick() = queue.removeFirst().first.run()

    @Test fun aCallMidTurnEndsTheTurnOnce() {
        watch.start()
        tick(); tick()
        assertEquals(0, ended)
        calling = true
        tick()
        assertEquals(1, ended)
        assertEquals(0, queue.size)                                // it stops checking after ending the turn
    }

    @Test fun checksEveryHalfSecond() {
        watch.start()
        assertEquals(CallWatch.PERIOD_MS, queue.single().second)
    }

    @Test fun aClosedTurnNoLongerReacts() {
        watch.start()
        watch.stop()
        calling = true
        tick()
        assertEquals(0, ended)
        assertEquals(0, queue.size)
    }

    @Test fun aNewTurnReplacesTheOldWatch() {
        watch.start()
        watch.start()                                              // "which number?" reopens the mic: one watch, not two
        calling = true
        while (queue.isNotEmpty()) tick()
        assertEquals(1, ended)
    }
}
