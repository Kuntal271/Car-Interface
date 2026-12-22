package dev.kuntal.cockpit.ui.shell

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import dev.kuntal.cockpit.data.AppEntry
import dev.kuntal.cockpit.data.AppIndex
import dev.kuntal.cockpit.data.RecentApps
import dev.kuntal.cockpit.voice.android.OpenedApps
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import java.util.concurrent.ConcurrentHashMap

/** Reads the launchable apps from the package manager. The list logic itself (ordering, search) lives in [AppIndex]. */
object InstalledApps {
    /** The last list read from the package manager: shown at once on the next visit to Apps while a fresh query runs behind it. */
    @Volatile var lastQuery: List<AppEntry> = emptyList()
        private set

    fun query(ctx: Context): List<AppEntry> {
        val pm = ctx.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        // A package manager that throws (TransactionTooLargeException with thousands of apps) or an app with a hostile label must not take the launcher down.
        val all = try {
            pm.queryIntentActivities(intent, 0).mapNotNull { ri ->
                try { AppEntry(AppIndex.cleanLabel(ri.loadLabel(pm).toString(), fallback = ri.activityInfo.packageName), ri.activityInfo.packageName, ri.activityInfo.name) }
                catch (_: Exception) { null }
            }
        } catch (_: Exception) { emptyList() }
        return AppIndex.visible(all, own = ctx.packageName).also { lastQuery = it }
    }

    /**
     * Opens the activity the tile stands for (an app with two launcher icons has two tiles), else the package's own launch intent
     * (Home shortcuts know only the package). Any refusal (not installed, a SecurityException on some ROMs) is false, never a crash.
     */
    fun launch(ctx: Context, app: AppEntry): Boolean {
        if (app.activity.isNotBlank()) {
            val exact = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setClassName(app.pkg, app.activity)
            if (start(ctx, exact)) { OpenedApps.opened(app.pkg); return true }
        }
        val i = try { ctx.packageManager.getLaunchIntentForPackage(app.pkg) } catch (_: Exception) { null } ?: return false
        return start(ctx, i).also { if (it) OpenedApps.opened(app.pkg) }
    }
    private fun start(ctx: Context, i: Intent): Boolean =
        try { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true } catch (_: Exception) { false }

    /** Reading the whole app list goes on the IO pool, never [iconDispatcher]: it would hold up the icons the screen is waiting for. */
    val queryDispatcher: CoroutineDispatcher = Dispatchers.IO

    private val labels = ConcurrentHashMap<String, String>()

    /** An app's name if it is already known (cache or the last full query): cheap enough for the first frame. */
    fun cachedLabel(pkg: String): String? = labels[pkg] ?: lastQuery.firstOrNull { it.pkg == pkg }?.label

    /**
     * An app's own name, read from the package manager when it is not known yet (a Home shortcut on a cold start, before Apps was
     * ever opened). Null when the app is not installed: the caller shows that, never a fragment of the package name.
     * Call off the main thread ([iconDispatcher], with the icon).
     */
    fun label(ctx: Context, pkg: String): String? {
        cachedLabel(pkg)?.let { return it }
        val pm = ctx.packageManager
        return try {
            val raw = pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
            AppIndex.cleanLabel(raw, fallback = pkg).also { labels[pkg] = it }
        } catch (_: Exception) { null }          // NameNotFoundException (not installed), or a package manager that throws
    }

    /** Whether [pkg] is installed now (a removed shortcut app shows as such). Call off the main thread. */
    fun isInstalled(ctx: Context, pkg: String): Boolean =
        try { ctx.packageManager.getApplicationInfo(pkg, 0); true } catch (_: Exception) { labels.remove(pkg); false }

    private val icons = object : LruCache<String, ImageBitmap>(96) {}      // 96 icons at 112 px is about 5 MB

    /** A cached icon, or null. Cheap enough for the main thread: a tile that scrolls back into view shows its icon in its first frame. */
    fun cachedIcon(pkg: String): ImageBitmap? = icons.get(pkg)

    /** Icon decoding is bounded to two threads (the IO pool would otherwise start up to 64 on a fast fling through 300 apps). */
    @OptIn(ExperimentalCoroutinesApi::class)
    val iconDispatcher: CoroutineDispatcher = Dispatchers.IO.limitedParallelism(2)

    /** App icon as a 112 px bitmap (shown at 56 dp). Call off the main thread. */
    fun icon(ctx: Context, pkg: String): ImageBitmap? {
        icons.get(pkg)?.let { return it }
        // An icon that cannot be loaded or drawn (broken vector, missing resource, out of memory) is an app without an icon, not a crash.
        return try {
            val d = ctx.packageManager.getApplicationIcon(pkg)
            val bmp = Bitmap.createBitmap(112, 112, Bitmap.Config.ARGB_8888)
            d.setBounds(0, 0, 112, 112); d.draw(Canvas(bmp))
            bmp.asImageBitmap().also { icons.put(pkg, it) }
        } catch (_: Exception) { null } catch (_: OutOfMemoryError) { null }
    }

    private const val PREFS = "cockpit"
    private const val KEY_RECENT = "recent_apps"
    fun recents(ctx: Context): List<String> = RecentApps.parse(
        try { ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_RECENT, "") ?: "" } catch (_: ClassCastException) { "" },       // a damaged file can hold another type under this key
    )
    fun remember(ctx: Context, pkg: String) {
        val sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        sp.edit().putString(KEY_RECENT, RecentApps.serialise(RecentApps.touch(recents(ctx), pkg))).apply()
    }
}
