package dev.kuntal.cockpit.ui.shell

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.kuntal.cockpit.data.CanboxState
import dev.kuntal.cockpit.data.Fmt
import dev.kuntal.cockpit.data.Overlay
import dev.kuntal.cockpit.data.OverlayQueue
import dev.kuntal.cockpit.data.OverlayRules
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
import dev.kuntal.cockpit.ui.components.tap
import dev.kuntal.cockpit.ui.theme.CockpitFonts
import dev.kuntal.cockpit.ui.theme.LocalPalette
import dev.kuntal.cockpit.ui.theme.LocalSettings
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.distinctUntilChanged

/** Anything can post an overlay (a failed launch, a demo phone call, ...); the host decides what is visible by priority. */
object OverlayBus {
    val events = MutableSharedFlow<Overlay>(extraBufferCapacity = 8, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    fun post(o: Overlay) { events.tryEmit(o) }
}

/**
 * Decides which overlay is visible: the pure rules in [OverlayRules] watched on the live data, then [OverlayQueue] for priority and
 * expiry. Mock Canbox values never raise overlays (a simulated open door must not interrupt a real drive).
 */
@Composable
fun rememberOverlay(
    state: State<VehicleUiState>, canbox: State<CanboxState?>, demo: Boolean, volume: SystemVolume,
    screen: Dest, quickOpen: Boolean, forced: Overlay?, settings: Settings,
): OverlayCtl {
    val queue = remember { OverlayQueue() }
    val current = remember { mutableStateOf(forced?.takeUnless { it.safetyBanner }) }
    val banner = remember { mutableStateOf(forced?.takeIf { it.safetyBanner }) }
    val kick = remember { MutableSharedFlow<Unit>(replay = 1, extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST) }   // not Compose state: bumping it must not recompose the app
    val screenNow by rememberUpdatedStateOf(screen)
    val quickNow by rememberUpdatedStateOf(quickOpen)
    fun now() = SystemClock.elapsedRealtime()
    fun refresh() {
        if (forced != null) return
        current.value = queue.visible(now()); banner.value = queue.banner(now())
    }
    fun show(o: Overlay) { queue.show(o, now()); kick.tryEmit(Unit); refresh() }
    fun clear(kind: String) { queue.clear(kind); kick.tryEmit(Unit); refresh() }

    fun dismiss() { queue.dismiss(now()); kick.tryEmit(Unit); refresh() }
    LaunchedEffect(Unit) { OverlayBus.events.collect { show(it) } }
    LaunchedEffect(Unit) { kick.collectLatest { queue.nextExpiry()?.let { kotlinx.coroutines.delay((it - now()).coerceAtLeast(0) + 20); refresh() } } }

    LaunchedEffect(Unit) {
        snapshotFlow { volume.level.value }.drop(1).collect { v ->
            if (screenNow != Dest.Sound && screenNow != Dest.Media && !quickNow) show(Overlay.Volume(v, volume.max, volume.muted))
        }
    }
    LaunchedEffect(demo) {
        if (demo) { clear("door"); clear("climate"); return@LaunchedEffect }
        snapshotFlow { canbox.value?.climate?.setC }.drop(1).filterNotNull().collect { if (screenNow != Dest.Car) show(Overlay.ClimateChange(it)) }
    }
    LaunchedEffect(demo) {
        if (demo) return@LaunchedEffect
        snapshotFlow { OverlayRules.doorMoving(canbox.value?.doorsOpen ?: emptySet(), state.value.sample?.speedKmh) }
            .distinctUntilChanged { x, y -> x?.door == y?.door }      // not on every km/h
            .collect { if (it != null) show(it) else clear("door") }
    }
    LaunchedEffect(Unit) {
        var active = false
        snapshotFlow { state.value.sample?.coolantC?.let { Math.round(it).toInt() } }.distinctUntilChanged().collect { t ->
            val on = OverlayRules.coolantHigh(t?.toDouble(), active)
            when {
                on && !active -> show(Overlay.CoolantHigh(t ?: 0))                                       // once per episode
                on && t != null && queue.banner(now()) is Overlay.CoolantReminder -> show(Overlay.CoolantReminder(t))   // keep the banner live
                !on -> clear("coolant")
            }
            active = on
        }
    }
    LaunchedEffect(Unit) {
        snapshotFlow { state.value.sample?.let { OverlayRules.lowBattery(it.batteryV, it.rpm) to it.batteryV } }.distinctUntilChanged().collect { r ->
            if (r?.first == true) show(Overlay.LowBattery(r.second ?: 0.0)) else clear("battery")
        }
    }
    LaunchedEffect(Unit) {
        var prev: Double? = null
        snapshotFlow { state.value.sample?.fuelPct }.collect { f ->
            if (OverlayRules.lowFuel(prev, f) && f != null) show(Overlay.LowFuel(Math.round(f).toInt(), null))
            if (f != null) prev = f
        }
    }
    return OverlayCtl(current, banner) { dismiss() }
}

/** [current] is the shared slot; [banner] the safety lane, drawn beside it. */
class OverlayCtl(val current: State<Overlay?>, val banner: State<Overlay?>, val dismiss: () -> Unit)

@Composable
private fun <T> rememberUpdatedStateOf(v: T): State<T> = androidx.compose.runtime.rememberUpdatedState(v)

/**
 * Draws the overlays over everything else. Layout: toasts (volume, climate, notices) and safety banners share the top lane (a banner
 * covers a toast), always on top of anything else; modal cards in the middle. Banners and toasts let touches through; the coolant card and
 * the call card take them, and the coolant card goes away only through its own button (a stray tap must not hide it).
 */
@Composable
fun OverlayLayer(ctl: OverlayCtl, onAnswer: () -> Unit, onDecline: () -> Unit, modifier: Modifier = Modifier) {
    val shown = ctl.current.value
    val b = ctl.banner.value
    if (shown == null && b == null) return
    Box(modifier.fillMaxSize()) {
        shown?.let { Slot(it, ctl.dismiss, onAnswer, onDecline) }
        val tu = LocalSettings.current.tempUnit
        when (b) {
            is Overlay.DoorMoving -> SafetyBanner(Ic.Warn, b.door + " open", "Stop safely and close it.", pulse = true)
            is Overlay.CoolantReminder -> {
                val temp = "Coolant ${Fmt.temp(b.tempC.toDouble(), tu)} ${Units.label(tu)}"
                SafetyBanner(Ic.Thermo, temp, "Reduce load. Stop safely when possible.", pulse = false)
            }
            else -> Unit
        }
    }
}

/** "70 km" or "43 mi": a range in the distance unit that goes with the speed unit. */
private fun range(km: Int, u: SpeedUnit) = "${Fmt.whole(Units.distance(km.toDouble(), u))} ${if (u == SpeedUnit.KMH) "km" else "mi"}"

@Composable
private fun Slot(o: Overlay, onDismiss: () -> Unit, onAnswer: () -> Unit, onDecline: () -> Unit) {
    val p = LocalPalette.current
    val cond = CockpitFonts.Condensed
    val st = LocalSettings.current        // temperatures and distances in the units chosen in Settings, as on the screens
    val tu = st.tempUnit
    Box(Modifier.fillMaxSize()) {
        when (o) {
            is Overlay.Volume -> Toast(if (o.muted) Ic.Mute else Ic.Vol, "Volume") {
                SegSlider(TOAST_X + 152, TOAST_Y + 35, 273, 22, 30, frac = { o.level / o.max.toFloat() }, knob = true)
                dev.kuntal.cockpit.ui.components.BaselineRow(TOAST_X + 446, TOAST_Y + 70, gap = 6) {
                    Txt(o.level.toString(), 56, 50, p.text, family = cond, weight = FontWeight.SemiBold, tnum = true)
                    Txt("/ ${o.max}", 23, 28, p.dim, family = cond)
                }
            }
            is Overlay.ClimateChange -> Toast(Ic.Fan, "Climate set to") {
                dev.kuntal.cockpit.ui.components.BaselineRow(TOAST_X + 260, TOAST_Y + 70, gap = 6) {
                    Txt(Fmt.dec(Units.temp(o.setC, tu), 1), 64, 58, p.text, family = cond, weight = FontWeight.SemiBold, tnum = true)
                    Txt(Units.label(tu), 28, 34, p.dim, family = cond)
                }
            }
            is Overlay.LowBattery -> Banner(708, 68, Ic.Batt) {
                Txt("Battery ${Fmt.dec(o.volts, 1)} V", 30, 36, p.onWarn, family = cond, weight = FontWeight.Bold)
                Txt(" \u00B7 unit will sleep to protect the battery", 20, 24, p.onWarn.copy(alpha = .8f), weight = FontWeight.SemiBold)
            }
            is Overlay.LowFuel -> Banner(708, 68, Ic.Fuel) {
                Txt("Low fuel ${o.pct} %", 30, 36, p.onWarn, family = cond, weight = FontWeight.Bold)
                val left = if (o.rangeKm != null) " \u00B7 about ${range(o.rangeKm, st.speedUnit)} left" else " \u00B7 find a station soon"
                Txt(left, 20, 24, p.onWarn.copy(alpha = .8f), weight = FontWeight.SemiBold)
            }
            // A hint, not a warning: a compact chip under the tach (over its "rpm × 1000" caption), clear of the needle and readouts.
            is Overlay.ShiftUp -> Box(Modifier.at(144, 620).size(360.dp, 60.dp).background(p.accent, RoundedCornerShape(30.dp)), contentAlignment = Alignment.Center) {
                Txt("Shift up \u00B7 gear ${o.gear}", 34, 40, p.onAccent, family = cond, weight = FontWeight.SemiBold)
            }
            is Overlay.CoolantHigh -> {
                Dimmer(.5f)
                Column(
                    Modifier.at(295, 200).size(690.dp, 400.dp).background(p.warn, RoundedCornerShape(26.dp)).padding(vertical = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(Ic.Thermo, 52, p.onWarn)
                    Txt("Coolant high", 50, 56, p.onWarn, family = cond, weight = FontWeight.SemiBold)
                    Row(verticalAlignment = Alignment.Bottom) {
                        Txt(Fmt.temp(o.tempC.toDouble(), tu), 110, 110, p.onWarn, Modifier.alignByBaseline(), cond, FontWeight.SemiBold, tnum = true)
                        Txt(" " + Units.label(tu), 44, 48, p.onWarn, Modifier.alignByBaseline(), cond, FontWeight.SemiBold)
                    }
                    Txt("Reduce load. Stop safely when possible.", 26, 32, p.onWarn, weight = FontWeight.SemiBold)
                }
                // Acknowledge, don't dismiss: the warning becomes a banner until the temperature is back to normal.
                Box(
                    Modifier.at(500, 620).size(280.dp, 80.dp).background(p.onWarn, RoundedCornerShape(40.dp)).tap(onDismiss),
                    contentAlignment = Alignment.Center,
                ) { Txt("OK", 32, 38, p.warn, family = cond, weight = FontWeight.Bold) }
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
                PillBtn(656, 312, 228, "Decline", onDecline, h = 76)
                PillBtn(896, 312, 228, "Answer", onAnswer, h = 76, primary = true)
            }
            is Overlay.Reverse -> {
                Dimmer(.66f)
                Row(
                    Modifier.at(360, 340).size(560.dp, 108.dp).card(s2 = true).padding(horizontal = 22.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    Box(Modifier.size(65.dp, 60.dp).background(p.accent, RoundedCornerShape(50)), contentAlignment = Alignment.Center) {
                        Txt("R", 40, 48, p.onAccent, weight = FontWeight.SemiBold)
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Txt("Reverse", 36, 40, p.text, family = cond, weight = FontWeight.SemiBold)
                        Txt("Opening rear camera", 20, 24, p.dim, letterSpacing = 0.76.sp)
                    }
                    Icon(Ic.Camera, 40, p.cyan)
                }
            }
            is Overlay.Notice -> Row(
                Modifier.at(334, TOAST_Y + 18).size(500.dp, 60.dp).background(p.s2, RoundedCornerShape(50)).padding(horizontal = 24.dp),
                horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
            ) { Txt(o.text, 22, 26, p.text, weight = FontWeight.SemiBold) }
            is Overlay.DoorMoving, is Overlay.CoolantReminder -> Unit     // drawn in the safety lane
        }
    }
}

/** Dims what is behind a modal card and swallows taps on it. */
@Composable
private fun Dimmer(a: Float) { Box(Modifier.fillMaxSize().background(LocalPalette.current.bg.copy(alpha = a)).tap {}) }

private const val TOAST_X = 304
private const val TOAST_Y = 64

/**
 * The toast lane, at the top under the status bar: one card for every short-lived confirmation, so they all appear in the same place,
 * over headers rather than readouts. A safety banner, drawn after, covers a toast; never the other way round.
 */
@Composable
private fun Toast(ic: Ic, label: String, content: @Composable () -> Unit) {
    val p = LocalPalette.current
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.at(TOAST_X, TOAST_Y).size(560.dp, 96.dp).card(s2 = true))
        Icon(ic, 34, p.cyan, Modifier.at(TOAST_X + 22, TOAST_Y + 31))
        Txt(label, 20, 24, p.dim, Modifier.at(TOAST_X + 70, TOAST_Y + 36).width(180.dp))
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
    Row(
        Modifier.at(24, 64).size(1120.dp, 100.dp).background(p.warn, RoundedCornerShape(24.dp)).padding(horizontal = 26.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Box(Modifier.graphicsLayer { alpha = a?.value ?: 1f }) { Icon(ic, 48, p.onWarn) }      // the banner stays solid; only the icon blinks
        Txt(title, 42, 48, p.onWarn, family = CockpitFonts.Condensed, weight = FontWeight.Bold)
        Txt(detail, 24, 28, p.onWarn.copy(alpha = .85f), Modifier.weight(1f), weight = FontWeight.SemiBold)
    }
}

@Composable
private fun Banner(y: Int, h: Int, ic: Ic, content: @Composable () -> Unit) {
    val p = LocalPalette.current
    Box(Modifier.at(24, y).size(1120.dp, h.dp).background(p.warn, RoundedCornerShape(24.dp)))
    Icon(ic, 36, p.onWarn, Modifier.at(46, y + 16))
    dev.kuntal.cockpit.ui.components.BaselineRow(102, y + 48) { content() }
}
