package dev.kuntal.cockpit.data

import dev.kuntal.cockpit.data.CarryOn.Step
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** "Music carries on": when the first start of a drive sends one play, and every case where it never does. */
class CarryOnTest {
    private val now = 1_800_000_000_000L
    private val ok = CarryOn.Moment(
        enabled = true, last = CarryOn.Last(playing = true, atMs = now - 3_600_000), nowMs = now, msSinceStart = 5_000, fired = false,
        inCall = false, playing = false, reversing = false, touched = false, helloFirst = false,
    )

    @Test fun `music playing as the last drive ended, an hour ago, plays at the start`() = assertEquals(Step.Play, CarryOn.step(ok))

    @Test fun `off by default and off means never`() {
        assertFalse(Settings().carryOnMusic)
        assertEquals(Step.Never, CarryOn.step(ok.copy(enabled = false)))
    }

    @Test fun `paused by the driver, or no music known, never`() {
        assertEquals(Step.Never, CarryOn.step(ok.copy(last = ok.last!!.copy(playing = false))))
        assertEquals(Step.Never, CarryOn.step(ok.copy(last = null)))
    }

    @Test fun `more than 24 hours ago never`() {
        assertEquals(Step.Never, CarryOn.step(ok.copy(last = CarryOn.Last(true, now - CarryOn.WITHIN_MS - 1))))
        assertEquals(Step.Play, CarryOn.step(ok.copy(last = CarryOn.Last(true, now - CarryOn.WITHIN_MS))))
    }

    @Test fun `a clock behind the last drive is not set yet - it waits, only for the start, and only while nothing else says never`() {
        val behind = ok.copy(nowMs = 0)
        assertEquals(Step.Wait, CarryOn.step(behind))
        assertEquals(Step.Never, CarryOn.step(behind.copy(msSinceStart = CarryOn.START_WINDOW_MS + 1)))
        assertEquals(Step.Never, CarryOn.step(behind.copy(touched = true)))
        assertEquals(Step.Never, CarryOn.step(behind.copy(playing = true)))
        assertEquals(Step.Never, CarryOn.step(behind.copy(enabled = false)))
    }

    @Test fun `over a call it waits, and never plays over it`() = assertEquals(Step.Wait, CarryOn.step(ok.copy(inCall = true)))

    @Test fun `in reverse it waits`() = assertEquals(Step.Wait, CarryOn.step(ok.copy(reversing = true)))

    @Test fun `over something already playing never`() = assertEquals(Step.Never, CarryOn.step(ok.copy(playing = true)))

    @Test fun `after the driver touched any media control never`() = assertEquals(Step.Never, CarryOn.step(ok.copy(touched = true)))

    @Test fun `once per start`() = assertEquals(Step.Never, CarryOn.step(ok.copy(fired = true)))

    @Test fun `Meg's hello of the day comes first`() = assertEquals(Step.Wait, CarryOn.step(ok.copy(helloFirst = true)))

    @Test fun `before the engine runs it waits, and long into the drive it is not sent`() {
        assertEquals(Step.Wait, CarryOn.step(ok.copy(msSinceStart = -1)))
        assertEquals(Step.Never, CarryOn.step(ok.copy(msSinceStart = CarryOn.START_WINDOW_MS + 1)))
    }

    @Test fun `the volume stays as it was, never above 60 percent on its own`() {
        assertEquals(12, CarryOn.volume(12, 30))
        assertEquals(18, CarryOn.volume(27, 30))
        assertEquals(9, CarryOn.volume(15, 15))
    }

    @Test fun `nothing heard within 8 s gives up`() {
        assertFalse(CarryOn.after(7_999, heard = false))
        assertTrue(CarryOn.after(8_000, heard = false))
        assertTrue(CarryOn.after(1_000, heard = true))
    }
}
