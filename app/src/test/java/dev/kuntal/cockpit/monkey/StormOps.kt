package dev.kuntal.cockpit.monkey

import android.view.KeyEvent
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import dev.kuntal.cockpit.CockpitViewModel
import dev.kuntal.cockpit.MainActivity
import dev.kuntal.cockpit.data.VehicleUiState
import org.robolectric.android.controller.ActivityController

/*
 * Shell-level storms for ShellStormTest, on top of MonkeyHarness. The harness keeps its ActivityController private and only offers
 * random background lengths; these need exact ones (just under / over the simulator's keep-alive), so they reach the controller
 * through reflection instead of changing the harness every other test uses.
 */

@Suppress("UNCHECKED_CAST")
private val MonkeyHarness.controller: ActivityController<MainActivity>
    get() = MonkeyHarness::class.java.getDeclaredField("controller").apply { isAccessible = true }.get(this) as ActivityController<MainActivity>

/** The launcher goes behind another app for exactly [ms] (virtual time: the main looper's coroutines see all of it), then returns. */
fun MonkeyHarness.background(ms: Long) {
    val c = controller
    c.pause().stop()
    idle(ms)
    c.restart()
    if (!c.get().lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) c.resume()
    idle(MonkeyHarness.FRAME_MS * 2)
}

/**
 * Like [background], but also reports whether the ViewModel's vehicle state still changed in the stretch after [quietAfterMs] of
 * the stop: past the keep-alives (5 s for the screen's stateIn, 5 s for the hub) nothing should run behind another app (PERF-17).
 */
fun MonkeyHarness.backgroundWatching(ms: Long, quietAfterMs: Long): Boolean {
    val c = controller
    c.pause().stop()
    idle(quietAfterMs)
    val a = vehicle()
    idle(ms - quietAfterMs)
    val changed = vehicle() != a
    c.restart()
    if (!c.get().lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) c.resume()
    idle(MonkeyHarness.FRAME_MS * 2)
    return changed
}

/** The ViewModel's vehicle state, as the screens read it. */
fun MonkeyHarness.vehicle(): VehicleUiState = ViewModelProvider(activity)[CockpitViewModel::class.java].state.value

/** Does the vehicle state move during [ms]? The demo simulator drives at 20 Hz, so a frozen state means the stream never restarted. */
fun MonkeyHarness.vehicleMoves(ms: Long): Boolean {
    val a = vehicle()
    idle(ms)
    return vehicle() != a
}

/**
 * [MonkeyHarness.probe], but never while the demo car is in reverse: MockCanbox reverses for 16 s of every 90 s loop, and in reverse
 * the launcher shows Parking with no dock (on purpose), which the probe would report as a wedge.
 */
fun MonkeyHarness.probeOutOfReverse(where: String) {
    waitOutReverse()
    probe(where)
}

/** Lets time pass until the demo car is out of reverse. */
fun MonkeyHarness.waitOutReverse() {
    // one step per wait, so the hang rule still times each one
    var waited = 0L
    while (runCatching { ViewModelProvider(activity)[CockpitViewModel::class.java].canbox.value?.reverse }.getOrNull() == true && waited < REVERSE_MAX_MS) {
        act("wait out reverse") { idle(REVERSE_STEP_MS) }
        waited += REVERSE_STEP_MS
    }
}

/** BACK, as fast as a hand (or a stuck key) can send it: [n] presses with 0..[gapMs] between, a long press now and then. */
fun MonkeyHarness.backStorm(n: Int, gapMs: Long) = repeat(n) {
    key(KeyEvent.KEYCODE_BACK, longPress = rnd.nextInt(LONG_ONE_IN) == 0)
    idle(rnd.nextLong(0, gapMs + 1))
}

/** A tap somewhere on the canvas, or on a dock slot. */
fun MonkeyHarness.randomTap() {
    if (rnd.nextBoolean()) tapDesign(rnd.nextFloat() * MonkeyHarness.DESIGN_W, rnd.nextFloat() * MonkeyHarness.DESIGN_H, rnd.nextLong(0, MonkeyHarness.TAP_MS))
    else tapDesign(MonkeyHarness.DOCK_X, MonkeyHarness.DOCK_Y0 + MonkeyHarness.DOCK_STEP * rnd.nextInt(MonkeyHarness.DOCK_SLOTS), 0)
}

private const val LONG_ONE_IN = 10
private const val REVERSE_STEP_MS = 500L
private const val REVERSE_MAX_MS = 20_000L
