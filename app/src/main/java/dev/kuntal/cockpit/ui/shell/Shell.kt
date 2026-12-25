package dev.kuntal.cockpit.ui.shell

import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.kuntal.cockpit.DebugHooks
import dev.kuntal.cockpit.data.Fmt
import dev.kuntal.cockpit.data.Link
import dev.kuntal.cockpit.data.ShellFrame
import dev.kuntal.cockpit.data.VehicleUiState
import dev.kuntal.cockpit.ui.components.Ic
import dev.kuntal.cockpit.ui.components.Icon
import dev.kuntal.cockpit.ui.components.LiveTxt
import dev.kuntal.cockpit.ui.components.Txt
import dev.kuntal.cockpit.ui.components.at
import dev.kuntal.cockpit.ui.components.tap
import dev.kuntal.cockpit.ui.components.key
import dev.kuntal.cockpit.ui.components.BaselineRow
import dev.kuntal.cockpit.ui.theme.CockpitFonts
import dev.kuntal.cockpit.ui.theme.LocalPalette
import dev.kuntal.cockpit.ui.theme.LocalSettings
import dev.kuntal.cockpit.ui.voice.MegMark
import dev.kuntal.cockpit.voice.core.MegLook
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import java.util.Locale

enum class Dest(val label: String, val icon: Ic, val dock: Boolean = true) {
    Home("Home", Ic.Home), Drive("Drive", Ic.Gauge), Car("Car", Ic.Car), Media("Media", Ic.Music),
    Phone("Phone", Ic.Phone), Maps("Maps", Ic.Nav), Apps("Apps", Ic.Grid), Settings("Settings", Ic.Sliders),
    // screens without a dock slot of their own (reached from Home, Drive, Car, Media and Settings)
    Trips("Trips", Ic.Route, dock = false), Parking("Parking", Ic.Park, dock = false), Diagnostics("Diagnostics", Ic.Pulse, dock = false),
    Sound("Sound", Ic.Eq, dock = false), PhoneDemo("Phone", Ic.Phone, dock = false), RadioDemo("Radio", Ic.Radio, dock = false),
    Projection("Projection", Ic.Cast, dock = false), Split("Maps & music", Ic.Split, dock = false),
    // full-screen states with no status bar or dock
    Boot("Boot", Ic.Power, dock = false), Standby("Standby", Ic.Moon, dock = false),
    ;

    companion object {
        /** The dock from top to bottom. Without [car] data (Cockpit Lite) Trips takes the place of the gauges and the car. */
        fun dock(car: Boolean): List<Dest> = if (car) entries.filter { it.dock } else listOf(Home, Media, Phone, Maps, Trips, Apps, Settings)

        /** Screens that only the car's readings or the Canbox could fill, or that stand in with invented ones. */
        private val CAR_ONLY = setOf(Drive, Car, Parking, Sound, PhoneDemo, RadioDemo, Projection)

        /** The screens this build has, for the dock, Home and Meg ("open the drive screen"). */
        fun names(car: Boolean): List<String> = (if (car) entries else entries - CAR_ONLY).map { it.name }
    }
}

/**
 * Which dock slot lights up for a screen. Trips, Diagnostics and Sound are opened from Home's tiles, so Home stays lit (lighting Apps or
 * Media pointed at a dock slot that does not lead there). Radio is one of Media's own tabs.
 */
fun Dest.dockSlot(car: Boolean = true): Dest? = when (this) {
    Dest.Trips -> if (car) Dest.Home else Dest.Trips          // Cockpit Lite has it in the dock
    Dest.Diagnostics, Dest.Sound -> Dest.Home
    Dest.RadioDemo -> Dest.Media
    Dest.PhoneDemo -> Dest.Phone
    Dest.Projection, Dest.Split -> Dest.Maps
    else -> if (dock) this else null
}

/** "Fri 30 Oct": the status bar's date, also used by Standby so the two read alike. */
val DATE_FORMAT: java.time.format.DateTimeFormatter = java.time.format.DateTimeFormatter.ofPattern("EEE d MMM", Locale.US)

/**
 * 1280 x 56 status bar. Positions are the measured design coordinates. [muted] is whether the music is muted: the volume readout then
 * says so (the quick panel's Mute kept the level, and the bar went on showing "7" beside a speaker while nothing played). [open]: no
 * ground of its own, the picture that fills Home goes on under it.
 */
@Composable
fun StatusBar(
    state: State<VehicleUiState>, volume: State<Int>, onMeg: () -> Unit = {}, muted: () -> Boolean = { false }, open: Boolean = false,
    onTap: () -> Unit = {},
    /** The next turn while a route runs (null otherwise, and on Maps itself): shown in the middle, its tap opens Maps ([onTurn]). */
    turn: State<dev.kuntal.cockpit.data.TurnLine?> = NO_TURN, onTurn: () -> Unit = {},
) {
    val p = LocalPalette.current
    val ctx = LocalContext.current
    // The face shows hours and minutes only, so `now` is truncated to the minute: an equal value writes nothing, invalidates nothing
    // and an idle screen draws no frame between two minute changes (it used to draw one every second).
    var now by remember { mutableStateOf(LocalDateTime.now().truncatedTo(ChronoUnit.MINUTES)) }
    var clockEpoch by remember { mutableStateOf(0) }              // bumped when the system clock or zone is set: re-aim the minute timer
    DisposableEffect(ctx) {
        val r = object : BroadcastReceiver() { override fun onReceive(c: Context?, i: Intent?) { clockEpoch++ } }
        ctx.registerReceiver(r, IntentFilter().apply { addAction(Intent.ACTION_TIME_CHANGED); addAction(Intent.ACTION_TIMEZONE_CHANGED) })
        onDispose { ctx.unregisterReceiver(r) }
    }
    LaunchedEffect(clockEpoch) {
        while (true) {
            val t = LocalDateTime.now()
            now = t.truncatedTo(ChronoUnit.MINUTES)
            delay(60_000L - (t.second * 1_000L + t.nano / 1_000_000L) + 25)      // wake just after the next minute boundary
        }
    }
    val snap = DebugHooks.snapshot
    val st = LocalSettings.current
    Box(Modifier.at(0, 0).width(1280.dp).height(56.dp).background(if (open || p.skin?.behind == true) Color.Transparent else p.bg).clickable(remember { MutableInteractionSource() }, null, onClick = onTap)) {
        val strip = p.skin?.art?.scenery?.border
        if (open) Unit
        else if (strip == null) Box(Modifier.at(0, 55).width(1280.dp).height(1.dp).background(p.hairSoft))
        else dev.kuntal.cockpit.ui.theme.BorderStrip(strip, Modifier.at(0, 48).size(1280.dp, 8.dp))
        val time = if (snap) DebugHooks.CLOCK else Fmt.clock(now.hour, now.minute, st.clock)
        BaselineRow(28, 42, gap = 14) {          // the date after the clock, however wide its lettering
            Txt(time, 36, 36, p.text, family = CockpitFonts.Condensed, weight = FontWeight.Medium)
            Txt(if (snap) DebugHooks.DATE else DATE_FORMAT.format(now), 21, 25, p.dim)
        }
        val line = turn.value
        if (line == null) LinkRow(state, snap) else TurnChip(line, onTurn)
        Readouts(state, volume, onMeg, muted, snap)
    }
}

private val NO_TURN: State<dev.kuntal.cockpit.data.TurnLine?> = androidx.compose.runtime.mutableStateOf(null)

/**
 * The next turn in the middle of the bar (x 420 to 860): its arrow, how far, and the words, cut to one line. A tap opens Maps; the
 * touch area is the full 56 px bar height and takes the tap before the bar's own (the quick panel).
 */
@Composable
private fun TurnChip(line: dev.kuntal.cockpit.data.TurnLine, onTurn: () -> Unit) {
    val p = LocalPalette.current
    Row(
        Modifier.at(TURN_X, 0).size(TURN_W.dp, 56.dp).clickable(remember { MutableInteractionSource() }, null, onClick = onTurn)
            .semantics { contentDescription = "Next turn: open Maps" },
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically,
    ) {
        line.turn?.let { dev.kuntal.cockpit.ui.screens.TurnArrow(it, p.cyan, Modifier.size(32.dp)) }
        line.distance?.let { Txt(it, 24, 28, p.text, family = CockpitFonts.Condensed, weight = FontWeight.SemiBold, maxLines = 1) }
        Txt(line.words, 21, 25, p.dim, Modifier.widthIn(max = TURN_WORDS_W.dp), maxLines = 1)
    }
}

private const val TURN_X = 420
private const val TURN_W = 440
private const val TURN_WORDS_W = 300

/**
 * The connection indicator, centred on the bar: dot + label. Only the OBD adapter has a live source, so it is the only link named;
 * with made-up data the bar says "Demo data" instead.
 */
@Composable
private fun LinkRow(state: State<VehicleUiState>, snap: Boolean) {
    val st = LocalSettings.current
    val link by remember { derivedStateOf { state.value.link } }       // recompose on a link change, not on every sample
    val obdOn = link == Link.Connected || link == Link.Simulated
    if (!st.carData) {          // Cockpit Lite: the one link it has
        Row(Modifier.at(0, 17).width(1280.dp), horizontalArrangement = Arrangement.Center) { LinkItem("GPS", null, on = obdOn, warn = link == Link.Lost) }
        return
    }
    // one word for the whole bar while the data is made up, not "sim" four times
    val demo = !snap && (link == Link.Simulated || st.madeUpCar)       // an adapter's own state, lost included, whatever "Demo data" says
    Row(Modifier.at(0, 16).width(1280.dp), horizontalArrangement = Arrangement.Center) {
        if (demo) LinkItem("Demo data", null, on = true) else LinkItem("OBD", null, on = obdOn, warn = link == Link.Lost)
    }
}

/** Meg's button and the readouts, right-aligned 28 px from the edge. A muted volume says "Muted" beside the mute icon. */
@Composable
private fun Readouts(state: State<VehicleUiState>, volume: State<Int>, onMeg: () -> Unit, muted: () -> Boolean, snap: Boolean) {
    val st = LocalSettings.current
    val batteryHold = remember { dev.kuntal.cockpit.data.BatteryHold() }
    Row(Modifier.at(0, 16).width(1252.dp), horizontalArrangement = Arrangement.spacedBy(22.dp, Alignment.End)) {
        MegButton(onMeg)
        if (st.carData) {
            StatusReadout(Ic.Sun) { state.value.sample?.ambientC?.let { Fmt.temp(it, st.tempUnit) + "\u00B0" } ?: Fmt.DASH }
            StatusReadout(Ic.Batt, warn = { batteryHold.of(state.value.sample).warn }) {
                state.value.sample?.batteryV?.let { Fmt.dec(it, 1) + " V" } ?: Fmt.DASH
            }
        }
        // read here, not in the readout's lambda: the icon changes with it (rarely: a mute or unmute, never per volume step)
        val off = !snap && muted()
        StatusReadout(if (off) Ic.Mute else Ic.Vol) {
            val level = if (snap) DebugHooks.VOLUME else volume.value
            if (off && level > 0) "Muted" else level.toString()        // at 0 the number says it already
        }
    }
}

@Composable
private fun LinkItem(label: String, tag: String?, on: Boolean, warn: Boolean = false) {
    val p = LocalPalette.current
    val dot = when { warn -> p.warn; on -> p.cyan; else -> p.dim.copy(alpha = .45f) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Canvas(Modifier.size(12.dp)) { drawCircle(dot) }
        Txt(label, 20, 24, if (on) p.text else p.dim)
        if (tag != null) Txt(tag, 18, 22, p.dim, weight = FontWeight.SemiBold)
    }
}

/**
 * Tap to talk to Meg: the wake word's twin for a unit without a steering-wheel key, a phone, or a noisy cabin. Her mark on a key, no label:
 * with "Meg" written out it ran into the link indicators on a real device's font.
 */
@Composable
private fun MegButton(onClick: () -> Unit) {
    val p = LocalPalette.current
    // the key is 58x38 to look at; the target is 76x56 around it (it is used while driving)
    Box(Modifier.offset(y = (-16).dp).size(76.dp, 56.dp).tap(onClick), contentAlignment = Alignment.Center) {
        Box(Modifier.size(58.dp, 38.dp).key(fill = p.chip), contentAlignment = Alignment.Center) {
            MegMark(MegLook.Idle, Modifier.size(30.dp))         // her own mark, still (no frames), the same one her layer animates
        }
    }
}

@Composable
private fun StatusReadout(ic: Ic, warn: () -> Boolean = { false }, read: () -> String) {
    val p = LocalPalette.current
    val amber by remember { derivedStateOf(warn) }                   // a dead alternator while driving (night review C21)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(ic, 22, if (amber) p.warn else p.dim)
        LiveTxt(read, 21, 24, if (amber) p.warn else p.text)
    }
}

/** 112 px right-edge dock (right-hand-drive market). Tile and spacing are the measured design values. */
@Composable
fun Dock(current: Dest, open: Boolean = false, onSelect: (Dest) -> Unit) {
    val p = LocalPalette.current
    val car = LocalSettings.current.carData
    // ShellFrame holds these numbers because the music window (data/AppWindow.kt) is sized to the area left of the dock and below the bar
    val frame = Modifier.at(ShellFrame.DOCK_X, ShellFrame.STATUS_BAR_H).width(ShellFrame.DOCK_W.dp).height((ShellFrame.H - ShellFrame.STATUS_BAR_H).dp)
    Box(frame.background(if (open || p.skin?.behind == true) Color.Transparent else p.bg)) {
        if (!open) Box(Modifier.width(1.dp).fillMaxSize().background(p.hairSoft))
        Dest.dock(car).forEachIndexed { i, d ->
            val top = 8 + 91 * i
            val on = d == current.dockSlot(car)
            Box(
                Modifier.at(11, top + 3).size(91.dp, 85.dp)
                    .tap { onSelect(d) },
            ) {
                // where you are: a mark on the rail and full-strength lettering, not a filled button
                if (on) Box(Modifier.at(-11, 0).size(5.dp, 85.dp).background(p.accent))
                Icon(d.icon, 32, if (on) p.text else p.dim, Modifier.at(29, 12))
                Txt(
                    d.label, 20, 24, if (on) p.text else p.dim,
                    Modifier.width(91.dp).at(0, 49), weight = FontWeight.Medium, align = TextAlign.Center,
                )
            }
        }
    }
}
