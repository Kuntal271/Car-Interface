package dev.kuntal.cockpit.settings

import android.Manifest
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.MainActivity
import dev.kuntal.cockpit.SettingsStore
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.testing.ComposeMain
import dev.kuntal.cockpit.testing.FreshViewModels
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Duration

/** Night round S44: leaving within 5 s of a start no longer leaves "Hey Meg" deaf; a start due after the stop does nothing. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = "w1280dp-h800dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MegStartTest {
    private val app get() = ApplicationProvider.getApplicationContext<android.app.Application>()

    private fun megStarts() = generateSequence { shadowOf(app).nextStartedService }.count { it.component?.className?.endsWith("MegService") == true }
    private fun idle(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    @Test fun leavingWithinFiveSecondsStartsMegWhileStillVisibleAndOnlyOnce() {
        SettingsStore::class.java.getDeclaredField("instance").apply { isAccessible = true }.set(null, null)
        SettingsStore.get(app).update { Settings(spokenAlerts = false, bootSplash = false) }
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
        ComposeMain.unstick(); FreshViewModels.reset()
        val c = Robolectric.buildActivity(MainActivity::class.java).create().start().resume()
        idle(1_000)
        megStarts()                                          // drop anything from before
        c.pause()
        assertEquals("started at the pause, while the screen is still visible", 1, megStarts())
        c.stop()
        idle(6_000)
        assertEquals("nothing more after the stop", 0, megStarts())
        c.destroy()
    }
}
