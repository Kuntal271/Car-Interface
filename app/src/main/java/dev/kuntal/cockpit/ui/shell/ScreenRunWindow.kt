package dev.kuntal.cockpit.ui.shell

import android.content.Context
import android.graphics.PixelFormat
import android.hardware.input.InputManager
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import dev.kuntal.cockpit.SettingsStore
import dev.kuntal.cockpit.data.DayNight
import dev.kuntal.cockpit.data.NightLook
import dev.kuntal.cockpit.data.NightPlace
import dev.kuntal.cockpit.data.Place
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.ui.screens.ThemeChoices
import dev.kuntal.cockpit.ui.theme.LocalPalette
import dev.kuntal.cockpit.ui.theme.LocalSettings
import dev.kuntal.cockpit.ui.theme.Palette
import dev.kuntal.cockpit.ui.theme.night
import dev.kuntal.cockpit.ui.voice.ScreenRunInfo
import dev.kuntal.cockpit.ui.voice.ScreenRunLayout
import dev.kuntal.cockpit.ui.voice.ScreenRunStop
import dev.kuntal.cockpit.voice.core.ScreenRun
import dev.kuntal.cockpit.voice.core.ScreenRuns
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Meg's run overlay over other apps (ADR-0016): while [ScreenRuns.run] is set, two windows of Cockpit's own float over whatever app
 * she works. The big one (the pill and the highlight) is not touchable and not focusable, so every tap goes to the app below; on
 * Android 12+ it is drawn at most at the opacity Android still lets touches pass through. The small one is exactly the stop button
 * and is the only part that takes a touch. Cockpit's windows are never in what Meg reads (ScreenLook), so neither is in her view.
 * Needs "Display over other apps" (FrontAccess); without it nothing floats and Meg's voice still says what she does.
 */
object ScreenRunWindow {
    private var scope: CoroutineScope? = null
    private var windows: Windows? = null
    private val _showing = MutableStateFlow(false)
    /** The overlay windows are up. */
    val showing: StateFlow<Boolean> = _showing

    /**
     * Follows [ScreenRuns.run] until [stop]. Tied to Cockpit's composition (CockpitApp starts it and stops it when it goes): Cockpit
     * merely behind another app keeps it running, a destroyed screen leaves no follower and no window. Safe to call again.
     */
    fun start(ctx: Context) {
        if (scope != null) return
        val app = ctx.applicationContext
        scope = MainScope().also { s ->
            s.launch { ScreenRuns.run.collect { r -> if (r == null) hide() else show(app, r) } }
            // while Meg's screenshot is taken both windows draw nothing (takeScreenshot captures the whole display), then come back
            s.launch { ScreenRuns.hidden.collect { h -> windows?.blank(h) } }
        }
    }

    /** Stops following and closes the windows (Cockpit's composition went). */
    fun stop() {
        scope?.cancel()
        scope = null
        hide()
    }

    /** A follower is running (between [start] and [stop]). */
    val following: Boolean get() = scope != null

    /** [stop]: each test starts from nothing. */
    internal fun resetForTest() = stop()

    private fun show(ctx: Context, run: ScreenRun) {
        val w = windows ?: run {
            if (!FrontAccess.granted(ctx)) return
            Windows.open(ctx) ?: return
        }.also { windows = it }
        w.run.value = run
        w.blank(ScreenRuns.hidden.value)
        _showing.value = true
    }

    private fun hide() {
        windows?.close()
        windows = null
        _showing.value = false
    }

    /** The two windows and the state they draw. */
    private class Windows(
        private val wm: WindowManager, private val info: View, private val stop: View, private val owner: OverlayOwner,
        val run: MutableState<ScreenRun?>,
    ) {
        /** Draws nothing while [on] (the windows stay attached): set from the next frame, well inside the screenshot's wait. */
        fun blank(on: Boolean) {
            val v = if (on) View.INVISIBLE else View.VISIBLE
            info.visibility = v
            stop.visibility = v
        }

        fun close() {
            runCatching { wm.removeView(stop) }
            runCatching { wm.removeView(info) }
            owner.destroy()
        }

        companion object {
            fun open(ctx: Context): Windows? = runCatching {
                val wm = ctx.getSystemService(WindowManager::class.java)
                val (width, height) = screenSize(wm, ctx)
                val layout = ScreenRunLayout(width, height)
                val owner = OverlayOwner()
                val run = mutableStateOf<ScreenRun?>(null)
                val stopping = mutableStateOf(false)
                val info = composeView(ctx, owner) { InfoContent({ run.value }, { stopping.value }, layout) }
                val stop = composeView(ctx, owner) {
                    Themed { ScreenRunStop(layout, onStop = { stopping.value = true; ScreenRuns.stop() }, stopping = stopping.value) }
                }
                wm.addView(info, infoParams(ctx))
                wm.addView(stop, stopParams(layout))
                Windows(wm, info, stop, owner, run)
            }.getOrNull()
        }
    }

    @Composable
    private fun InfoContent(run: () -> ScreenRun?, stopping: () -> Boolean, layout: ScreenRunLayout) {
        val r = run() ?: return
        val view = LocalView.current
        var ox by remember { mutableIntStateOf(0) }
        var oy by remember { mutableIntStateOf(0) }
        Themed {
            val motion = LocalSettings.current.motion
            ScreenRunInfo(
                r, layout, motion, stopping = stopping(), originX = ox, originY = oy,
                modifier = Modifier.onGloballyPositioned {
                    val at = IntArray(2).also(view::getLocationOnScreen)       // the window may start below a status bar or a cutout
                    ox = at[0]; oy = at[1]
                },
            )
        }
    }

    /** The driver's theme, day or night, outside Cockpit's own canvas. */
    @Composable
    private fun Themed(content: @Composable () -> Unit) {
        val ctx = LocalView.current.context
        val settings by SettingsStore.get(ctx).flow.collectAsState()
        CompositionLocalProvider(LocalPalette provides paletteOf(settings), LocalSettings provides settings) { content() }
    }

    /** The palette Cockpit itself would draw with now (no headlight signal out here: the sun decides an automatic look). */
    fun paletteOf(s: Settings, now: ZonedDateTime = ZonedDateTime.now(ZoneId.systemDefault())): Palette {
        val night = when (s.nightLook) {
            NightLook.Always -> true
            NightLook.Never -> false
            else -> DayNight.night(s.nightLook, null, now, Place.of(NightPlace.known, now.zone, now))       // the same sunset as Cockpit's
        }
        val base = ThemeChoices.now(s, night, now.toLocalDate()).palette          // the same look as Cockpit's own screen
        return if (night) base.night() else base
    }

    private fun composeView(ctx: Context, owner: OverlayOwner, content: @Composable () -> Unit) = ComposeView(ctx).apply {
        setViewTreeLifecycleOwner(owner)
        setViewTreeSavedStateRegistryOwner(owner)
        setContent(content)
    }

    private fun screenSize(wm: WindowManager, ctx: Context): Pair<Int, Int> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) wm.maximumWindowMetrics.bounds.let { it.width() to it.height() }
        else ctx.resources.displayMetrics.let { it.widthPixels to it.heightPixels }

    private const val OVERLAY_TYPE = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY

    /** Full screen, never touchable, never focusable: taps go to the app below (on Android 12+ only at a pass-through opacity). */
    fun infoParams(ctx: Context): WindowManager.LayoutParams = WindowManager.LayoutParams(
        WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT, OVERLAY_TYPE,
        WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        title = "Meg run"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            alpha = ctx.getSystemService(InputManager::class.java)?.maximumObscuringOpacityForTouch ?: PASS_THROUGH_ALPHA
        }
    }

    /** Exactly the stop button: the one touchable rectangle; not focusable, so the app keeps its keyboard. */
    fun stopParams(layout: ScreenRunLayout): WindowManager.LayoutParams {
        val b = layout.stop
        return WindowManager.LayoutParams(
            b.right - b.left, b.bottom - b.top, OVERLAY_TYPE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.TOP or Gravity.START; x = b.left; y = b.top; title = "Meg stop" }
    }

    private const val PASS_THROUGH_ALPHA = .8f
}

/** A lifecycle and saved state for Compose in windows that belong to no activity. */
private class OverlayOwner : LifecycleOwner, SavedStateRegistryOwner {
    private val registry = LifecycleRegistry(this)
    private val saved = SavedStateRegistryController.create(this).also { it.performRestore(null) }
    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = saved.savedStateRegistry
    init { registry.currentState = Lifecycle.State.RESUMED }
    fun destroy() { registry.currentState = Lifecycle.State.DESTROYED }
}
