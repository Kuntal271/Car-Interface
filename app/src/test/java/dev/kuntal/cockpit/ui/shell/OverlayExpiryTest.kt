package dev.kuntal.cockpit.ui.shell

import dev.kuntal.cockpit.data.Overlay
import dev.kuntal.cockpit.data.OverlayQueue
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

/** Arch #2: the host's expiry timer must keep going until nothing timed is left, or a banner can stay on screen for good. */
class OverlayExpiryTest {
    @Test fun everyTimedOverlayGoesAwayNotOnlyTheFirstToExpire() = runTest {
        val q = OverlayQueue()
        var shown: List<Overlay> = emptyList()
        val now = { testScheduler.currentTime }
        q.show(Overlay.LowFuel(9, null), 0)
        q.show(Overlay.Notice("Wi-Fi settings aren't available"), 1_000)
        val job = launch { expireLoop(q, now) { shown = q.shown(now()) } }
        testScheduler.advanceTimeBy(1_000)
        q.show(Overlay.Volume(12, 30), now())
        testScheduler.advanceTimeBy(9_000)
        testScheduler.runCurrent()
        assertEquals(emptyList<Overlay>(), shown)
        job.cancel()
    }
}
