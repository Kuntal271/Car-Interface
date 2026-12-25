package dev.kuntal.cockpit.ui.shell

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.kuntal.cockpit.ui.theme.Radius
import dev.kuntal.cockpit.data.CanboxState
import dev.kuntal.cockpit.data.Fmt
import dev.kuntal.cockpit.data.Lane
import dev.kuntal.cockpit.data.FuelEstimate
import dev.kuntal.cockpit.data.Overlay
import dev.kuntal.cockpit.data.OverlayQueue
import dev.kuntal.cockpit.data.OverlayRules
import dev.kuntal.cockpit.data.OverlayWatch
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.data.SpeedUnit
import dev.kuntal.cockpit.data.Units
import dev.kuntal.cockpit.data.VehicleUiState
import dev.kuntal.cockpit.ui.components.Ic
import dev.kuntal.cockpit.ui.components.Icon
import dev.kuntal.cockpit.ui.components.PillBtn
import dev.kuntal.cockpit.ui.components.SegSlider
import dev.kuntal.cockpit.ui.components.Txt
import dev.kuntal.cockpit.ui.components.at
import dev.kuntal.cockpit.ui.components.card
import dev.kuntal.cockpit.ui.components.key
import dev.kuntal.cockpit.ui.components.tap
import dev.kuntal.cockpit.ui.theme.CockpitFonts
import dev.kuntal.cockpit.ui.theme.LocalPalette
import dev.kuntal.cockpit.ui.theme.LocalSettings
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlin.math.roundToInt

/**
 * Anything can post an overlay (a failed launch, a notice, a demo phone call, ...); the host decides what is visible by priority.
 * The bus keeps the newest post per kind and every host reads, through its own [Cursor], what it has not seen yet: a burst of toasts
 * can never push out a call or a safety banner posted just before (a fixed buffer that dropped the oldest did), and when two hosts
 * exist for a moment (an activity being rebuilt) one taking a post does not leave the other without it.
 */
object OverlayBus {
    private class Post(val seq: Long, val o: Overlay)
    private val latest = LinkedHashMap<String, Post>()
    private val posted = MutableStateFlow(0L)

    fun post(o: Overlay) {
        synchronized(latest) {
            val n = posted.value + 1
            latest.remove(o.kind); latest[o.kind] = Post(n, o)
            posted.value = n
        }
    }

    internal val signal: StateFlow<Long> get() = posted

    /**
     * One host's place in the posts. It starts at the newest post when the host is built: a rebuilt activity never replays the
     * notices (or a call) of a minute ago. The host builds it in composition, before anything on the new screen can post.
     */
    class Cursor {
        private var seen = posted.value

        /** The posts this host has not seen yet, oldest first. */
        fun take(): List<Overlay> = synchronized(latest) {
            val fresh = latest.values.filter { it.seq > seen }.sortedBy { it.seq }
            fresh.lastOrNull()?.let { seen = it.seq }
            fresh.map { it.o }
        }
    }

    /** Forgets every post (a test starts from a clean bus). */
    internal fun drain() { synchronized(latest) { latest.clear() } }
}

/**
 * Decides which overlays are visible: the pure rules in [OverlayWatch] / [OverlayRules] watched on the live data, then [OverlayQueue]
 * for lanes, priority and expiry. Mock Canbox values never raise overlays (a simulated open door must not interrupt a real drive).
 */
@Composable
fun rememberOverlay(
    state: State<VehicleUiState>, canbox: State<CanboxState?>, demo: Boolean, volume: SystemVolume,
    screen: Dest, quickOpen: Boolean, forced: Overlay?, settings: Settings,
): OverlayCtl {
    val queue = remember { OverlayQueue() }
    // the watch's memory survives a rebuild (font scale, locale, process death): an acknowledged coolant warning stays acknowledged
    val keep = remember(queue) {
        Saver<OverlayWatch, BooleanArray>({ it.saved(SystemClock.elapsedRealtime()).toBooleanArray() }, { OverlayWatch(queue, it.toList()) })
    }
    val watch = rememberSaveable(saver = keep) { OverlayWatch(queue) }
    val shown = remember { mutableStateOf(listOfNotNull(forced?.takeUnless { it.safetyBanner })) }
    val top = remember { mutableStateOf(forced?.takeUnless { it.safetyBanner }) }
    val banner = remember { mutableStateOf(forced?.takeIf { it.safetyBanner }) }
    // not Compose state: bumping it must not recompose the app
    val kick = remember { MutableSharedFlow<Unit>(replay = 1, extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST) }
    val screenNow by rememberUpdatedStateOf(screen)
    val quickNow = rememberUpdatedStateOf(quickOpen)
    fun now() = SystemClock.elapsedRealtime()
    fun refresh() {
        if (forced != null) return
        shown.value = queue.shown(now()); top.value = queue.visible(now()); banner.value = queue.banner(now())
    }
    /** After any change to the queue: re-arm the expiry timer and redraw. */
    fun changed() { kick.tryEmit(Unit); refresh() }
    fun show(o: Overlay) { queue.show(o, now()); changed() }

    val inbox = remember { OverlayBus.Cursor() }
    LaunchedEffect(Unit) { OverlayBus.signal.collect { _ -> inbox.take().forEach { o -> show(o) } } }
    // the quick panel covers the toast lane: its toasts wait there, clocks stopped, instead of running out under the panel
    LaunchedEffect(Unit) { snapshotFlow { quickNow.value }.collect { queue.hold(Lane.Toast, it, now()); changed() } }
    LaunchedEffect(Unit) { kick.collectLatest { expireLoop(queue, ::now, ::refresh) } }

    LaunchedEffect(Unit) {
        snapshotFlow { volume.level.value }.drop(1).collect { v ->
            // a change Cockpit made itself (louder with speed) shows no card; the driver's own still does
            if (volume.quietLevel == v) { volume.quietLevel = null; return@collect }
            if (!volume.sliderShown && !quickNow.value) show(Overlay.Volume(v, volume.max, volume.muted))
        }
    }
    LaunchedEffect(demo) {
        if (demo) { queue.clear("door", now()); queue.clear("climate", now()); changed(); return@LaunchedEffect }
        snapshotFlow { canbox.value?.climate?.setC }.drop(1).filterNotNull().collect {
            if (screenNow != Dest.Car && !quickNow.value) show(Overlay.ClimateChange(it))
        }
    }
    LaunchedEffect(demo) {
        if (demo) return@LaunchedEffect
        snapshotFlow { OverlayRules.doorMoving(canbox.value?.doorsOpen.orEmpty(), state.value.sample?.speedKmh) }
            .distinctUntilChanged { x, y -> x?.door == y?.door }      // not on every km/h
            .collect { if (it != null) show(it) else { queue.clear("door", now()); changed() } }
    }
    // coolant in whole degrees, battery in tenths: what the overlays show, so a jittery last digit does no work
    LaunchedEffect(Unit) {
        snapshotFlow { state.value.sample?.coolantC?.takeIf { it.isFinite() }?.roundToInt() }.distinctUntilChanged()
            .collectLatest {
                watch.coolant(it?.toDouble(), now()); changed()
                if (it == null) { kotlinx.coroutines.delay(OverlayRules.COOLANT_UNKNOWN_MS); watch.coolantUnknown(now()); changed() }
            }
    }
    LaunchedEffect(Unit) {
        val running = OverlayRules.ENGINE_RUNNING_RPM
        snapshotFlow { state.value.sample?.let { s -> s.batteryV?.let { Math.round(it * 10) / 10.0 } to ((s.rpm ?: 0.0) >= running) } }
            .distinctUntilChanged().collect { r -> watch.battery(r?.first, if (r?.second == true) running else 0.0, now()); changed() }
    }
    // only the reading that raises the warning: a level that drifts re-armed the timer and listed the lanes at every reading, on every screen
    LaunchedEffect(Unit) { snapshotFlow { state.value.sample?.fuelPct }.collect { if (watch.fuel(it, now(), FuelEstimate.logKmPerL)) changed() } }
    return OverlayCtl(shown, top, banner, quickNow) { o -> queue.dismiss(o, now()); changed() }
}

/**
 * Re-runs [refresh] at every expiry until nothing timed is on screen. One wait per change was not enough: a banner shown before a
 * shorter toast was never timed out once the toast had gone, and stayed until some other overlay happened.
 */
internal suspend fun expireLoop(queue: OverlayQueue, now: () -> Long, refresh: () -> Unit) {
    while (true) {
        val next = queue.nextExpiry() ?: return
        kotlinx.coroutines.delay((next - now()).coerceAtLeast(0) + EXPIRY_SLACK_MS)
        queue.shown(now()); refresh()
    }
}
private const val EXPIRY_SLACK_MS = 20L

/**
 * [shown] is one overlay per lane, in drawing order; [current] the most important of them; [banner] the safety lane, drawn over
 * them. [dismiss] acts on the overlay whose button was tapped (never on whatever else happens to be on top by then).
 */
class OverlayCtl(
    val shown: State<List<Overlay>>, val current: State<Overlay?>, val banner: State<Overlay?>, val quickOpen: State<Boolean>,
    val dismiss: (Overlay) -> Unit,
)

@Composable
private fun <T> rememberUpdatedStateOf(v: T): State<T> = androidx.compose.runtime.rememberUpdatedState(v)

/**
 * Draws the overlays over everything else, one per lane: warning banners at the bottom, toasts (volume, climate, notices) at the top
 * over the left column, modal cards in the middle, and the safety banner in the top lane over all of them. Every banner and card
 * takes the touches that land on it (a tap aimed at a warning must not press what is underneath); the coolant card goes away only
 * through its own button. While the quick panel is open its sliders are where the toasts would be, so toasts are not drawn.
 */
@Composable
fun OverlayLayer(
    ctl: OverlayCtl, onAnswer: (Overlay) -> Unit, onDecline: (Overlay) -> Unit, modifier: Modifier = Modifier, safety: Boolean = true,
) {
    val shown = drawnOverlays(ctl.shown.value, ctl.quickOpen.value)
    val b = ctl.banner.value.takeIf { safety }
    if (shown.isEmpty() && b == null) return
    Box(modifier.fillMaxSize()) {
        shown.forEach { o -> key(o.kind) { Slot(o, ctl.dismiss, onAnswer, onDecline) } }
        if (b != null) SafetyLane(b)
    }
}

/**
 * The safety lane on its own, for a caller that draws something over the other overlays (Meg's scrim and card): an open door or a
 * coolant reminder is then drawn over that too, never dimmed by it. Use it with `OverlayLayer(..., safety = false)`.
 * Nothing of Meg's is in the banner's band (y 64 to 140): her card is at the bottom.
 */
@Composable
fun SafetyLayer(ctl: OverlayCtl, modifier: Modifier = Modifier) {
    val b = ctl.banner.value ?: return
    Box(modifier.fillMaxSize()) { SafetyLane(b) }
}

@Composable
private fun SafetyLane(b: Overlay) {
    val tu = LocalSettings.current.tempUnit
    when (b) {
        is Overlay.DoorMoving -> SafetyBanner(Ic.Warn, b.door + " open", "Stop safely and close it.", pulse = true)
        is Overlay.CoolantReminder -> {
            val temp = "Coolant ${Fmt.temp(b.tempC.toDouble(), tu)} ${Units.label(tu)}"
            SafetyBanner(Ic.Thermo, temp, OverlayRules.coolantAdvice(b.tempC), pulse = OverlayRules.coolantUrgent(b.tempC))
        }
        else -> Unit
    }
}

/**
 * What the layer draws: while the quick panel is open its sliders are where the toasts would be, so toasts wait; notices stay (the
 * panel raises its own, "Wi-Fi settings aren't available").
 */
internal fun drawnOverlays(shown: List<Overlay>, quickOpen: Boolean) = shown.filterNot { quickOpen && it.lane == Lane.Toast }

/**
 * The notice band, y 480 to 536, centred across the content area: the one band clear of everything a notice must not cover. It is
 * under the quick panel's card (which ends at 468 at its lowest), over Meg's caption (from 560) and the fuel / battery banners (708),
 * away from the safety banner (64 to 140) and the call card's buttons (312 to 388). A coolant card, drawn after it, covers it.
 */
internal const val NOTICE_Y = 480
internal const val NOTICE_H = 56
private const val NOTICE_MAX_W = 880              // longer notices wrap to a second line instead of crossing both columns

/** "70 km" or "43 mi": a range in the distance unit that goes with the speed unit. */
private fun range(km: Int, u: SpeedUnit) = "${Fmt.whole(Units.distance(km.toDouble(), u))} ${if (u == SpeedUnit.KMH) "km" else "mi"}"

@Composable
private fun Slot(o: Overlay, onDismiss: (Overlay) -> Unit, onAnswer: (Overlay) -> Unit, onDecline: (Overlay) -> Unit) {
    val p = LocalPalette.current
    val cond = CockpitFonts.Condensed
    val st = LocalSettings.current        // temperatures and distances in the units chosen in Settings, as on the screens
    val tu = st.tempUnit
    Box(Modifier.fillMaxSize()) {
        when (o) {
            is Overlay.Volume -> Toast(if (o.muted) Ic.Mute else Ic.Vol, "Volume", 80) {
                SegSlider(TOAST_X + 150, TOAST_Y + 33, 130, 22, 15, frac = { o.level / o.max.toFloat() }, knob = true)
                dev.kuntal.cockpit.ui.components.BaselineRow(TOAST_X + 298, TOAST_Y + 62, gap = 4) {
                    Txt(o.level.toString(), 44, 44, p.text, family = cond, weight = FontWeight.SemiBold, tnum = true)
                    Txt("/ ${o.max}", 22, 26, p.dim, family = cond)
                }
            }
            is Overlay.ClimateChange -> Toast(Ic.Fan, "Climate set to", 176) {
                dev.kuntal.cockpit.ui.components.BaselineRow(TOAST_X + 250, TOAST_Y + 64, gap = 6) {
                    Txt(Fmt.dec(Units.temp(o.setC, tu), 1), 52, 52, p.text, family = cond, weight = FontWeight.SemiBold, tnum = true)
                    Txt(Units.label(tu), 28, 34, p.dim, family = cond)
                }
            }
            // facts and the one thing that helps; a tap on the banner puts it away early (never presses what is under it)
            is Overlay.LowBattery -> Banner(708, 68, Ic.Batt, { onDismiss(o) }) {
                Txt("Battery ${Fmt.dec(o.volts, 1)} V", 30, 36, p.onWarn, family = cond, weight = FontWeight.Bold)
                Txt(" \u00B7 low: start the engine to charge it", 22, 26, p.onWarn, weight = FontWeight.SemiBold)
            }
            is Overlay.LowFuel -> Banner(708, 68, Ic.Fuel, { onDismiss(o) }) {
                Txt("Low fuel ${o.pct} %", 30, 36, p.onWarn, family = cond, weight = FontWeight.Bold)
                val left = if (o.rangeKm != null) " \u00B7 about ${range(o.rangeKm, st.speedUnit)} left" else " \u00B7 find a station soon"
                Txt(left, 22, 26, p.onWarn, weight = FontWeight.SemiBold)
            }
            // A hint, not a warning: a compact chip under the tach (over its "rpm × 1000" caption), clear of the needle and readouts.
            is Overlay.ShiftUp -> Box(Modifier.at(144, 620).size(360.dp, 60.dp).background(p.accent, RoundedCornerShape(Radius.Card.dp)), contentAlignment = Alignment.Center) {
                Txt("Shift up \u00B7 gear ${o.gear}", 34, 40, p.onAccent, family = cond, weight = FontWeight.SemiBold)
            }
            is Overlay.CoolantHigh -> {
                Dimmer(.5f)
                // y 148 to 596: under the safety banner and clear of Meg's caption, which says the same alert from y 616 and is drawn
                // over this layer; OK is inside the card (night review C27: Meg covered it)
                val c = COOLANT_CARD
                Column(
                    Modifier.at(c[0], c[1]).size((c[2] - c[0]).dp, (c[3] - c[1]).dp).background(p.warn, RoundedCornerShape(Radius.Card.dp))
                        .padding(vertical = 22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    dev.kuntal.cockpit.ui.components.LabelIcon(Ic.Thermo, 48, p.onWarn, badge = 88)
                    Txt("Coolant high", 46, 52, p.onWarn, family = cond, weight = FontWeight.SemiBold)
                    Row(verticalAlignment = Alignment.Bottom) {
                        Txt(Fmt.temp(o.tempC.toDouble(), tu), 84, 84, p.onWarn, Modifier.alignByBaseline(), cond, FontWeight.SemiBold, tnum = true)
                        Txt(" " + Units.label(tu), 40, 44, p.onWarn, Modifier.alignByBaseline(), cond, FontWeight.SemiBold)
                    }
                    Txt(OverlayRules.coolantAdvice(o.tempC), 26, 32, p.onWarn, weight = FontWeight.SemiBold)
                    // Acknowledge, don't dismiss: the warning becomes a banner until the temperature is back to normal.
                    Box(
                        Modifier.size(COOLANT_OK_W.dp, COOLANT_OK_H.dp).background(p.onWarn, RoundedCornerShape(Radius.Card.dp)).tap { onDismiss(o) },
                        contentAlignment = Alignment.Center,
                    ) { Txt("OK", 32, 38, p.warn, family = cond, weight = FontWeight.Bold) }
                }
            }
            is Overlay.IncomingCall -> {
                Dimmer(.66f)
                // Below the top lane (a safety banner may be showing) and right-aligned, toward the driver; Answer is the right-hand button.
                Box(Modifier.at(632, 176).size(512.dp, 236.dp).card())
                Box(Modifier.at(656, 200).size(84.dp, 84.dp).background(p.s2, CircleShape), contentAlignment = Alignment.Center) {
                    Txt(o.initials, 44, 53, p.cyan, family = cond, weight = FontWeight.ExtraBold)
                }
                Txt("Incoming call", 20, 24, p.dim, Modifier.at(760, 212))
                Txt(o.name, 36, 40, p.text, Modifier.at(760, 238).width(360.dp), cond, FontWeight.SemiBold)
                PillBtn(656, 312, 228, "Decline", { onDecline(o) }, h = 76)
                PillBtn(896, 312, 228, "Answer", { onAnswer(o) }, h = 76, primary = true)
            }
            is Overlay.Reverse -> {
                Dimmer(.66f)
                Row(
                    Modifier.at(360, 340).size(560.dp, 108.dp).card(s2 = true).padding(horizontal = 22.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    Box(Modifier.size(65.dp, 60.dp).background(p.accent, RoundedCornerShape(Radius.Key.dp)), contentAlignment = Alignment.Center) {
                        Txt("R", 40, 48, p.onAccent, weight = FontWeight.SemiBold)
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Txt("Reverse", 36, 40, p.text, family = cond, weight = FontWeight.SemiBold)
                        Txt("Opening rear camera", 20, 24, p.dim, letterSpacing = 0.76.sp)
                    }
                    Icon(Ic.Camera, 40, p.cyan)
                }
            }
            is Overlay.Notice -> NoticePill(o.text) { onDismiss(o) }
            is Overlay.DoorMoving, is Overlay.CoolantReminder -> Unit     // drawn in the safety lane
        }
    }
}

/**
 * A short notice, centred in the notice band: a pill as wide as its words (360 to [NOTICE_MAX_W]; longer ones wrap to a second line
 * that grows down, still clear of Meg's caption at 560). It floats over cards, so it must read as something on top: lighter than any
 * card, a sky edge and a ring of the background around it (no shadows in this design). A tap on it dismisses it and goes no further:
 * the driver taps what they see, and it used to fall through to the card underneath.
 */
@Composable
private fun NoticePill(text: String, onDismiss: () -> Unit) {
    val p = LocalPalette.current
    Box(Modifier.at(24, NOTICE_Y).width(1120.dp), contentAlignment = Alignment.TopCenter) {
        Box(Modifier.key(fill = p.bg, border = p.bg).padding(4.dp)) {
            Row(
                Modifier.heightIn(min = (NOTICE_H - 8).dp).widthIn(min = 360.dp, max = NOTICE_MAX_W.dp)
                    .key(fill = p.s3, border = p.sky.copy(alpha = .55f)).tap(onDismiss).padding(horizontal = 28.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
            ) { Txt(text, 20, 24, p.text, weight = FontWeight.SemiBold, align = TextAlign.Center, maxLines = 2) }
        }
    }
}

/** Dims what is behind a modal card and swallows taps on it. */
@Composable
private fun Dimmer(a: Float) { Box(Modifier.fillMaxSize().background(LocalPalette.current.bg.copy(alpha = a)).tap {}) }

private const val TOAST_X = 304
private const val TOAST_Y = 64
private const val TOAST_W = 400      // ends at 704, inside the left column: a toast never covers the Speed card and its gear

/**
 * The toast lane, at the top under the status bar: one card for every short-lived confirmation, so they all appear in the same place,
 * over headers rather than readouts. A safety banner, drawn after, covers a toast; never the other way round.
 */
@Composable
private fun Toast(ic: Ic, label: String, labelW: Int, content: @Composable () -> Unit) {
    val p = LocalPalette.current
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.at(TOAST_X, TOAST_Y).size(TOAST_W.dp, 88.dp).card(s2 = true))
        Icon(ic, 34, p.cyan, Modifier.at(TOAST_X + 20, TOAST_Y + 27))
        Txt(label, 20, 24, p.dim, Modifier.at(TOAST_X + 66, TOAST_Y + 32).width(labelW.dp), maxLines = 1)
        content()
    }
}

/** The top lane: a full-width amber banner for what the driver must act on. A door's icon blinks (once a second) so it is seen at a glance. */
@Composable
private fun SafetyBanner(ic: Ic, title: String, detail: String, pulse: Boolean) {
    val p = LocalPalette.current
    // The blink is a layer alpha read in the draw phase: reading the animated value in composition re-laid out the whole banner,
    // both texts included, at frame rate for as long as a door was open (PERF-22).
    val a: State<Float>? = if (pulse) {
        val t = androidx.compose.animation.core.rememberInfiniteTransition(label = "pulse")
        t.animateFloat(1f, .15f, androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(500),
            androidx.compose.animation.core.RepeatMode.Reverse), label = "a")
    } else null
    // 76 high, ending at y 140: clear of the Speed card's digits and gear, the one number a driver needs while a door is open.
    // It has no action, so a tap on it does nothing (it used to fall through to whatever was underneath).
    Row(
        Modifier.at(24, 64).size(1120.dp, 76.dp).background(p.warn, RoundedCornerShape(Radius.Card.dp)).tap {}.padding(horizontal = 22.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Box(Modifier.graphicsLayer { alpha = a?.value ?: 1f }) { Icon(ic, 40, p.onWarn) }      // the banner stays solid; only the icon blinks
        Txt(title, 34, 40, p.onWarn, family = CockpitFonts.Condensed, weight = FontWeight.Bold)
        Txt(detail, 22, 26, p.onWarn.copy(alpha = .85f), Modifier.weight(1f), weight = FontWeight.SemiBold)
    }
}

@Composable
private fun Banner(y: Int, h: Int, ic: Ic, onTap: () -> Unit, content: @Composable () -> Unit) {
    val p = LocalPalette.current
    Box(Modifier.at(24, y).size(1120.dp, h.dp).background(p.warn, RoundedCornerShape(Radius.Card.dp)).tap(onTap))
    Icon(ic, 36, p.onWarn, Modifier.at(46, y + 16))
    dev.kuntal.cockpit.ui.components.BaselineRow(102, y + 48) { content() }
}

/** The engine-hot card (design px, x0 y0 x1 y1), with its OK inside: under the safety banner, above Meg's caption band. */
internal val COOLANT_CARD = listOf(295, 148, 985, 596)
internal const val COOLANT_OK_W = 280
internal const val COOLANT_OK_H = 72
