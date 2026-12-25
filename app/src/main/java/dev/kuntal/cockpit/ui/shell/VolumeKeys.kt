package dev.kuntal.cockpit.ui.shell

import android.media.AudioManager
import android.view.KeyEvent
import android.view.Window

/**
 * The phone's volume keys while Cockpit is in front (night finding S23): Android's own volume panel used to come up over Cockpit, on
 * top of Cockpit's own volume card. The keys change the music stream with no system UI (flag 0); Android still announces the change,
 * and Cockpit's card shows it. In a call (any mode but normal) they are left to Android, so the call's volume still works.
 */
object VolumeKeys {
    /**
     * True when [keyCode] was a volume key and was handled here (the activity then consumes it). A key held down
     * comes again and again ([repeat] counts them): louder and softer go on, mute goes by the press alone, or it would flip on and off.
     */
    fun down(keyCode: Int, am: AudioManager?, repeat: Int = 0): Boolean {
        val direction = when (keyCode) {
            KeyEvent.KEYCODE_VOLUME_UP -> AudioManager.ADJUST_RAISE
            KeyEvent.KEYCODE_VOLUME_DOWN -> AudioManager.ADJUST_LOWER
            KeyEvent.KEYCODE_VOLUME_MUTE -> AudioManager.ADJUST_TOGGLE_MUTE
            else -> return false
        }
        if (am == null || am.mode != AudioManager.MODE_NORMAL) return false
        if (repeat > 0 && direction == AudioManager.ADJUST_TOGGLE_MUTE) return true
        return runCatching { am.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, 0); true }.getOrDefault(false)
    }

    /** The key's release goes with its press: consumed when the press was. */
    fun up(keyCode: Int, am: AudioManager?): Boolean = isVolume(keyCode) && am != null && am.mode == AudioManager.MODE_NORMAL

    /** The activity's window callback with the volume keys taken here first ([down], [up]); everything else as before. */
    fun wrap(base: Window.Callback, am: AudioManager?): Window.Callback = object : Window.Callback by base {
        override fun dispatchKeyEvent(e: KeyEvent): Boolean = when (e.action) {
            KeyEvent.ACTION_DOWN -> down(e.keyCode, am, e.repeatCount)
            KeyEvent.ACTION_UP -> up(e.keyCode, am)
            else -> false
        } || base.dispatchKeyEvent(e)
    }

    private fun isVolume(k: Int) = k == KeyEvent.KEYCODE_VOLUME_UP || k == KeyEvent.KEYCODE_VOLUME_DOWN || k == KeyEvent.KEYCODE_VOLUME_MUTE
}
