package dev.kuntal.cockpit

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.provider.Settings as AndroidSettings
import androidx.core.app.NotificationManagerCompat
import dev.kuntal.cockpit.data.ReadyItem
import dev.kuntal.cockpit.data.ReadyRows
import dev.kuntal.cockpit.data.ReadyState
import dev.kuntal.cockpit.source.LocationFeed
import dev.kuntal.cockpit.source.MediaListener
import dev.kuntal.cockpit.ui.shell.FrontAccess
import dev.kuntal.cockpit.voice.android.WakeWord
import java.io.File

/**
 * What Android says about each "Ready to drive" item (backlog 20), read afresh at each call: the page calls [states] when it opens and
 * each time the driver comes back to it. Which runtime permissions were asked before is kept here ([markAsked]), so a refusal for
 * good (no dialog any more) is told apart from one never asked.
 */
object ReadyAccess {
    private const val PREFS = "ready"
    /** The runtime permissions behind each item that has a dialog (the first one is the item's own). */
    val PERMS: Map<ReadyItem, List<String>> = mapOf(
        ReadyItem.Mic to listOf(Manifest.permission.RECORD_AUDIO),
        ReadyItem.Location to listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
        ReadyItem.Contacts to listOf(Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE),
    )

    fun states(ctx: Context, wakeStatus: String?): Map<ReadyItem, ReadyState> = ReadyItem.entries.associateWith { item ->
        when (item) {
            ReadyItem.Mic, ReadyItem.Contacts -> permState(ctx, item)
            ReadyItem.Location -> location(ctx)
            else -> ReadySystem.state(ctx, item, wakeStatus)
        }
    }

    internal fun granted(ctx: Context, perm: String) = ctx.checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED

    /** All of [item]'s permissions: OK; any missing: refused for good when the first missing one would no longer be asked. */
    private fun permState(ctx: Context, item: ReadyItem): ReadyState {
        val perms = PERMS.getValue(item).filter { declared(ctx, it) }
        val missing = perms.firstOrNull { !granted(ctx, it) }
        return when {
            perms.isEmpty() -> ReadyState.NotInBuild
            missing == null -> ReadyState.Ok
            refused(ctx, missing) -> ReadyState.Refused
            else -> ReadyState.Missing
        }
    }

    /** Precise is OK; approximate alone is not (the map cannot follow the car); neither is missing or refused. */
    private fun location(ctx: Context): ReadyState = when {
        // allowed, but the unit's own location switch is off: nothing comes, whatever Cockpit may do
        !LocationFeed.of(ctx).enabled -> ReadyState.SwitchedOff
        granted(ctx, Manifest.permission.ACCESS_FINE_LOCATION) -> ReadyState.Ok
        granted(ctx, Manifest.permission.ACCESS_COARSE_LOCATION) -> ReadyState.Approximate
        refused(ctx, Manifest.permission.ACCESS_FINE_LOCATION) -> ReadyState.Refused
        else -> ReadyState.Missing
    }

    /** Android no longer shows [perm]'s dialog: asked before, and it would not explain it again. */
    fun refused(ctx: Context, perm: String): Boolean {
        val activity = ctx.activity() ?: return false
        return ReadyRows.refusedForGood(asked(ctx, perm), activity.shouldShowRequestPermissionRationale(perm))
    }

    private fun asked(ctx: Context, perm: String) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(perm, false)

    fun markAsked(ctx: Context, perms: List<String>) =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().apply { perms.forEach { putBoolean(it, true) } }.apply()

    /** The permissions this build asks for in its manifest: one it does not declare can never be granted here. */
    private fun declared(ctx: Context, perm: String): Boolean = runCatching {
        @Suppress("DEPRECATION")
        ctx.packageManager.getPackageInfo(ctx.packageName, PackageManager.GET_PERMISSIONS).requestedPermissions.orEmpty().contains(perm)
    }.getOrDefault(true)

    /** The permissions to ask for [item] now: those this build declares and Android has not granted. */
    fun toAsk(ctx: Context, item: ReadyItem): List<String> =
        PERMS[item].orEmpty().filter { declared(ctx, it) && (!granted(ctx, it) || item == ReadyItem.Location) }

    private tailrec fun Context.activity(): Activity? = when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.activity()
        else -> null
    }
}

/** The items with no dialog: music access, showing over other apps, notifications, the "Hey Meg" model and the internet, and their system pages. */
object ReadySystem {
    private const val WAKE_MARKER = "am/final.mdl"

    fun state(ctx: Context, item: ReadyItem, wakeStatus: String?): ReadyState = when (item) {
        ReadyItem.Music -> when {
            !ScreenAccess.listenerInBuild(ctx) -> ReadyState.NotInBuild
            ScreenAccess.listenerEnabled(ctx) -> ReadyState.Ok
            else -> ReadyState.Missing
        }
        ReadyItem.Overlay -> okIf(FrontAccess.granted(ctx))
        ReadyItem.Notifications -> okIf(NotificationManagerCompat.from(ctx).areNotificationsEnabled())
        ReadyItem.WakeModel -> when {
            File(ctx.filesDir, "vosk/${WakeWord.MODEL_NAME}/$WAKE_MARKER").exists() -> ReadyState.Ok
            wakeStatus == "downloading" -> ReadyState.Working
            else -> ReadyState.Missing
        }
        ReadyItem.Internet -> okIf(online(ctx))
        else -> ReadyState.Missing
    }

    private fun okIf(allowed: Boolean) = if (allowed) ReadyState.Ok else ReadyState.Missing

    private fun online(ctx: Context): Boolean = runCatching {
        val cm = ctx.getSystemService(ConnectivityManager::class.java)
        val caps = cm?.getNetworkCapabilities(cm.activeNetwork)
        caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }.getOrDefault(false)

    /** The pages that fix [item] when it has no dialog, first to last (a unit may lack the first), then Cockpit's own page. */
    fun pages(ctx: Context, item: ReadyItem): List<Intent> = when (item) {
        ReadyItem.Music -> listOf(MediaListener.accessPage(ctx), MediaListener.accessListPage())
        ReadyItem.Overlay -> listOf(Intent(AndroidSettings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + ctx.packageName)))
        ReadyItem.Notifications -> listOf(
            Intent(AndroidSettings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(AndroidSettings.EXTRA_APP_PACKAGE, ctx.packageName),
        )
        ReadyItem.Location -> listOf(Intent(AndroidSettings.ACTION_LOCATION_SOURCE_SETTINGS))
        ReadyItem.Internet -> listOf(Intent(AndroidSettings.ACTION_WIFI_SETTINGS), Intent(AndroidSettings.ACTION_WIRELESS_SETTINGS))
        else -> emptyList()
    } + appPage(ctx)

    /** Cockpit's own page in Android's settings (its permissions), where a refusal for good is undone. */
    fun appPage(ctx: Context): Intent =
        Intent(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null))
}
