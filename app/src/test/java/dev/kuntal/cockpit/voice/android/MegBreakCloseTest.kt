package dev.kuntal.cockpit.voice.android

import android.app.Application
import android.os.Handler
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.voice.core.CloseWhat
import dev.kuntal.cockpit.voice.core.Effect
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.MediaCtl
import dev.kuntal.cockpit.voice.core.MediaOp
import dev.kuntal.cockpit.voice.core.Replies
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The voice tester's findings 48 and 49 (docs/teams/findings/voice.md): closing one of Cockpit's own screens by name. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class MegBreakCloseTest {
    private class Host(override val cockpitScreen: String?) : MegHost {
        val did = mutableListOf<Any>()
        override fun openScreen(screen: String) { did += screen }
        override val volumeMax = 30
        override fun setVolume(level: Int) = Unit
        override fun stepVolume(step: Int) = Unit
        override fun mute(on: Boolean) = Unit
        override fun media(op: MediaOp): Boolean { did += op; return true }
        override fun control(ctl: MediaCtl) = true
    }

    private fun close(h: Host, key: String) =
        AppCloser(ApplicationProvider.getApplicationContext<Application>(), Handler(Looper.getMainLooper()), { true }, { h }) { true }
            .close(Effect.Close(CloseWhat.Screen(key)), Replies(Lang.En))

    @Test fun v48_closeSettingsLeavesTheDriveScreenAlone() {
        val h = Host("Drive")
        close(h, "settings")
        assertEquals("Drive is on screen, Settings is not", emptyList<Any>(), h.did)
    }

    @Test fun v49_radioBandKaroStopsTheRadio() {
        val h = Host("Radio")
        close(h, "radio")
        assertTrue("did ${h.did}", MediaOp.Pause in h.did)
    }
}
