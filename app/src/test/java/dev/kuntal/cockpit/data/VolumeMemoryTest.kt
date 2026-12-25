package dev.kuntal.cockpit.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Night M9: unmute brings back the level the driver had, not the last step a slide or the knob passed on the way to 0. */
class VolumeMemoryTest {
    @Test fun `14 slid quickly to 0 comes back at 14`() {
        val m = VolumeMemory(14)
        var t = 10_000L
        listOf(10, 5, 1, 0).forEach { m.changed(it, t); t += 100 }
        assertEquals(14, m.restore(t + 60_000))
    }

    @Test fun `a run that ends at 5, then mute and unmute, gives 5`() {
        val m = VolumeMemory(14)
        var t = 10_000L
        listOf(12, 9, 5).forEach { m.changed(it, t); t += 100 }
        m.muting(); m.changed(0, t)
        assertEquals(5, m.restore(t + 1_000))
    }

    @Test fun `a level that stood for three seconds is the new one, even when the slide to 0 starts later`() {
        val m = VolumeMemory(14)
        m.changed(8, 10_000)
        m.changed(4, 13_500); m.changed(0, 13_600)
        assertEquals(8, m.restore(20_000))
    }

    @Test fun `the stream mute keeps the level, and that level comes back`() {
        val m = VolumeMemory(14)
        m.muting()
        assertEquals(14, m.restore(0))
    }

    @Test fun `never above 0, nothing to bring back`() = assertNull(VolumeMemory(0).restore(100_000))
}
