package dev.kuntal.cockpit.voice.android

import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.voice.core.MediaCtl
import dev.kuntal.cockpit.voice.core.MediaOp
import dev.kuntal.cockpit.voice.core.MegUi
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** "Reset trip and volume ten", through a whole turn: the answer to the question decides what becomes of the rest. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class MegRestOfRequestTest {
    private class Host : MegHost {
        val did = mutableListOf<String>()
        override fun openScreen(screen: String) { did += "screen $screen" }
        override val volumeMax = 30
        override fun setVolume(level: Int) { did += "volume $level" }
        override fun stepVolume(step: Int) = Unit
        override fun mute(on: Boolean) = Unit
        override fun media(op: MediaOp): Boolean = true
        override fun control(ctl: MediaCtl) = true
    }

    private val ears = MegTurnTest.FakeEars()
    private val mouth = MegTurnTest.FakeMouth()
    private val host = Host()
    private val meg = MegController(
        ApplicationProvider.getApplicationContext(), MegParts(ears, mouth, MegTurnTest.FakeWake(), MegTurnTest.FakeBrain()) { false },
    ).also { it.host = host }

    @After fun end() = meg.shutdown()

    private fun settle(until: () -> Boolean) {
        val end = System.currentTimeMillis() + 5_000
        while (!until() && System.currentTimeMillis() < end) { Thread.sleep(5); shadowOf(Looper.getMainLooper()).idle() }
        assertTrue("timed out; ui=${meg.ui.value} said=${mouth.said}", until())
    }

    /** Asks for both, and answers the question about the first. */
    private fun answer(said: String) {
        meg.begin()
        ears.hear("reset trip and volume ten")
        settle { meg.ui.value is MegUi.Asking }
        mouth.finish()
        settle { ears.open }
        ears.hear(said)
        settle { mouth.said.size == 2 }
    }

    @Test fun noLeavesTheRestOfTheRequest() {
        answer("no")
        assertEquals(listOf("volume 10"), host.did)
        assertTrue("${mouth.said}", mouth.said.last().startsWith("Okay, leaving it. "))
    }

    @Test fun cancelDropsAllOfIt() {
        answer("cancel that")
        assertEquals(emptyList<String>(), host.did)
    }
}
