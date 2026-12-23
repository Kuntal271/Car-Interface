package dev.kuntal.cockpit.testing

import dev.kuntal.cockpit.voice.android.Meg

/**
 * Meg lives as long as the process and keeps the Application she was made with; Robolectric makes a new one for every test. A test
 * whose fake sound or installed apps she must see starts her anew here, as a new process does.
 */
object FreshMeg {
    fun reset() {
        Meg.current()?.cancel()
        Meg::class.java.getDeclaredField("instance").apply { isAccessible = true }.set(null, null)
    }
}
