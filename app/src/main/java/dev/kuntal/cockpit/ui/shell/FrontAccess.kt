package dev.kuntal.cockpit.ui.shell

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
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
    private const val PREFS = "shell"
    private const val ASKED = "frontAccessAsked"

    fun granted(ctx: Context): Boolean = runCatching { Settings.canDrawOverlays(ctx) }.getOrDefault(true)

    fun asked(ctx: Context): Boolean = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(ASKED, false)

    fun markAsked(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(ASKED, true).apply()

    /** Offer it now: a start was blocked, the access is missing and the driver has not answered before. */
    fun shouldOffer(ctx: Context, blocked: Boolean): Boolean = blocked && !asked(ctx) && !granted(ctx)

    /** Android's page for this app's "Display over other apps" switch. False when the unit has no such page. */
    fun openPage(ctx: Context): Boolean = runCatching {
        val page = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + ctx.packageName))
        ctx.startActivity(page.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }.isSuccess
}

/** The one-time offer: a card over the content area (the dock stays usable), the screen under it dimmed and not tappable. */
@Composable
fun FrontAccessCard(onAllow: () -> Unit, onLater: () -> Unit, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    Box(modifier.fillMaxSize()) {
        Box(
            Modifier.at(0, 0).size(1168.dp, 800.dp).background(p.bg.copy(alpha = .66f))
                .clickable(remember { MutableInteractionSource() }, null, onClick = {}),       // the screen under it takes no taps
        )
        Box(Modifier.at(244, 216).size(680.dp, 368.dp).card())
        Icon(Ic.Mic, 40, p.cyan, Modifier.at(284, 252))
        Txt("Let Meg bring Cockpit to the front", 32, 38, p.text, Modifier.at(340, 252).width(560.dp), CockpitFonts.Condensed, FontWeight.SemiBold)
        Txt(
            "When another app is in front, like YouTube Music after a song you asked for, Android won't let Cockpit come back. " +
                "Allow “Display over other apps” and it comes back by itself.",
            22, 30, p.dim, Modifier.at(284, 316).width(600.dp), maxLines = 4,
        )
        PillBtn(284, 488, 260, "Not now", onLater, h = 64)
        PillBtn(624, 488, 260, "Allow", onAllow, h = 64, primary = true)
    }
}
