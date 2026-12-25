package dev.kuntal.cockpit.voice.android

import android.annotation.SuppressLint
import android.app.ActivityOptions
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Point
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.os.Bundle
import android.provider.Settings
import android.view.Display
import dev.kuntal.cockpit.data.AppWindow
import dev.kuntal.cockpit.data.PxRect

/**
 * The platform side of the music window (docs/INSTALL.md, "Songs and videos"): whether Android has freeform windows, where Cockpit's
 * content area is in real pixels, and the launch options that ask for a window there. Nothing here throws.
 */
internal class FreeformWindow(private val ctx: Context) {

    /** Whether Android will open freeform windows: the device feature, or `enable_freeform_support` set once over adb. */
    fun supported(): Boolean {
        if (ctx.packageManager.hasSystemFeature(PackageManager.FEATURE_FREEFORM_WINDOW_MANAGEMENT)) return true
        return try { Settings.Global.getInt(ctx.contentResolver, FREEFORM_SETTING, 0) != 0 } catch (_: SecurityException) { false }
    }

    /** Cockpit's content area in real pixels on the built-in display, or null when the display cannot be read. */
    fun bounds(): PxRect? {
        val display = ctx.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY) ?: return null
        val size = Point()
        @Suppress("DEPRECATION")        // the whole display, bars included: the launcher hides them and draws edge to edge
        display.getRealSize(size)
        return AppWindow.contentBounds(size.x, size.y)
    }

    /**
     * Launch options for a window at [b]; with [freeform] also the freeform windowing mode. Null when that variant cannot be built
     * (the mode is not available to this app, or the options themselves fail).
     */
    fun options(b: PxRect, freeform: Boolean): Bundle? = try {
        val o = ActivityOptions.makeBasic().setLaunchBounds(Rect(b.left, b.top, b.right, b.bottom))
        if (!freeform || setMode(o, WINDOWING_MODE_FREEFORM)) o.toBundle() else null
    } catch (_: IllegalArgumentException) { null }

    /**
     * Launch options that ask for the whole screen: an app last used in a window comes back in that window otherwise, on top of
     * Cockpit. Null where there are no such windows, or the mode cannot be asked for: the plain launch is then the whole screen.
     */
    fun fullScreen(): Bundle? {
        if (!supported()) return null
        val o = ActivityOptions.makeBasic()
        return if (setMode(o, WINDOWING_MODE_FULLSCREEN)) o.toBundle() else null
    }

    /**
     * ActivityOptions.setLaunchWindowingMode is hidden API: where the hidden-API policy blocks it the method is simply not found, and
     * the bounds alone still open a window on a display that supports freeform.
     */
    @SuppressLint("DiscouragedPrivateApi", "BlockedPrivateApi", "SoonBlockedPrivateApi")
    private fun setMode(o: ActivityOptions, mode: Int): Boolean = try {
        ActivityOptions::class.java.getMethod("setLaunchWindowingMode", Int::class.javaPrimitiveType).invoke(o, mode)
        true
    } catch (_: ReflectiveOperationException) {
        false
    } catch (_: SecurityException) {
        false
    } catch (_: IllegalArgumentException) {
        false
    }

    private companion object {
        const val FREEFORM_SETTING = "enable_freeform_support"      // Settings.Global.DEVELOPMENT_ENABLE_FREEFORM_WINDOWS_SUPPORT (hidden)
        const val WINDOWING_MODE_FULLSCREEN = 1                       // WindowConfiguration.WINDOWING_MODE_FULLSCREEN (hidden)
        const val WINDOWING_MODE_FREEFORM = 5                         // WindowConfiguration.WINDOWING_MODE_FREEFORM (hidden)
    }
}

/**
 * The one way Cockpit opens another app's screen or a system page (Wi-Fi, Bluetooth, an access switch): full screen. On a phone with
 * pop-up windows (the S24's "pop-up view") an app last used in a pop-up came back in it, floating over Cockpit, and the driver had to
 * close it by hand. Full screen is asked for where there are such windows; where the request is refused, the plain start. The
 * window the owner asked for (Settings > Display, music in a window) and side by side do not come through here. Never throws.
 */
object AppStarts {
    /** Opens [i] full screen. False when nothing on the unit opens it or Android refused it. */
    fun start(ctx: Context, i: Intent): Boolean {
        ComeBack.cancel()                              // the driver opened something: no timer brings Cockpit back over it
        return start(ctx, i) { intent, opts -> if (opts == null) ctx.startActivity(intent) else ctx.startActivity(intent, opts) }
            .also { if (it) Away.opened() }
    }

    /** [start] with [starter] (Context.startActivity) replaceable in tests. */
    internal fun start(ctx: Context, i: Intent, starter: (Intent, Bundle?) -> Unit): Boolean {
        val intent = Intent(i).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val full = runCatching { FreeformWindow(ctx).fullScreen() }.getOrNull()
        if (full != null) {
            try {
                starter(intent, full); return true
            } catch (_: ActivityNotFoundException) {
                return false
            } catch (_: SecurityException) {
                Unit                                    // the mode refused: the plain start below
            } catch (_: IllegalArgumentException) {
                Unit
            } catch (_: IllegalStateException) {
                Unit
            }
        }
        return runCatching { starter(intent, null) }.isSuccess   // a ROM can refuse with a SecurityException (a camera behind a permission)
    }
}
