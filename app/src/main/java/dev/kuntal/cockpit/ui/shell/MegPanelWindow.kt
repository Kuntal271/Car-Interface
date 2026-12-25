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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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
import dev.kuntal.cockpit.ui.theme.LocalPalette
import dev.kuntal.cockpit.ui.theme.LocalSettings
import dev.kuntal.cockpit.ui.voice.MegPanelCard
import dev.kuntal.cockpit.ui.voice.MegPanelChoice
import dev.kuntal.cockpit.ui.voice.MegPanelClose
import dev.kuntal.cockpit.ui.voice.MegPanelLayout
import dev.kuntal.cockpit.ui.voice.MegPanelRule
import dev.kuntal.cockpit.voice.core.Box
import dev.kuntal.cockpit.voice.core.MegUi
import dev.kuntal.cockpit.voice.core.ScreenRuns
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Meg's panel over other apps ("Meg panel"): while YouTube Music, Google Maps or any other app is in front and the driver wakes her,
 * a compact card at the bottom edge shows what MegLayer shows inside Cockpit. Shown only while Cockpit is not in front (so there are
 * never two of her), Meg is active, and, during a screen-control run, only while she listens or asks (the run strip stays the main
 * display). The card's window takes no touch and no focus; the close button and each choice card are windows of their own, the only
 * touchable parts. Invisible while Meg's screenshot is taken (ScreenRuns.hidden). Needs "Display over other apps".
 */
object MegPanelWindow {
    const val TITLE = "Meg panel"
    private var scope: CoroutineScope? = null
    private var bound: StateFlow<MegUi>? = null
    private var windows: Windows? = null
    private val started = MutableStateFlow(true)
    private val focused = MutableStateFlow(true)
    private val _front = MutableStateFlow(true)
    private val _showing = MutableStateFlow(false)

    /**
     * Whether Cockpit's own screen is in front: started (CockpitApp's lifecycle) and its window focused. A pop-up window (the S24's
     * pop-up view) over Cockpit leaves it started but takes the focus: her caption would be under the pop-up, so the panel shows.
     */
    val front: StateFlow<Boolean> = _front
    /** The panel is up (CockpitApp then draws no MegLayer of its own: never two of her). */
    val showing: StateFlow<Boolean> = _showing

    /** Cockpit's screen started or stopped (ON_START / ON_STOP). */
    fun setFront(inFront: Boolean) { started.value = inFront; _front.value = inFront && focused.value }

    /** Cockpit's window gained or lost the focus (a pop-up window over it takes it). */
    fun setFocused(hasFocus: Boolean) { focused.value = hasFocus; _front.value = started.value && hasFocus }

    /** A follower is running (between [start] and [stop]). */
    val following: Boolean get() = scope != null

    /**
     * Follows [ui] (Meg's MegUi) until [stop]; [close] closes her and [pick] answers with a card. Tied to Cockpit's composition
     * (CockpitApp starts it and stops it when it goes): an activity recreated while the process lives brings its own Meg, and the
     * panel follows that one, never a dead activity's. Called again with the same [ui] it does nothing; with another it rebinds.
     */
    fun start(ctx: Context, ui: StateFlow<MegUi>, close: () -> Unit, pick: (Int) -> Unit) {
        if (scope != null && bound === ui) return
        stop()
        bound = ui
        val app = ctx.applicationContext
        scope = MainScope().also { s ->
            s.launch {
                combine(ui, _front, ScreenRuns.run) { u, f, r -> u.takeIf { MegPanelRule.show(u, f, r) } }.collect { u ->
                    if (u == null) hide() else show(app, u, close, pick)
                }
            }
            s.launch { ScreenRuns.hidden.collect { h -> windows?.blank(h) } }
        }
    }

    /** Stops following and closes the windows (Cockpit's composition went). */
    fun stop() {
        scope?.cancel()
        scope = null
        bound = null
        hide()
    }

    /** [stop], and Cockpit counted in front again: each test starts from nothing. */
    internal fun resetForTest() {
        stop()
        started.value = true; focused.value = true; _front.value = true
    }

    private fun show(ctx: Context, ui: MegUi, close: () -> Unit, pick: (Int) -> Unit) {
        if (!FrontAccess.granted(ctx)) return
        val w = windows ?: Windows(ctx, close, pick).also { windows = it }
        w.update(ui)
        w.blank(ScreenRuns.hidden.value)
        _showing.value = true
    }

    private fun hide() {
        windows?.close()
        windows = null
        _showing.value = false
    }

    /** The card's window, the close button's and one per choice card, all placed from one [MegPanelLayout]. */
    private class Windows(private val ctx: Context, private val close: () -> Unit, private val pick: (Int) -> Unit) {
        private val wm = ctx.getSystemService(WindowManager::class.java)
        private val owner = PanelOwner()
        private val ui = mutableStateOf<MegUi>(MegUi.Idle)
        private val size = screenSize()
        private var layout = MegPanelLayout(size.first, size.second, 0)
        private val card = view { MegPanelCard(ui.value, layout) }
        private val closer = view { MegPanelClose(layout, onClose = close) }
        private var choices: List<View> = emptyList()
        private var hidden = false

        init {
            wm.addView(card, params(layout.panel, touchable = false))
            wm.addView(closer, params(layout.close, touchable = true))
        }

        fun update(next: MegUi) {
            val options = MegPanelRule.options(next)
            ui.value = next
            if (options.size != layout.choices) {
                layout = MegPanelLayout(size.first, size.second, options.size)
                wm.updateViewLayout(card, params(layout.panel, touchable = false))
                wm.updateViewLayout(closer, params(layout.close, touchable = true))
                choices.forEach { runCatching { wm.removeView(it) } }
                choices = options.indices.map { i ->
                    view { MegPanelChoice(i, MegPanelRule.options(ui.value).getOrElse(i) { options[i] }, layout, pick) }
                        .also { v -> wm.addView(v, params(layout.cards[i], touchable = true)); v.visibility = visibility() }
                }
            }
        }

        fun blank(on: Boolean) {
            hidden = on
            (listOf(card, closer) + choices).forEach { it.visibility = visibility() }
        }

        private fun visibility() = if (hidden) View.INVISIBLE else View.VISIBLE

        fun close() {
            (choices + closer + card).forEach { runCatching { wm.removeView(it) } }
            owner.destroy()
        }

        private fun view(content: @Composable () -> Unit) = ComposeView(ctx).apply {
            setViewTreeLifecycleOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            setContent { Themed(content) }
        }

        private fun screenSize(): Pair<Int, Int> =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) wm.maximumWindowMetrics.bounds.let { it.width() to it.height() }
            else ctx.resources.displayMetrics.let { it.widthPixels to it.heightPixels }

        /**
         * A window exactly at [b]. Never focusable (the app keeps its keyboard); the card is not touchable either, and drawn at the
         * opacity Android 12+ still lets touches through; buttons take only the touches that land on them.
         */
        private fun params(b: Box, touchable: Boolean) = WindowManager.LayoutParams(
            b.right - b.left, b.bottom - b.top, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                (if (touchable) 0 else WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE),
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = b.left; y = b.top
            title = TITLE
            if (!touchable && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                alpha = ctx.getSystemService(InputManager::class.java)?.maximumObscuringOpacityForTouch ?: PASS_THROUGH_ALPHA
            }
        }
    }

    /** The driver's theme, day or night, as the run overlay draws it. */
    @Composable
    internal fun Themed(content: @Composable () -> Unit) {
        val settings by SettingsStore.get(LocalView.current.context).flow.collectAsState()
        CompositionLocalProvider(LocalPalette provides ScreenRunWindow.paletteOf(settings), LocalSettings provides settings) { content() }
    }

    private const val PASS_THROUGH_ALPHA = .8f
}

/** A lifecycle and saved state for Compose in windows that belong to no activity. */
internal class PanelOwner : LifecycleOwner, SavedStateRegistryOwner {
    private val registry = LifecycleRegistry(this)
    private val saved = SavedStateRegistryController.create(this).also { it.performRestore(null) }
    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = saved.savedStateRegistry
    init { registry.currentState = Lifecycle.State.RESUMED }
    fun destroy() { registry.currentState = Lifecycle.State.DESTROYED }
}
