package dev.kuntal.cockpit.voice.android

import android.app.ActivityManager
import android.app.role.RoleManager
import android.os.Build
import android.provider.Settings

import android.Manifest
import android.app.SearchManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import dev.kuntal.cockpit.ScreenAccess
import dev.kuntal.cockpit.SettingsStore
import dev.kuntal.cockpit.data.AppWindow
import dev.kuntal.cockpit.data.LaunchStyle
import dev.kuntal.cockpit.ui.shell.InstalledApps
import dev.kuntal.cockpit.voice.core.CallPlan
import dev.kuntal.cockpit.voice.core.TaskSpecs

/**
 * How a hand-off to another app went, so Meg can say the truth. [Blocked]: Android does not let an app in the background open
 * another app's screen (Android 10's background activity start rule), so nothing would have appeared while she said it had.
 * [NoPhone]: a phone with no SIM: nothing could ring.
 */
enum class Handoff { Done, NeedsTap, NoApp, Blocked, NoPhone }

/**
 * Hands tasks to the apps that own them (docs/VOICE.md 4.7): Google Maps for navigation, the paired phone for calls, YouTube Music
 * for songs, YouTube for videos. Each call fires one intent and never waits for the other app.
 *
 * A song never opens in a window: it starts full screen and [SongStart] brings Cockpit back once it plays. What the driver asked to see
 * (a video search, "show YouTube Music") opens in a window over Cockpit's content area when the owner wants that ([windowed],
 * Settings > Display) and Android has freeform windows (docs/INSTALL.md); anything that refuses the window falls back to the full-screen
 * launch. Nothing here throws.
 *
 * [starter] is the one call into the platform (Context.startActivity), replaceable in tests.
 */
class TaskLauncher(
    private val ctx: Context,
    internal val windowed: () -> Boolean = { SettingsStore.get(ctx).flow.value.musicInWindow },
    /** Whether this app may open another app's screen now; [UiStarts.allowed] by default. */
    private val canStartUi: () -> Boolean = { UiStarts.allowed(ctx) },
    private val starter: (Intent, Bundle?) -> Unit = { i, opts -> ctx.startActivity(i, opts) },
) {
    private val window = FreeformWindow(ctx)

    /** Opens [url] in [pkg] (Maps), then in whatever handles it, then [fallback]. Maps opens already navigating from the current fix. */
    fun openUrl(url: String, pkg: String?, fallback: String?): Handoff {
        if (!canStartUi()) return Handoff.Blocked
        if (pkg != null && start(Intent(Intent.ACTION_VIEW, Uri.parse(url)).setPackage(pkg))) return Handoff.Done
        if (fallback != null && elsewhere(ctx, fallback)?.let(::start) == true) return Handoff.Done
        return if (start(Intent(Intent.ACTION_VIEW, Uri.parse(url)))) Handoff.Done else Handoff.NoApp
    }

    /**
     * Places the call through the paired phone. With CALL_PHONE granted it dials straight away, and [CallDesk] brings Cockpit back over
     * the phone's own call screen; without it the dialer opens with the number filled in and needs one tap (Meg says so).
     */
    fun call(telUri: String): Handoff {
        val granted = ctx.checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
        // The phone's own call API opens no screen of ours, so it works from the background too (an ACTION_CALL activity start
        // was silently blocked there while she said "Calling").
        return when {
            emergency(ctx, telUri) -> dialer(ctx, telUri)
            noSim(ctx) -> Handoff.NoPhone
            granted && placeCall(ctx, telUri) -> { CallDesk.placed(Uri.decode(telUri).removePrefix("tel:")); Handoff.Done }
            !canStartUi() -> Handoff.Blocked
            granted && start(Intent(Intent.ACTION_CALL, Uri.parse(telUri))) -> Handoff.Done
            start(Intent(Intent.ACTION_DIAL, Uri.parse(telUri))) -> Handoff.NeedsTap
            else -> Handoff.NoApp
        }
    }

    /**
     * Asks the music app to find and play [query] (the play-from-search intent that voice assistants use). YouTube Music starts the
     * best match on its own. Always full screen, also when it was last used in a pop-up window: that would stay over Cockpit. When the
     * app is missing, its web search opens instead.
     */
    fun playFromSearch(query: String, pkg: String): Handoff {
        if (!canStartUi()) return Handoff.Blocked
        val search = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH)
            .putExtra(SearchManager.QUERY, query)
            .putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*")
        if (startUi(Intent(search).setPackage(pkg), inWindow = false)) return Handoff.Done
        val web = Intent(Intent.ACTION_VIEW, Uri.parse("https://music.youtube.com/search?q=" + Uri.encode(query)))
        return if (start(web)) Handoff.NeedsTap else Handoff.NoApp
    }

    /**
     * YouTube's own search for [query], in the window. Without the YouTube app the search page opens in the browser (one tap to pick a
     * video: [Handoff.NeedsTap]); [Handoff.NoApp] when nothing on the unit opens either.
     */
    fun youTubeSearch(query: String): Handoff {
        if (!canStartUi()) return Handoff.Blocked
        val search = Intent(Intent.ACTION_SEARCH).setPackage(YOUTUBE).putExtra(SearchManager.QUERY, query)
        if (startUi(search, windowed())) return Handoff.Done
        val web = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=" + Uri.encode(query)))
        return if (start(web)) Handoff.NeedsTap else Handoff.NoApp
    }

    /**
     * Brings [pkg] to the front (its launcher entry; an app already running comes back as it was), in the window when there is one.
     * The Media screen's Video button and "show YouTube Music". False when the app is not installed or refused to open.
     */
    fun showApp(pkg: String): Boolean {
        if (!canStartUi()) return false                 // blocked behind another app: no false "opening"
        val launch = try { ctx.packageManager.getLaunchIntentForPackage(pkg) } catch (_: SecurityException) { null } ?: return false
        return startUi(launch.addFlags(Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED), windowed())
    }

    /** Two apps side by side (Apps > Side by side, "Hey Meg, split screen"). */
    val splits = SplitLauncher(ctx, window, launch = { i, opts -> launch(i, opts) }, known = { InstalledApps.lastQuery })

    /** Whether [pkg] has a launcher entry this app can see (the manifest's `<queries>` lists the music apps). */
    fun isInstalled(pkg: String): Boolean =
        try { ctx.packageManager.getLaunchIntentForPackage(pkg) != null } catch (_: SecurityException) { false }

    /** The store page for [pkg] ("Get YouTube Music"): the Play Store app, else the same page on the web. False when neither opens. */
    fun openStore(pkg: String): Boolean =
        start(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$pkg"))) ||
            start(Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$pkg")))

    /**
     * Starts [i] in the window when [inWindow] and [AppWindow.style] say so, else full screen. The window is asked for in three steps,
     * each tried only if the system refused the one before: bounds plus the freeform windowing mode, bounds alone, then the plain
     * launch. Full screen is asked for too, where there are windows: an app last used in a pop-up would come back in it. False only
     * when the app is missing.
     */
    internal fun startUi(i: Intent, inWindow: Boolean): Boolean {
        val bounds = if (inWindow) window.bounds() else null
        val asWindow = bounds != null && AppWindow.style(inWindow, window.supported(), bounds) == LaunchStyle.Window
        val tries = if (asWindow) listOf(window.options(bounds, freeform = true), window.options(bounds, freeform = false)) else listOf(window.fullScreen())
        for (opts in tries.filterNotNull()) {
            when (launch(i, opts)) {
                Outcome.Started -> return true
                Outcome.Missing -> return false
                Outcome.Refused -> Unit
            }
        }
        return launch(i, null) == Outcome.Started
    }

    internal enum class Outcome { Started, Missing, Refused }

    private fun launch(i: Intent, opts: Bundle?): Outcome = try {
        ComeBack.cancel()                              // whatever opens keeps the screen: 112 in the dialer above all
        starter(Intent(i).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), opts); OpenedApps.opened(i.`package` ?: i.component?.packageName)
        Away.opened()
        Outcome.Started
    } catch (_: ActivityNotFoundException) {
        Outcome.Missing
    } catch (_: SecurityException) {
        if (opts == null) Outcome.Missing else Outcome.Refused
    } catch (_: IllegalArgumentException) {
        if (opts == null) Outcome.Missing else Outcome.Refused
    } catch (_: IllegalStateException) {
        if (opts == null) Outcome.Missing else Outcome.Refused
    }

    /** Starts [i] full screen where there are pop-up windows (as [AppStarts]), else plainly. False only when the app is missing. */
    internal fun start(i: Intent): Boolean {
        val full = window.fullScreen()
        if (full != null) when (launch(i, full)) {
            Outcome.Started -> return true
            Outcome.Missing -> return false
            Outcome.Refused -> Unit
        }
        return launch(i, null) == Outcome.Started
    }

    internal val mayStartUi: Boolean get() = canStartUi()

    companion object {
        /** YouTube (videos). Meant for TaskSpecs (voice/core) once Meg searches YouTube; kept here until then. */
        const val YOUTUBE = TaskSpecs.YOUTUBE
        const val YOUTUBE_MUSIC = TaskSpecs.YOUTUBE_MUSIC
    }
}

/**
 * A phone (it has telephony) with no SIM in it: "Calling Mom" while nothing could ring. A head unit without telephony calls through
 * the paired phone over Bluetooth, which this cannot see: there it is never "no SIM". Needs no permission.
 */
private fun noSim(ctx: Context): Boolean = runCatching {
    ctx.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY) &&
        ctx.getSystemService(android.telephony.TelephonyManager::class.java)?.simState == android.telephony.TelephonyManager.SIM_STATE_ABSENT
}.getOrDefault(false)

/** One of [CallPlan.DIALER_ONLY], or one this phone's network calls an emergency number (Android 10 on). */
internal fun emergency(ctx: Context, telUri: String): Boolean {
    val n = Uri.decode(telUri).removePrefix("tel:")
    return n in CallPlan.DIALER_ONLY || Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && runCatching {
        ctx.getSystemService(android.telephony.TelephonyManager::class.java)?.isEmergencyNumber(n) == true
    }.getOrDefault(false)
}

/**
 * An emergency number: Android opens the dialer with it for any app but the phone's own, so it is never "calling" here, SIM or no SIM.
 * Behind another app the call API is asked, which brings up the system's dialer itself.
 */
private fun TaskLauncher.dialer(ctx: Context, telUri: String): Handoff = when {
    mayStartUi -> if (start(Intent(Intent.ACTION_DIAL, Uri.parse(telUri)))) Handoff.NeedsTap else Handoff.NoApp
    placeCall(ctx, telUri) -> Handoff.NeedsTap
    else -> Handoff.Blocked
}.also { Away.none() }                  // not even the way back lies over an emergency call

/** A call through the phone's own call API: no screen of ours opens, so it works from the background too. */
private fun placeCall(ctx: Context, telUri: String): Boolean = try {
    val tm = ctx.getSystemService(android.telecom.TelecomManager::class.java)
    val granted = ctx.checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
    granted && tm != null && run {
        val how = Bundle().apply { putBoolean(android.telecom.TelecomManager.EXTRA_START_CALL_WITH_SPEAKERPHONE, !CallDesk.handsFree(ctx)) }
        tm.placeCall(Uri.parse(telUri), how)
        true
    }
} catch (_: SecurityException) {
    false
} catch (_: UnsupportedOperationException) {
    false
}

/**
 * Google Maps on its traffic layer ([url] from TrafficView), in the window beside Cockpit when the owner wants that (Settings > Display),
 * else full screen: never a pop-up over Cockpit or Meg. [Handoff.NoApp] when Google Maps is not on the unit (no browser instead: the
 * driver asked for Google's traffic, and a web page is no place to read it while driving).
 */
fun TaskLauncher.showTraffic(url: String): Handoff {
    if (!mayStartUi) return Handoff.Blocked
    val i = Intent(Intent.ACTION_VIEW, Uri.parse(url)).setPackage(dev.kuntal.cockpit.data.TrafficView.MAPS)
    return if (startUi(i, windowed())) Handoff.Done else Handoff.NoApp
}

/** Opens the text message to [number] with [body] written in; the driver taps send (sending by itself needs SEND_SMS). */
fun TaskLauncher.message(number: String, body: String): Handoff {
    if (!mayStartUi) return Handoff.Blocked
    val i = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(number))).putExtra("sms_body", body)
    return if (start(i)) Handoff.NeedsTap else Handoff.NoApp
}

/**
 * Whether this app may open another app's screen right now. Since Android 10 an app in the background may not (the start is dropped
 * without an error), unless it is the home app, has a visible window, has its accessibility service switched on (Android binds that one
 * with the right to start screens), or may draw over other apps. When it cannot tell, it says yes: the old behaviour.
 */
object UiStarts {
    /** Set once a start was refused here: the shell then offers "Display over other apps" (ui/shell/FrontAccess.kt), once. */
    val blocked = kotlinx.coroutines.flow.MutableStateFlow(false)

    fun allowed(ctx: Context): Boolean = runCatching {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return true
        val me = ActivityManager.RunningAppProcessInfo().also { ActivityManager.getMyMemoryState(it) }
        // Exactly this: a screen of ours that can be seen. Meg's microphone service alone reports IMPORTANCE_FOREGROUND_SERVICE, which
        // Android does not let start a screen: "The dialer is open" for a 112 call was said over an unchanged screen.
        me.importance == ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND || ScreenAccess.enabled(ctx) || fromBehind(ctx)
    }.getOrDefault(true).also { if (!it) blocked.value = true }

    /** Whether Cockpit can come back to the front by itself once another app covers it: the home app, or "Display over other apps". */
    fun fromBehind(ctx: Context): Boolean = runCatching {
        Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || home(ctx) || Settings.canDrawOverlays(ctx)
    }.getOrDefault(true)

    /** Cockpit is the device's home app: its Home key leads back. */
    fun home(ctx: Context): Boolean = runCatching {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && ctx.getSystemService(RoleManager::class.java)?.isRoleHeld(RoleManager.ROLE_HOME) == true
    }.getOrDefault(false)
}

/** [uri] in another app, or null when only Cockpit takes it: it opens geo: links itself (LocationShareActivity) and would answer its own. */
private fun elsewhere(ctx: Context, uri: String): Intent? {
    val i = Intent(Intent.ACTION_VIEW, Uri.parse(uri))
    val pm = ctx.packageManager
    val chosen = pm.resolveActivity(i, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
    val others = pm.queryIntentActivities(i, PackageManager.MATCH_DEFAULT_ONLY).map { it.activityInfo.packageName }.filter { it != ctx.packageName }
    return (chosen?.takeIf { it in others } ?: others.firstOrNull())?.let(i::setPackage)
}
