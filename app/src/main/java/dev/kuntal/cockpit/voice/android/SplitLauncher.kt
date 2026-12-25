package dev.kuntal.cockpit.voice.android

import android.content.Context
import android.content.Intent
import android.os.Bundle
import dev.kuntal.cockpit.data.AppEntry
import dev.kuntal.cockpit.data.AppIndex
import dev.kuntal.cockpit.data.AppWindow
import dev.kuntal.cockpit.data.Pane
import dev.kuntal.cockpit.data.PxRect
import dev.kuntal.cockpit.SettingsStore
import dev.kuntal.cockpit.voice.core.SplitOutcome
import dev.kuntal.cockpit.voice.core.SplitResult

/**
 * Two apps side by side over Cockpit's content area. [launch] is [TaskLauncher]'s one guarded call into the platform, so a refused
 * window, a missing app or a hostile system behave here exactly as they do for the music window. Nothing here throws.
 */
class SplitLauncher internal constructor(
    private val ctx: Context,
    private val window: FreeformWindow,
    private val launch: (Intent, Bundle?) -> TaskLauncher.Outcome,
    /** The last pair (left, right packages), and where a pair that opened is kept for next time. */
    private val last: () -> Pair<String, String> = { SettingsStore.get(ctx).flow.value.let { it.splitLeft to it.splitRight } },
    private val keep: (String, String) -> Unit = { l, r -> SettingsStore.get(ctx).update { it.copy(splitLeft = l, splitRight = r) } },
    /** The app list already read, off the main thread; [apps] reads it again only for a name that is not in it. */
    private val known: () -> List<AppEntry> = { emptyList() },
) {
    /**
     * Meg's "split screen" (no names: the last pair) or "Maps and Spotify side by side": finds the apps by their labels, opens them
     * with [split], and keeps the pair when it opened.
     */
    fun open(leftName: String?, rightName: String?): SplitResult {
        val (lp, rp) = last()
        fun find(apps: List<AppEntry>, name: String?, pkg: String) = if (name == null) apps.firstOrNull { it.pkg == pkg } else AppIndex.best(apps, name)
        val read by lazy { apps() }
        val l = find(known(), leftName, lp) ?: find(read, leftName, lp)
        val r = find(known(), rightName, rp) ?: find(read, rightName, rp)
        if (l == null || r == null) {
            val missing = if (l == null) leftName else rightName
            return SplitResult(if (missing == null) SplitOutcome.NoApp else SplitOutcome.Unknown, unknown = missing.orEmpty())
        }
        return SplitResult(split(l.pkg, r.pkg), l.label, r.label)
    }

    /**
     * Opens [left] and [right] (packages) side by side over Cockpit's content area (docs/INSTALL.md, "Two apps side by side"): two
     * freeform windows where Android has them, the right one first so the left one ends up focused. Without freeform windows Android
     * is asked for its own split screen instead ([SplitOutcome.Adjacent]): the left app full screen, the right one launched
     * adjacent.
     */
    fun split(left: String, right: String): SplitOutcome {
        if (left == right) return SplitOutcome.SameApp
        val l = launchIntent(left)
        val r = launchIntent(right)
        if (l == null || r == null) return SplitOutcome.NoApp
        val out = windows(l, r) ?: adjacent(l, r)
        if (out == SplitOutcome.Windows || out == SplitOutcome.Adjacent) keep(left, right)
        return out
    }

    /** Two freeform windows, or null where Android has none (or the content area is too small to halve). */
    private fun windows(l: Intent, r: Intent): SplitOutcome? {
        val content = (if (window.supported()) window.bounds() else null) ?: return null
        val lb = AppWindow.pane(content, Pane.Left) ?: return null
        val rb = AppWindow.pane(content, Pane.Right) ?: return null
        return if (inWindow(r, rb) && inWindow(l, lb)) SplitOutcome.Windows else SplitOutcome.Refused
    }

    /** The launchable apps (label, package), for finding the one a spoken name means. Empty when the package manager refuses. */
    fun apps(): List<AppEntry> = try {
        val pm = ctx.packageManager
        pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0).mapNotNull { ri ->
            val pkg = ri.activityInfo?.packageName ?: return@mapNotNull null
            AppEntry(AppIndex.cleanLabel(ri.loadLabel(pm).toString(), fallback = pkg), pkg, ri.activityInfo.name)
        }
    } catch (_: RuntimeException) { emptyList() }

    private fun launchIntent(pkg: String): Intent? =
        try { ctx.packageManager.getLaunchIntentForPackage(pkg) } catch (_: SecurityException) { null }
            ?.addFlags(Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)

    /** [i] in a window at [b]: bounds plus the freeform mode, then bounds alone. False when both were refused or the app is gone. */
    private fun inWindow(i: Intent, b: PxRect): Boolean {
        for (opts in listOfNotNull(window.options(b, freeform = true), window.options(b, freeform = false))) {
            when (launch(i, opts)) {
                TaskLauncher.Outcome.Started -> return true
                TaskLauncher.Outcome.Missing -> return false
                TaskLauncher.Outcome.Refused -> Unit
            }
        }
        return false
    }

    private fun adjacent(l: Intent, r: Intent): SplitOutcome {
        if (launch(l, null) != TaskLauncher.Outcome.Started) return SplitOutcome.NoApp
        val side = Intent(r).addFlags(Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT or Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
        val ok = launch(side, null) == TaskLauncher.Outcome.Started
        return if (ok) SplitOutcome.Adjacent else SplitOutcome.NoApp
    }
}
