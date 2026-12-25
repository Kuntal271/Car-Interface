package dev.kuntal.cockpit.voice.core

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/*
 * Meg's screen control (ADR-0016): what she sees of the app in front and what she can do to it. These types are the contract
 * between the teams that build it, so each side can be built and tested on its own:
 *  - the Android side (an AccessibilityService) implements [ScreenHands];
 *  - the loop that decides what to do next sees only [ScreenLook] and sends only [ScreenAct];
 *  - Settings gives [ScreenPrefs]; Meg's overlay shows [ScreenRuns.run] and calls [ScreenRuns.stop].
 */

/** A rectangle on the screen, in pixels. */
data class Box(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val centerX: Int get() = (left + right) / 2
    val centerY: Int get() = (top + bottom) / 2
    val empty: Boolean get() = right <= left || bottom <= top
}

/** What kind of thing an item is, as far as the app says. */
enum class ItemKind { BUTTON, TEXT, FIELD, SWITCH, CHECKBOX, TAB, LIST, IMAGE, OTHER }

/**
 * One thing on screen. [id] is its number in this [ScreenLook] only: every look numbers afresh. [label] is the visible text or,
 * failing that, the content description. A password field is [hidden]: its label and value are empty, and nothing is typed into it.
 */
data class ScreenItem(
    val id: Int,
    val kind: ItemKind,
    val label: String,
    val box: Box,
    /** A field's text, "on"/"off" for a switch, "checked"/"unchecked" for a check box; null when it has none. */
    val value: String? = null,
    val clickable: Boolean = false,
    val editable: Boolean = false,
    val scrollable: Boolean = false,
    val selected: Boolean = false,
    val hidden: Boolean = false,
)

/** One look at the screen: the app in front and what it shows. Cockpit's own windows and Meg's overlay are never in it. */
data class ScreenLook(
    val pkg: String,
    /** The app's name as the launcher shows it ("YouTube Music"). */
    val app: String,
    val items: List<ScreenItem>,
    val width: Int,
    val height: Int,
    /** The app forbids screenshots: its text may still be readable, a picture of it is not. */
    val secure: Boolean = false,
)

/** One thing she can do to the screen. Item ids refer to the [ScreenLook] the act was chosen from. */
sealed interface ScreenAct {
    data class Tap(val id: Int) : ScreenAct
    /** A tap where no item is: a map, a video, a game. Pixels, as in [ScreenLook]. */
    data class TapAt(val x: Int, val y: Int) : ScreenAct
    data class LongPress(val id: Int) : ScreenAct
    /** Replaces the field's text; [submit] then presses the keyboard's action key (search, send, go). */
    data class Type(val id: Int, val text: String, val submit: Boolean = false) : ScreenAct
    /** Scrolls the item (a list), or the screen's main scrolling area when [id] is null. */
    data class Scroll(val id: Int?, val dir: Dir) : ScreenAct
    data object Back : ScreenAct
    data object Home : ScreenAct
    /** Brings an installed app to the front by package. */
    data class Launch(val pkg: String) : ScreenAct

    enum class Dir { UP, DOWN, LEFT, RIGHT }
}

/** Why an act was not carried out. */
enum class ActFail {
    /** The accessibility service is not switched on, or screen control is off in Settings. */
    OFF,
    /** The app in front is on the list she stays out of. */
    BLOCKED_APP,
    /** No item with that id in the look, or it has gone from the screen. */
    NO_SUCH_ITEM,
    /** A password field. */
    HIDDEN_ITEM,
    /** Android or the app did not take it. */
    REFUSED,
}

/**
 * The Android side of screen control. Every call blocks and is made off the main thread (Meg's brain thread), as [MegBrain]'s are.
 * It checks [ScreenPrefs] itself too, so a bug in the loop cannot reach a blocked app or a password field.
 */
interface ScreenHands {
    /** Switched on in Android's Accessibility settings and connected. */
    val ready: Boolean

    /** What is on screen now; null when not [ready], screen control is off, or the app in front is blocked. */
    fun look(): ScreenLook?

    /** A JPEG of the screen, at most [maxSide] pixels on its longer side; null when there can be none (secure, blocked, off). */
    fun picture(maxSide: Int = PICTURE_SIDE): ByteArray?

    /** Carries out [act], chosen from [on]; null when done, else why not. */
    fun act(act: ScreenAct, on: ScreenLook): ActFail?

    /** Waits until the screen has stopped changing for a moment, at most [timeoutMs]. True: it settled. */
    fun settle(timeoutMs: Long = SETTLE_MS): Boolean

    /** The driver touched the screen themselves since the last [act] or [look]: she stops and hands back. */
    fun touchedByDriver(): Boolean

    companion object {
        const val PICTURE_SIDE = 1024
        const val SETTLE_MS = 2_000L
    }
}

/** The driver's choices for screen control (Settings > Meg > Screen control). */
data class ScreenPrefs(
    val on: Boolean = true,
    /** She may operate apps while the car moves (she asks before anything that cannot be undone either way). */
    val whileMoving: Boolean = true,
    /** Packages she never reads or touches. */
    val blocked: Set<String> = emptySet(),
)

/** What the driver sees while she works an app (Meg's overlay); null in [ScreenRuns.run] when she is not working one. */
data class ScreenRun(
    val app: String,
    val step: Int,
    val maxSteps: Int,
    /** What she is doing now, in a few words ("Typing the message"). */
    val doing: String,
    /** The item she is about to act on, for a highlight. */
    val target: Box? = null,
    /** She is waiting for a yes before the next act. */
    val asking: Boolean = false,
)

/** The run in progress, for the overlay, and the overlay's stop button for the loop. */
object ScreenRuns {
    private val _run = MutableStateFlow<ScreenRun?>(null)
    val run: StateFlow<ScreenRun?> = _run
    @Volatile private var stopAsked = false
    private val _hidden = MutableStateFlow(false)

    /**
     * True while [ScreenHands.picture] takes a screenshot: Android captures the whole display, overlays included, so the overlay
     * hides itself (both windows) and the picture shows only the app. The hands set it, wait two frames, shoot, and clear it.
     */
    val hidden: StateFlow<Boolean> = _hidden

    fun hide(on: Boolean) { _hidden.value = on }

    fun show(r: ScreenRun?) { _run.value = r }

    /** Set by whoever runs her (MegScreen) while a run goes: ends at once what the run is waiting for, the model or the driver's answer. */
    @Volatile var onStop: (() -> Unit)? = null

    /** The overlay's stop button, or "Meg, stop". */
    fun stop() { stopAsked = true; onStop?.invoke() }

    /** A stop was asked and the run has not taken it yet ([takeStop]). */
    val stopping: Boolean get() = stopAsked

    /** Read once per step by the loop: true when a stop was asked since the last call. */
    fun takeStop(): Boolean = stopAsked.also { stopAsked = false }
}
