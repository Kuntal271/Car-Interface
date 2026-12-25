package dev.kuntal.cockpit.ui.shell

import android.app.Application
import android.media.AudioManager
import android.view.KeyEvent
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** S23: the phone's volume keys change the music without Android's panel over Cockpit; in a call they stay Android's. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class VolumeKeysTest {
    private val am = ApplicationProvider.getApplicationContext<Application>().getSystemService(AudioManager::class.java)

    @Test fun theKeysChangeTheMusicAndAreConsumed() {
        am.setStreamVolume(AudioManager.STREAM_MUSIC, 5, 0)
        assertTrue(VolumeKeys.down(KeyEvent.KEYCODE_VOLUME_UP, am))
        assertEquals(6, am.getStreamVolume(AudioManager.STREAM_MUSIC))
        assertTrue(VolumeKeys.up(KeyEvent.KEYCODE_VOLUME_UP, am))
        assertTrue(VolumeKeys.down(KeyEvent.KEYCODE_VOLUME_DOWN, am))
        assertEquals(5, am.getStreamVolume(AudioManager.STREAM_MUSIC))
    }

    @Test fun inACallTheyAreAndroids() {
        am.mode = AudioManager.MODE_IN_CALL
        try {
            assertFalse(VolumeKeys.down(KeyEvent.KEYCODE_VOLUME_UP, am))
            assertFalse(VolumeKeys.up(KeyEvent.KEYCODE_VOLUME_UP, am))
        } finally { am.mode = AudioManager.MODE_NORMAL }
    }

    @Test fun theWindowTakesTheKeysFirstAndPassesTheRestOn() {
        var passed = 0
        val base = java.lang.reflect.Proxy.newProxyInstance(javaClass.classLoader, arrayOf(android.view.Window.Callback::class.java)) { _, m, _ ->
            if (m.name == "dispatchKeyEvent") { passed++; true } else if (m.returnType == java.lang.Boolean.TYPE) false else null
        } as android.view.Window.Callback
        val w = VolumeKeys.wrap(base, am)
        am.setStreamVolume(AudioManager.STREAM_MUSIC, 5, 0)
        assertTrue(w.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_VOLUME_UP)))
        assertEquals("not passed to Android's panel", 0, passed)
        w.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK))
        assertEquals("BACK goes on as before", 1, passed)
    }

    @Test fun otherKeysAreNotTouched() = assertFalse(VolumeKeys.down(KeyEvent.KEYCODE_BACK, am))
}
