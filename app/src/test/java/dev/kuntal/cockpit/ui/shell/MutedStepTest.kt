package dev.kuntal.cockpit.ui.shell

import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.MegCommand
import dev.kuntal.cockpit.voice.core.Outcome
import dev.kuntal.cockpit.voice.core.PlanContext
import dev.kuntal.cockpit.voice.core.Replies
import dev.kuntal.cockpit.voice.core.VolumePlan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Night M8 and M9: after a mute, "louder" comes back near the level the driver had (it came back at 2 of 30), and a slide to 0
 * then unmute comes back at the level the slide started from (it came back at 1). A unit with no audio service mutes to 0, as an
 * Android 11 stream reads 0 while muted.
 */
class MutedStepTest {
    private var now = 100_000L
    private fun vol() = SystemVolume(null, frozen = false) { now }

    @Test fun `at 10, mute, louder gives the next step up from 10 and unmutes`() {
        val v = vol()
        v.set(10); now += 10_000
        v.setMuted(true)
        assertEquals(0, v.level.value)
        assertEquals("Meg starts from the level before the mute", 10, v.stepFrom)
        v.step(1)
        assertEquals(11, v.level.value)
        assertFalse(v.muted)
    }

    @Test fun `quieter while muted leaves it muted`() {
        val v = vol()
        v.set(10); now += 10_000
        v.setMuted(true)
        v.step(-1)
        assertTrue(v.muted)
    }

    @Test fun `a quick slide from 14 to 0 then unmute comes back at 14`() {
        val v = vol()
        v.set(14); now += 10_000
        listOf(10, 5, 1, 0).forEach { v.set(it); now += 100 }
        assertTrue(v.muted)
        v.setMuted(false)
        assertEquals(14, v.level.value)
    }

    @Test fun `she says the number the bar will show, and that muted is as low as it goes`() {
        val r = Replies(Lang.En)
        val louder = VolumePlan.plan(MegCommand.Volume(step = 2), PlanContext(Lang.En, volumeMax = 30, volumeLevel = 14, volumeMuted = true), r)
        assertEquals("Volume 16.", (louder as Outcome.Done).says)
        val quieter = VolumePlan.plan(MegCommand.Volume(step = -2), PlanContext(Lang.En, volumeMax = 30, volumeLevel = 14, volumeMuted = true), r)
        assertEquals(r.alreadyMin(), (quieter as Outcome.Say).says)
    }
}
