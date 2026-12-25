package dev.kuntal.cockpit.ui.shell

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.PixelFormat
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.core.content.ContextCompat
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import dev.kuntal.cockpit.ui.theme.CockpitFonts
import dev.kuntal.cockpit.ui.theme.LocalPalette
import dev.kuntal.cockpit.voice.android.Away
import dev.kuntal.cockpit.voice.android.ComeBack
import dev.kuntal.cockpit.voice.android.UiStarts
import dev.kuntal.cockpit.voice.android.cockpitToFront
import dev.kuntal.cockpit.voice.core.ScreenRuns
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.min

/**
 * The way back from an app or a settings page Cockpit opened ([Away]): a small "Cockpit" button at the left edge, half way down, with a
 * cross that takes it off. Only that button takes touches; the app under it keeps everything else. Not where Cockpit is the home app
 * (the Home key does it there), not while Meg works the screen herself, and gone with the phone's Home or Recents key. Needs "Display
 * over other apps".
 */
object BackWindow {
    const val TITLE = "Back to Cockpit"
    private var scope: CoroutineScope? = null
    private var window: Shown? = null

    /** Follows [Away] until [stop]; tied to Cockpit's composition, as MegPanelWindow is. */
    fun start(ctx: Context) {
        stop()
        val app = ctx.applicationContext
        scope = MainScope().also { s ->
            s.launch {
                combine(Away.over, ScreenRuns.run, ScreenRuns.hidden) { over, run, hidden -> over && run == null && !hidden }
                    .collect { if (it) show(app) else hide() }
            }
        }
    }

    fun stop() {
        scope?.cancel()
        scope = null
        hide()
    }

    private fun show(ctx: Context) {
        if (window != null || !FrontAccess.granted(ctx) || UiStarts.home(ctx)) return
        window = runCatching { Shown(ctx) }.getOrNull()
    }

    private fun hide() {
        window?.close()
        window = null
    }

    private class Shown(private val ctx: Context) {
        private val wm = ctx.getSystemService(WindowManager::class.java)
        private val owner = PanelOwner()
        private val metrics = ctx.resources.displayMetrics
        /** A finger's size in a car (72 of Cockpit's 800 design px), and never under Android's own minimum on a phone held upright. */
        private val tall = max(DESIGN * min(metrics.widthPixels / DESIGN_W, metrics.heightPixels / DESIGN_H), LEAST_DP * metrics.density).toInt()
        private val view: View = ComposeView(ctx).apply {
            setViewTreeLifecycleOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            setContent { MegPanelWindow.Themed { BackButton(tall, onBack = { cockpitToFront(ctx) }, onClose = Away::none) } }
        }
        /**
         * The phone's Home or Recents key: the driver went elsewhere. The button does not follow, and no timer brings Cockpit back over
         * what is opened from there.
         */
        private val keys = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) { if (i.getStringExtra("reason") in LEAVING) { ComeBack.cancel(); Away.none() } }
        }

        init {
            wm.addView(view, params(tall * WIDE / TENTHS, tall))
            runCatching { ContextCompat.registerReceiver(ctx, keys, IntentFilter(SYSTEM_KEYS), ContextCompat.RECEIVER_EXPORTED) }
        }

        fun close() {
            runCatching { ctx.unregisterReceiver(keys) }
            runCatching { wm.removeView(view) }
            owner.destroy()
        }
    }

    private fun params(w: Int, h: Int) = WindowManager.LayoutParams(
        w, h, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL, PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.START or Gravity.CENTER_VERTICAL
        title = TITLE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
    }

    private const val DESIGN = 72f
    private const val DESIGN_W = 1280f
    private const val DESIGN_H = 800f
    private const val LEAST_DP = 48f
    private const val WIDE = 28                       // tenths of the height
    private const val TENTHS = 10
    private const val SYSTEM_KEYS = "android.intent.action.CLOSE_SYSTEM_DIALOGS"
    private val LEAVING = setOf("homekey", "recentapps")
}

/** "Cockpit" and a cross, filling their window, [tall] screen px high. */
@Composable
internal fun BackButton(tall: Int, onBack: () -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    val d = LocalDensity.current
    val side = with(d) { tall.toDp() }
    val text = TextStyle(
        color = p.text, fontSize = with(d) { (tall * TEXT).toSp() }, fontWeight = FontWeight.SemiBold, fontFamily = CockpitFonts.Condensed,
    )
    val shape = RoundedCornerShape(topEnd = side / 2, bottomEnd = side / 2)
    Row(
        modifier.fillMaxSize().clip(shape).background(p.s2).border(side / BORDER, p.accent, shape),
        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.weight(1f).fillMaxHeight().semantics { contentDescription = "Back to Cockpit" }.clickable(role = Role.Button, onClick = onBack),
            contentAlignment = Alignment.Center,
        ) { BasicText("Cockpit", style = text, maxLines = 1) }
        Box(
            Modifier.width(side).fillMaxHeight().semantics { contentDescription = "Remove this button" }
                .clickable(role = Role.Button, onClick = onClose),
            contentAlignment = Alignment.Center,
        ) { BasicText("\u00D7", style = text.copy(color = p.dim)) }
    }
}

private const val TEXT = .4f
private const val BORDER = 36
