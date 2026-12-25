package dev.kuntal.cockpit.voice.android

import android.app.Application
import android.os.Handler
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.voice.core.CloseReplies
import dev.kuntal.cockpit.voice.core.CloseWhat
import dev.kuntal.cockpit.voice.core.CockpitAct
import dev.kuntal.cockpit.voice.core.CockpitDid
import dev.kuntal.cockpit.voice.core.Effect
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.LocalGrammar
import dev.kuntal.cockpit.voice.core.MediaCtl
import dev.kuntal.cockpit.voice.core.MediaOp
import dev.kuntal.cockpit.voice.core.MegCommand
import dev.kuntal.cockpit.voice.core.Replies
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The voice tester's findings 48 and 49 (docs/teams/findings/voice.md): closing one of Cockpit's own screens by name. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class MegBreakCloseTest {
    /** The cockpit with Drive on screen: a close of any other screen finds nothing to close, as CockpitActs answers. */
    private class Host : MegHost {
        val did = mutableListOf<Any>()
        override fun openScreen(screen: String) { did += screen }
        override val volumeMax = 30
        override fun setVolume(level: Int) = Unit
        override fun stepVolume(step: Int) = Unit
        override fun mute(on: Boolean) = Unit
        override fun media(op: MediaOp): Boolean { did += op; return true }
        override fun control(ctl: MediaCtl) = true
        override fun cockpit(act: CockpitAct): CockpitDid = CockpitDid.Nothing
    }

    @Test fun v48_closeSettingsLeavesTheDriveScreenAlone() {
        val h = Host()
        val says = AppCloser(ApplicationProvider.getApplicationContext<Application>(), Handler(Looper.getMainLooper()), { true }, { h }) { true }
            .close(Effect.Close(CloseWhat.Screen("settings")), Replies(Lang.En)).line!!
        assertEquals("Drive is on screen, Settings is not", emptyList<Any>(), h.did)
        assertNotEquals("she must not say it was closed", CloseReplies(Lang.En).screenClosed(), says)
    }

    /** Understood as the player's before it is ever a screen to close. */
    @Test fun v49_radioBandKaroStopsTheRadio() = assertEquals(MegCommand.Media(MediaOp.Pause), LocalGrammar.parse("radio band karo")?.command)
}
