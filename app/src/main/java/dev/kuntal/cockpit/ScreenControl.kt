package dev.kuntal.cockpit

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings as AndroidSettings
import androidx.core.app.NotificationManagerCompat
import dev.kuntal.cockpit.data.AppEntry
import dev.kuntal.cockpit.data.ScreenBlocking
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.voice.core.ScreenPrefs

/** The driver's screen-control choices as Meg and the accessibility service read them (ADR-0016). data/ knows no voice/, so here. */
fun Settings.screenPrefs(): ScreenPrefs = ScreenPrefs(on = screenControl, whileMoving = screenWhileMoving, blocked = screenBlocked)

/**
 * Screen control's place in this build and in Android: whether the accessibility service and the notification listener are in the
 * build at all (the plain phone demo has neither), whether the driver has switched them on, and the pages of Android's own settings
 * that switch them. Read again whenever Settings > Screen control comes back to the front.
 */
object ScreenAccess {
    private const val ACCESSIBILITY = "android.accessibilityservice.AccessibilityService"
    private const val LISTENER = "android.service.notification.NotificationListenerService"

    /** The driver's current choices, read at each call: for the accessibility service, which runs with no screen composed. */
    fun prefs(ctx: Context): ScreenPrefs = SettingsStore.get(ctx).flow.value.screenPrefs()

    /** This build carries an accessibility service (the -media phone demo and the head-unit builds do; the plain demo does not). */
    fun inBuild(ctx: Context): Boolean = declares(ctx, ACCESSIBILITY)

    /** This build carries the notification listener that tells Meg what Maps and the music apps show. */
    fun listenerInBuild(ctx: Context): Boolean = declares(ctx, LISTENER)

    private fun declares(ctx: Context, action: String): Boolean = try {
        ctx.packageManager.queryIntentServices(Intent(action).setPackage(ctx.packageName), PackageManager.GET_META_DATA).isNotEmpty()
    } catch (_: RuntimeException) { false }

    /** Cockpit's service is switched on in Android's Accessibility settings. */
    fun enabled(ctx: Context): Boolean = try {
        AndroidSettings.Secure.getString(ctx.contentResolver, AndroidSettings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
            .split(':').any { it.startsWith(ctx.packageName + "/") }
    } catch (_: SecurityException) { false }

    /** Cockpit has Notification access. */
    fun listenerEnabled(ctx: Context): Boolean = ctx.packageName in NotificationManagerCompat.getEnabledListenerPackages(ctx)

    /** Android 13 and later hold a sideloaded app's accessibility switch until "Allow restricted settings" in its app info. */
    val restricted: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    fun accessibilityPage(): Intent = Intent(AndroidSettings.ACTION_ACCESSIBILITY_SETTINGS)
    fun appInfoPage(ctx: Context): Intent =
        Intent(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.fromParts("package", ctx.packageName, null))
    fun listenerPage(): Intent = Intent(AndroidSettings.ACTION_NOTIFICATION_LISTENER_SETTINGS)

    /**
     * The first run's blocked list: the defaults plus every installed app whose name looks like money, once. Later the list is the
     * driver's own (an untick stays). Off the main thread: [installed] asks the package manager.
     */
    fun seed(store: SettingsStore, installed: () -> List<AppEntry>, own: String, seen: SeenApps? = null) {
        if (store.flow.value.screenSeeded) { seen?.tick(store, installed(), own); return }
        val apps = installed()
        val ticked = ScreenBlocking.firstRun(apps, own)
        store.update { s -> if (s.screenSeeded) s else s.copy(screenBlocked = s.screenBlocked + ticked, screenSeeded = true) }
        seen?.save(apps.mapTo(HashSet()) { it.pkg })
    }

    /** The packages the blocked list has looked at, in the app's preferences. Null before the first save. */
    class SeenApps(ctx: Context) {
        private val prefs = ctx.applicationContext.getSharedPreferences("screen_access", Context.MODE_PRIVATE)
        fun load(): Set<String>? = prefs.getString(KEY, null)?.split(',')?.filter { it.isNotEmpty() }?.toSet()
        fun save(pkgs: Set<String>) { prefs.edit().putString(KEY, pkgs.sorted().joinToString(",")).apply() }

        /** After the first run: a money app installed since is ticked too (guard G-10); an untick of one seen before stays. */
        fun tick(store: SettingsStore, apps: List<AppEntry>, own: String) {
            val before = load()
            val fresh = ScreenBlocking.later(apps, own, before)
            if (fresh.isNotEmpty()) store.update { s -> s.copy(screenBlocked = ScreenBlocking.clean(s.screenBlocked + fresh)) }
            save(before.orEmpty() + apps.map { it.pkg })
        }
        private companion object { const val KEY = "seen" }
    }
}
