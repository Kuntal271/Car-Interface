package dev.kuntal.cockpit.ui.screens

import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.kuntal.cockpit.ReadyAccess
import dev.kuntal.cockpit.ReadySystem
import dev.kuntal.cockpit.data.ReadyFix
import dev.kuntal.cockpit.data.ReadyRow
import dev.kuntal.cockpit.data.ReadyRows
import dev.kuntal.cockpit.data.ReadyState
import dev.kuntal.cockpit.ui.components.Ic
import dev.kuntal.cockpit.ui.components.Icon
import dev.kuntal.cockpit.ui.components.PillBtn
import dev.kuntal.cockpit.ui.components.SettingRow
import dev.kuntal.cockpit.ui.components.Txt
import dev.kuntal.cockpit.ui.components.at
import dev.kuntal.cockpit.ui.theme.LocalPalette
import dev.kuntal.cockpit.voice.android.AppStarts
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Settings > Ready to drive (backlog 20): the microphone, precise location, contacts and calls, music access, showing over other apps,
 * notifications, the "Hey Meg" model and the internet, each OK or what does not work without it, with the one button that fixes it. Read when the
 * page opens and again each time the driver comes back to it (from Android's dialog or its settings). Nothing is asked by itself: a
 * dialog or a system page opens only from a tap here. A permission refused for good opens Cockpit's own page in Android's settings.
 */
@Composable
internal fun ReadyPage(meg: MegHooks?) = Box(Modifier.fillMaxSize()) {
    val ctx = LocalContext.current
    val p = LocalPalette.current
    var reads by remember { mutableIntStateOf(0) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        var first = true             // adding the observer replays the current resume: the first read is the remember below
        val o = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) { if (first) first = false else reads++ } }
        owner.lifecycle.addObserver(o)
        onDispose { owner.lifecycle.removeObserver(o) }
    }
    val wake by (meg?.wake ?: NO_WAKE).collectAsState()
    val rows = remember(reads, wake?.status) { ReadyRows.all(ReadyAccess.states(ctx, wake?.status)) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        ReadyAccess.answered(ctx, cancelled = it.isEmpty())
        reads++
    }
    Txt(ReadyRows.summary(rows), 19, 24, p.dim, Modifier.at(X, SUMMARY_Y))
    rows.forEachIndexed { i, r ->
        SettingRow(X, Y0 + ROW * i, r.item.title, r.line, last = i == rows.lastIndex, helpWidth = HELP_W) {
            // OK: a quiet tick where the button would be; else a warning mark beside the one button that fixes it
            Icon(if (r.ok) Ic.Check else Ic.Warn, ICON, if (r.ok) p.cyan else p.warn, contentDescription = if (r.ok) "OK" else "Missing")
            val label = r.button
            if (label != null) {
                Spacer(Modifier.width(GAP.dp))
                PillBtn(0, 0, BTN_W, label, { fix(ctx, r, meg, { reads++ }) { ask.launch(it.toTypedArray()) } }, size = BTN_TEXT)
            }
        }
    }
}

/** The tap on [r]'s button: Android's dialog, Cockpit's own settings page, the item's system page, or the model download again. */
private fun fix(ctx: Context, r: ReadyRow, meg: MegHooks?, reread: () -> Unit, ask: (List<String>) -> Unit) {
    val perms = ReadyAccess.toAsk(ctx, r.item)
    val forGood = r.state == ReadyState.Refused || perms.any { ReadyAccess.refused(ctx, it) }
    when {
        r.fix == ReadyFix.AppPage || (r.fix == ReadyFix.Ask && forGood) -> open(ctx, listOf(ReadySystem.appPage(ctx)))
        r.fix == ReadyFix.Ask && perms.isNotEmpty() -> if (ReadyAccess.markAsked(ctx, perms)) ask(perms)
        r.fix == ReadyFix.Retry -> { meg?.retryWake?.invoke(); reread() }
        else -> open(ctx, ReadySystem.pages(ctx, r.item))
    }
}

/** The first of [pages] the unit can open (a head unit may lack a page), full screen ([AppStarts]). */
private fun open(ctx: Context, pages: List<Intent>) {
    pages.any { page -> AppStarts.start(ctx, page) }
}

private val NO_WAKE: StateFlow<dev.kuntal.cockpit.voice.core.WakeCheck?> = MutableStateFlow(null)

private const val X = 412
private const val SUMMARY_Y = 146
private const val Y0 = 176
private const val ROW = 76          // eight rows, each 72 high: the last ends at 780 of the 800
private const val ICON = 24
private const val GAP = 14
private const val HELP_W = 480
private const val BTN_W = 190
private const val BTN_TEXT = 19
