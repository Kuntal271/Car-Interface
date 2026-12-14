package dev.kuntal.cockpit.settings

import android.content.ComponentName
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.ResolveInfo
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import dev.kuntal.cockpit.SettingsStore
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.monkey.MonkeyHarness
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowChoreographer
import java.time.Duration

/** Apps with no apps at all, and apps installed or removed while the grid is open. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = MonkeyHarness.HEAD_UNIT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class AppsListTest {
    private val app get() = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)

    @Before fun setUp() {
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(MonkeyHarness.FRAME_MS))
        SettingsStore.get(app).update { Settings(spokenAlerts = false, bootSplash = false) }
    }

    private fun install(pkg: String, label: String) {
        val ai = ApplicationInfo().apply { packageName = pkg; nonLocalizedLabel = label }
        val ri = ResolveInfo().apply {
            activityInfo = ActivityInfo().apply { packageName = pkg; name = "$pkg.Main"; applicationInfo = ai; nonLocalizedLabel = label }
            nonLocalizedLabel = label
        }
        shadowOf(app.packageManager).addResolveInfoForIntent(launcher, ri)
        shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(pkg, "$pkg.Main"))
    }

    /** Lets the background read finish and its result reach the screen (the query runs on a real IO thread). */
    private fun settle(m: MonkeyHarness) = repeat(SETTLE_STEPS) { Thread.sleep(STEP_MS); m.idle(STEP_MS) }

    private fun broadcast(action: String, pkg: String) = app.sendBroadcast(Intent(action, Uri.parse("package:$pkg")))

    @Test fun noAppsSaysSoInsteadOfLoadingForever() {
        val m = MonkeyHarness(0)
        m.start("Apps", mapOf("noboot" to true)); settle(m)
        val text = screenText(m.activity.window.decorView)
        assertFalse("still says Loading: $text", text.any { it.startsWith("Loading apps") })
        assertTrue(text.toString(), "No apps to show" in text)
        m.finish()
    }

    @Test fun anAppInstalledOrRemovedWhileAppsIsOpenShowsUpAtOnce() {
        install("com.example.first", "First app")
        val m = MonkeyHarness(0)
        m.start("Apps", mapOf("noboot" to true)); settle(m)
        assertTrue("First app" in screenText(m.activity.window.decorView))
        install("com.example.second", "Second app")
        broadcast(Intent.ACTION_PACKAGE_ADDED, "com.example.second"); settle(m)
        assertTrue("an install shows without leaving Apps", "Second app" in screenText(m.activity.window.decorView))
        shadowOf(app.packageManager).removeResolveInfosForIntent(launcher, "com.example.first")
        broadcast(Intent.ACTION_PACKAGE_REMOVED, "com.example.first"); settle(m)
        assertFalse("a removed app's tile goes", "First app" in screenText(m.activity.window.decorView))
        m.finish()
    }

    private companion object {
        const val SETTLE_STEPS = 10
        const val STEP_MS = 100L
    }
}
