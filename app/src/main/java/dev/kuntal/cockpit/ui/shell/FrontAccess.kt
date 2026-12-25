package dev.kuntal.cockpit.ui.shell

import dev.kuntal.cockpit.voice.android.AppStarts
import dev.kuntal.cockpit.voice.android.UiStarts
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import kotlinx.coroutines.delay
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.kuntal.cockpit.ui.components.Ic
import dev.kuntal.cockpit.ui.components.Icon
import dev.kuntal.cockpit.ui.components.PillBtn
import dev.kuntal.cockpit.ui.components.Txt
import dev.kuntal.cockpit.ui.components.at
import dev.kuntal.cockpit.ui.components.card
import dev.kuntal.cockpit.ui.theme.CockpitFonts
import dev.kuntal.cockpit.ui.theme.LocalPalette

/**
 * "Display over other apps", offered once. Behind another app (YouTube Music, Maps) Android drops Cockpit's own screen starts, so a
 * route Meg started there ran unseen. With this access it may come to the front. Cockpit asks only after a start was really blocked
 * ([dev.kuntal.cockpit.voice.android.UiStarts.blocked]), only where it helps (not the home app, not granted yet) and only once,
 * whatever the answer: Allow opens Android's page for it, Not now never asks again. The answer is kept in the app's own preferences.
 */
object FrontAccess {
    private const val OFFER_MS = 20_000L
    private const val PREFS = "shell"
    private const val ASKED = "frontAccessAsked"

    fun granted(ctx: Context): Boolean = runCatching { Settings.canDrawOverlays(ctx) }.getOrDefault(true)

    fun asked(ctx: Context): Boolean = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(ASKED, false)

    fun markAsked(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(ASKED, true).apply()

    const val BUTTON_NEEDS = "For a button back here, allow \u201CShow over other apps\u201D in Settings"
    private const val TOLD = "backButtonTold"

    /** Whether to say now that the way back over other apps ([BackWindow]) needs this access: true once per install, while it is missing. */
    fun tellOfTheButton(ctx: Context): Boolean {
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (UiStarts.fromBehind(ctx) || prefs.getBoolean(TOLD, false)) return false
        prefs.edit().putBoolean(TOLD, true).apply()
        return true
    }

    /** Offer it now: a start was blocked, the access is missing and the driver has not answered before. */
    /** How long the card waits for an answer before it goes by itself. */
    @Volatile internal var offerMs = OFFER_MS

    fun shouldOffer(ctx: Context, blocked: Boolean): Boolean = blocked && !asked(ctx) && !granted(ctx)

    /** Android's page for this app's "Display over other apps" switch. False when the unit has no such page. */
    fun openPage(ctx: Context): Boolean =
        AppStarts.start(ctx, Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + ctx.packageName)))
}

/**
 * The offer: a small card under the status bar. Nothing is dimmed and the screen beside it stays live (a tap on Home's shortcuts still
 * opens them); only the card takes the taps that land on it. Unanswered, it goes by itself after [FrontAccess.offerMs]: [onExpire], which
 * is not "Not now" (it may be offered again after the next blocked start).
 */
@Composable
fun FrontAccessCard(onAllow: () -> Unit, onLater: () -> Unit, onExpire: () -> Unit, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    val expire by rememberUpdatedState(onExpire)
    // counted only while Cockpit is on screen: the song that raised the offer covers it at once
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) { lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { delay(FrontAccess.offerMs); expire() } }
    Box(modifier.at(CARD_X, CARD_Y).size(CARD_W.dp, CARD_H.dp).card().clickable(remember { MutableInteractionSource() }, null) {}) {
        Icon(Ic.Mic, 32, p.cyan, Modifier.at(24, 22))
        Txt("Let Meg bring Cockpit to the front", 26, 32, p.text, Modifier.at(72, 20).width(560.dp), CockpitFonts.Condensed, FontWeight.SemiBold)
        Txt(
            "Behind another app, like YouTube Music, Android won't let Cockpit come back. Allow “Display over other apps” and it will.",
            20, 26, p.dim, Modifier.at(24, 66).width(632.dp), maxLines = 3,
        )
        PillBtn(24, 148, 240, "Not now", onLater, h = 56)
        PillBtn(416, 148, 240, "Allow", onAllow, h = 56, primary = true)
    }
}

private const val CARD_X = 244
private const val CARD_Y = 80
private const val CARD_W = 680
private const val CARD_H = 228
