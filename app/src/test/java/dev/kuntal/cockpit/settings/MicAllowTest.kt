package dev.kuntal.cockpit.settings

import android.Manifest
import android.os.Looper
import android.provider.Settings as AndroidSettings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.ReadyAccess
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.testing.ComposeMain
import dev.kuntal.cockpit.ui.screens.MegHooks
import dev.kuntal.cockpit.ui.screens.MegPage
import dev.kuntal.cockpit.ui.theme.DesignCanvas
import dev.kuntal.cockpit.voice.core.WakeCheck
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Duration

/** Night round S47: with the microphone refused, Settings > Meg offers "Allow", which asks, or opens Cockpit's page once refused for good. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = "w1280dp-h800dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MicAllowTest {
    private val app get() = ApplicationProvider.getApplicationContext<android.app.Application>()
    private var retried = 0

    private fun page(): ComponentActivity {
        ComposeMain.unstick()
        val a = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        val hooks = MegHooks(null, MutableStateFlow(WakeCheck(WakeCheck.NO_MIC)), { retried++ })
        a.setContent { DesignCanvas { MegPage(Settings(), {}, hooks) {} } }
        idle()
        return a
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500))

    private fun tap(a: ComponentActivity, label: String) {
        val c = textNodes(a.window.decorView).first { it.first == label }.second.boundsInRoot.center
        val t = android.os.SystemClock.uptimeMillis()
        for (act in listOf(android.view.MotionEvent.ACTION_DOWN, android.view.MotionEvent.ACTION_UP)) {
            android.view.MotionEvent.obtain(t, t + 50, act, c.x, c.y, 0).also { a.window.decorView.dispatchTouchEvent(it); it.recycle() }
            idle()
        }
    }

    @Test fun allowAsksForTheMicrophoneInsteadOfRepeatingTheRefusal() {
        app.getSharedPreferences("ready", 0).edit().clear().commit()
        val a = page()
        val text = screenText(a.window.decorView)
        assertTrue(text.toString(), "Microphone not allowed" in text && "Allow \u203A" in text)
        assertFalse(text.toString(), "Try again \u203A" in text)
        tap(a, "Allow \u203A")
        assertTrue("asked on screen", Manifest.permission.RECORD_AUDIO in (shadowOf(a).lastRequestedPermission?.requestedPermissions ?: emptyArray()))
        assertEquals("no retry of a refusal", 0, retried)
    }

    @Test fun refusedForGoodItOpensCockpitsOwnPage() {
        ReadyAccess.markAsked(app, listOf(Manifest.permission.RECORD_AUDIO))       // asked before; Robolectric never explains again
        val a = page()
        while (shadowOf(app).nextStartedActivity != null) Unit
        tap(a, "Allow \u203A")
        assertEquals(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS, shadowOf(app).nextStartedActivity?.action)
    }
}
