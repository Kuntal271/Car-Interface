package dev.kuntal.cockpit.voice.android

import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.voice.core.MediaCtl
import dev.kuntal.cockpit.voice.core.MediaOp
import dev.kuntal.cockpit.voice.core.MegUi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Found by the demo film: after a volume change she said "the cockpit is closed" because a let's null fell through an elvis. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class MegControllerReplyTest {
    private class Host : MegHost {
        val did = mutableListOf<String>()
        override fun openScreen(screen: String) { did += "screen $screen" }
        override val volumeMax = 15
        override fun setVolume(level: Int) { did += "volume $level" }
        override fun stepVolume(step: Int) { did += "step $step" }
        override fun mute(on: Boolean) { did += "mute $on" }
        override fun media(op: MediaOp) = true
        override fun control(ctl: MediaCtl): Boolean { did += "control $ctl"; return true }
    }

    private fun says(text: String, host: MegHost?): String {
        val meg = MegController(ApplicationProvider.getApplicationContext())
        meg.host = host
        meg.inject(text)
        // Planning runs on its own thread and posts back to main.
        val until = System.currentTimeMillis() + WAIT_MS
        while (meg.ui.value !is MegUi.Speaking && System.currentTimeMillis() < until) {
            Thread.sleep(POLL_MS)
            shadowOf(Looper.getMainLooper()).idle()
        }
        val ui = meg.ui.value
        meg.shutdown()
        return (ui as MegUi.Speaking).says
    }

    @Test fun doneHostActionsGiveThePlannedReply() {
        for (line in listOf("volume ten", "volume up", "mute", "unmute", "forward 30 seconds", "shuffle on")) {
            val host = Host()
            val said = says(line, host)
            assertTrue("$line did nothing", host.did.isNotEmpty())
            assertFalse("$line: $said", said.contains("closed"))
        }
    }

    @Test fun noHostSaysTheCockpitIsClosed() {
        assertEquals(true, says("volume ten", null).contains("closed"))
    }

    private companion object {
        const val WAIT_MS = 5_000L
        const val POLL_MS = 10L
    }
}
