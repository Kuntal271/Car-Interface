package dev.kuntal.cockpit.ui.screens

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import dev.kuntal.cockpit.ui.theme.Radius
import dev.kuntal.cockpit.data.ShellFrame
import dev.kuntal.cockpit.data.SourceKind
import dev.kuntal.cockpit.ui.components.BaselineRow
import dev.kuntal.cockpit.ui.components.Ic
import dev.kuntal.cockpit.ui.components.Icon
import dev.kuntal.cockpit.ui.components.IconLabelAt
import dev.kuntal.cockpit.ui.components.LiveTxt
import dev.kuntal.cockpit.ui.components.PillBtn
import dev.kuntal.cockpit.ui.components.SegSlider
import dev.kuntal.cockpit.ui.components.Txt
import dev.kuntal.cockpit.ui.components.at
import dev.kuntal.cockpit.ui.components.card
import dev.kuntal.cockpit.ui.components.tap
import dev.kuntal.cockpit.ui.shell.Brightness
import dev.kuntal.cockpit.ui.shell.QuickControls
import dev.kuntal.cockpit.ui.shell.SystemVolume
import dev.kuntal.cockpit.ui.theme.CockpitFonts
import dev.kuntal.cockpit.ui.theme.LocalPalette
import dev.kuntal.cockpit.ui.theme.LocalSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Quick panel (design: quick.html): opened by tapping the status bar, over a dimmed copy of the current screen. Brightness is this
 * app's window brightness, volume is the music stream. Wi-Fi and Bluetooth show the real state and open the system page (a launcher
 * cannot switch them); Hotspot has no public state, so it is drawn as a link, neither on nor off. Night shows and flips the night
 * colours ([night] is whether they are on now); Screen off starts Standby; Simulator flips the data source; Edit Home opens
 * Settings > Home. With a safety banner up when it opens ([bannerUp]) the panel sits below it, so no control is under the banner;
 * it never moves while open.
 */
@Composable
fun QuickPanel(
    brightness: Brightness, volume: SystemVolume, controls: QuickControls, night: Boolean,
    onNight: () -> Unit, onSimulator: () -> Unit, onStandby: () -> Unit, onSettings: () -> Unit, onDashcam: () -> Unit,
    onNotice: (String) -> Unit, onClose: () -> Unit, onEditHome: () -> Unit,
    bannerUp: Boolean = false, dockShown: Boolean = true,
) {
    val p = LocalPalette.current
    val st = LocalSettings.current
    val cond = CockpitFonts.Condensed
    var wifi by remember { mutableStateOf(controls.wifiOn()) }
    var bt by remember { mutableStateOf(controls.btOn()) }
    // Wi-Fi and Bluetooth have no broadcast we listen to: polled while the panel is open. The volume is not: its own broadcast
    // and the return-to-app refresh already keep it (and its mute) current (PERF-20). Not while Android's own page is over it; back
    // from there they are read at once.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            withContext(Dispatchers.Main) { while (true) { wifi = controls.wifiOn(); bt = controls.btOn(); delay(2_000) } }      // the device's clock
        }
    }
    // Where the panel opens stays put while it is open: a safety banner that comes up later must not move a slider away from
    // the finger. (It then covers only the top of the card, above the brightness slider, and swallows taps there.)
    val dy = remember { if (bannerUp) BANNER_CLEAR else 0 }

    // The backdrop stops at the dock: a dock tap goes to its screen (and closes the panel) instead of only closing the panel.
    // Without a dock ([dockShown] false, Parking) it covers the full width, so no strip of the screen below stays live.
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier.size((if (dockShown) ShellFrame.DOCK_X else ShellFrame.W).dp, ShellFrame.H.dp).background(p.bg.copy(alpha = .8f))
                .clickable(remember { MutableInteractionSource() }, null, onClick = onClose),
        )
        Box(Modifier.at(24, 72 + dy).size(1120.dp, 316.dp).card(s2 = true).clickable(remember { MutableInteractionSource() }, null) {})
        IconLabelAt(48, 98 + dy, Ic.Sun, "Brightness")
        BaselineRow(518, 126 + dy, gap = 2, alignEnd = true) {
            LiveTxt({ brightness.pct.toString() }, 40, 39, p.text, family = cond, weight = FontWeight.SemiBold, tnum = true)
            Txt("%", 23, 28, p.dim, family = cond)
        }
        // inset to x 60: at 0 the knob's centre sits on the slider's start, and at 48 it nearly touched the card edge
        SegSlider(60, 148 + dy, 458, 22, 22, frac = { brightness.pct / 100f }, knob = true) { brightness.set(Math.round(it * 100)) }
        IconLabelAt(48, 204 + dy, Ic.Vol, "Volume")
        BaselineRow(518, 232 + dy, gap = 2, alignEnd = true) {
            LiveTxt({ volume.level.value.toString() }, 40, 39, p.text, family = cond, weight = FontWeight.SemiBold, tnum = true)
            Txt(" / ${volume.max}", 23, 28, p.dim, family = cond)
        }
        SegSlider(60, 254 + dy, 458, 22, 22, frac = { volume.level.value / volume.max.toFloat() }, knob = true) { volume.set(Math.round(it * volume.max)) }
        PillBtn(48, 304 + dy, 250, "All settings", onSettings, h = 64, ic = Ic.Sliders)
        // was "Power menu", which only said that the power menu is the unit's: a control must do something
        PillBtn(310, 304 + dy, 208, "Edit Home", onEditHome, h = 64, ic = Ic.Rows)      // not the dock's Home glyph: this arranges Home

        val sim = st.source == SourceKind.Simulator
        val tiles = listOfNotNull<Pair<Triple<String, Ic, Boolean?>, () -> Unit>>(
            Triple("Wi-Fi", Ic.Wifi, wifi) to { if (!controls.openWifi()) onNotice("Wi-Fi settings aren't available") },
            Triple("Bluetooth", Ic.Bt, bt) to { if (!controls.openBluetooth()) onNotice("Bluetooth settings aren't available") },
            Triple("Hotspot", Ic.Signal, null) to { if (!controls.openHotspot()) onNotice("Hotspot settings aren't available") },
            Triple("Mute", Ic.Mute, volume.muted) to { volume.toggleMute(restore = volume.max / 2) },
            Triple("Night", Ic.Moon, night) to onNight,
            Triple("Screen off", Ic.Power, false) to onStandby,
            (Triple("Dash cam", Ic.Camera, false) to onDashcam).takeIf { st.carData },
            (Triple("Simulator", Ic.Gauge, sim) to onSimulator).takeIf { st.carData },
        )
        val perRow = tiles.size / 2
        val step = (4 * 147.5f) / perRow
        tiles.forEachIndexed { i, (t, act) ->
            val (label, ic, state) = t
            val on = state == true
            val x = 542f + step * (i % perRow); val y = 92 + dy + 144 * (i / perRow)
            val shape = RoundedCornerShape(Radius.Card.dp)
            // null = no known state (a link to the system page): an outline, so it reads neither as on nor as off
            val look = if (state == null) Modifier.border(2.dp, p.hair, shape) else Modifier.background(if (on) p.text else p.chip)
            Box(
                Modifier.at(x.toInt(), y).size((step - 12f).dp, 132.dp).clip(shape).then(look).tap(act),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(ic, 34, if (on) p.bg else p.text)
                    Txt(label, 19, 23, if (on) p.bg else p.text, weight = FontWeight.SemiBold)
                }
            }
        }
    }
}

/** How far the panel moves down while a safety banner (y 64 to 140) is up: its card then starts at 152, just under it. */
private const val BANNER_CLEAR = 80
