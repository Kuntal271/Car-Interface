package dev.kuntal.cockpit.ui.shell

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.provider.MediaStore
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.kuntal.cockpit.data.AppEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Launch failures that are not "no such app" (arch #13), the dash cam id (PM #8) and app labels without the Apps screen (arch #3). */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [30])
class AppLaunchTest {
    private val ctx: Application = ApplicationProvider.getApplicationContext()

    /** A ROM that refuses the intent (a camera behind a permission, a disabled component). */
    private val refusing = object : ContextWrapper(ctx) {
        override fun startActivity(intent: Intent?) = throw SecurityException("not allowed")
    }

    @Test fun aRefusedStockLaunchIsFalseNotACrash() {
        assertFalse(AppLauncher.launch(refusing, "maps"))
    }

    @Test fun aRefusedAppLaunchIsFalseNotACrash() {
        install("com.example.music", "Music Box")
        assertFalse(InstalledApps.launch(refusing, AppEntry("Music Box", "com.example.music", "")))
    }

    @Test fun dashCamIsTheVideoCameraNotThePhotoCamera() {
        assertTrue(AppLauncher.launch(ctx, "dashcam"))
        assertEquals(MediaStore.INTENT_ACTION_VIDEO_CAMERA, shadowOf(ctx).nextStartedActivity?.action)
        assertEquals("No dash cam app found on this unit", AppLauncher.notFound("dashcam"))
    }

    @Test fun anAppLabelIsReadWithoutTheAppsScreenHavingBeenOpened() {
        install("com.example.music", "Music Box")
        assertEquals("Music Box", InstalledApps.label(ctx, "com.example.music"))
        assertTrue(InstalledApps.isInstalled(ctx, "com.example.music"))
    }

    @Test fun anUninstalledAppHasNoLabelRatherThanAPackageFragment() {
        assertNull(InstalledApps.label(ctx, "com.gone.music"))
        assertFalse(InstalledApps.isInstalled(ctx, "com.gone.music"))
    }

    private fun install(pkg: String, label: String) {
        val ai = ApplicationInfo().apply { packageName = pkg; name = label; nonLocalizedLabel = label }
        shadowOf(ctx.packageManager).installPackage(PackageInfo().apply { packageName = pkg; applicationInfo = ai })
        val c = ComponentName(pkg, "$pkg.Main")
        shadowOf(ctx.packageManager).addActivityIfNotPresent(c)
        shadowOf(ctx.packageManager).addIntentFilterForActivity(c, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
    }
}
