package dev.kuntal.cockpit.source

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.kuntal.cockpit.data.AudioArbiter
import dev.kuntal.cockpit.data.OtherApp
import dev.kuntal.cockpit.data.Voice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/** The arbiter over the platform's audio focus: Meg's usage, one hold, given back after the linger, nothing kept once quiet. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [30])
class CockpitAudioTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private val am get() = shadowOf(ctx.getSystemService(AudioManager::class.java))

    @Test fun `focus changes from other apps map to what the voices do`() {
        assertEquals(OtherApp.Duck, CockpitAudio.other(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK))
        assertEquals(OtherApp.Pause, CockpitAudio.other(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT))
        assertEquals(OtherApp.Lost, CockpitAudio.other(AudioManager.AUDIOFOCUS_LOSS))
        assertEquals(OtherApp.Gain, CockpitAudio.other(AudioManager.AUDIOFOCUS_GAIN))
        assertNull(CockpitAudio.other(12345))
    }

    @Test fun `one arbiter per app, so Meg and the prompts share it`() {
        assertSame(CockpitAudio.of(ctx), CockpitAudio.of(ctx.applicationContext))
    }

    @Test fun `Meg's sentence asks for focus as an assistant, and it is given back once she is quiet`() {
        val a = CockpitAudio.of(ctx)
        val p = AudioArbiter.Part(Voice.Meg, play = {})
        a.say(p)
        val req = am.lastAudioFocusRequest
        assertNotNull(req)
        assertEquals(AudioAttributes.USAGE_ASSISTANT, req!!.audioFocusRequest.audioAttributes.usage)
        assertEquals(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK, req.audioFocusRequest.focusGain)
        assertTrue(a.holds)
        a.done(p)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(AudioArbiter.LINGER_MS + 50))
        assertFalse("given back after the linger: the music comes back", a.holds)
        assertNotNull(am.lastAbandonedAudioFocusRequest)
    }

    @Test fun `a prompt asks with the navigation-guidance usage`() {
        val a = CockpitAudio.of(ctx)
        a.say(AudioArbiter.Part(Voice.Nav, play = {}))
        assertEquals(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE, am.lastAudioFocusRequest!!.audioFocusRequest.audioAttributes.usage)
        a.drop(Voice.Nav)
    }
}
