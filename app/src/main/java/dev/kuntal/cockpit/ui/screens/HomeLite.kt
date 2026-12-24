package dev.kuntal.cockpit.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.kuntal.cockpit.data.Fmt
import dev.kuntal.cockpit.data.GpsWait
import dev.kuntal.cockpit.data.HomeContent
import dev.kuntal.cockpit.data.HomeTile
import dev.kuntal.cockpit.data.Shortcut
import dev.kuntal.cockpit.data.TripFmt
import dev.kuntal.cockpit.data.Units
import dev.kuntal.cockpit.data.VehicleUiState
import dev.kuntal.cockpit.ui.components.Ic
import dev.kuntal.cockpit.ui.components.LiveTxt
import dev.kuntal.cockpit.ui.components.Txt
import dev.kuntal.cockpit.ui.components.ValueUnit
import dev.kuntal.cockpit.ui.components.at
import dev.kuntal.cockpit.ui.components.card
import dev.kuntal.cockpit.ui.components.tap
import dev.kuntal.cockpit.ui.shell.Dest
import dev.kuntal.cockpit.ui.theme.CockpitFonts
import dev.kuntal.cockpit.ui.theme.LocalPalette
import dev.kuntal.cockpit.ui.theme.LocalSettings

// Home's right column in Cockpit Lite (Settings.carData off, ADR-0017): the speed and the trip from the GPS where the full app has the
// engine, then mileage, service and drive score from the owner's own records. The same lines, sizes and type as the full app's.

/** The still part: the lines, the labels, and the figures that change only when a record does. */
@Composable
internal fun LiteFrames(content: HomeContent, onAction: (HomeAction) -> Unit) = Box(Modifier.fillMaxSize()) {
    val p = LocalPalette.current
    Box(Modifier.at(728, 342).size(416.dp, 170.dp).tap { onAction(HomeAction.Go(Dest.Trips)) })
    for (y in listOf(342, 518, 662)) Rule(752, y, 368)
    CardLabel(752, 356, Ic.Route, "Trip A")
    Txt("Driving", 21, 25, p.dim, Modifier.at(752, 447))
    Txt("Average", 21, 25, p.dim, Modifier.at(890, 447))
    Txt("Top", 21, 25, p.dim, Modifier.at(1028, 447))

    val fuel = content.tile(HomeTile.Mileage)
    Box(Modifier.at(728, 524).size(416.dp, 130.dp).tap { onAction(HomeAction.Go(Dest.Trips)) })
    CardLabel(752, 538, Ic.Fuel, "Mileage")
    Figure(752, 627, fuel)
    Txt(fuel.title, 23, 26, p.text, Modifier.at(930, 574).width(190.dp), CockpitFonts.Condensed, FontWeight.SemiBold, TextAlign.End, maxLines = 1)
    Txt(fuel.subtitle, 21, 25, p.dim, Modifier.at(930, 603).width(190.dp), align = TextAlign.End, maxLines = 1)

    SmallCard(VITAL_X[0], Ic.Calendar, "Service", content.tile(HomeTile.Service)) { onAction(HomeAction.Go(Dest.Diagnostics)) }
    SmallCard(VITAL_X[1], Ic.Gauge, "Drive score", content.tile(HomeTile.DriveScore)) { onAction(HomeAction.Go(Dest.Trips)) }
}

@Composable
private fun SmallCard(x: Int, ic: Ic, label: String, t: Shortcut, onTap: () -> Unit) = Box(Modifier.fillMaxSize()) {
    Box(Modifier.at(x, 666).size(202.dp, 110.dp).tap(onTap))
    CardLabel(x + 24, 684, ic, label)
    Figure(x + 24, 759, t)
}

/** A record's figure at 56, or its words ("Not set") at 36, which fit the small card. */
@Composable
private fun Figure(x: Int, baseline: Int, t: Shortcut) {
    val p = LocalPalette.current
    val shown = if (t.value == Fmt.DASH) "None yet" else t.value       // words, not a lone dash, before the first drive
    val size = if (shown.length <= FIGURE_CHARS) 56 else 36
    val ink = when { t.warn -> p.warn; t.value == Fmt.DASH || t.value.length > FIGURE_CHARS -> p.dim; else -> p.text }
    ValueUnit(
        x, baseline,
        value = { Txt(shown, size, size, ink, family = CockpitFonts.Condensed, weight = FontWeight.Medium, tnum = true) },
        unit = { t.unit?.takeIf { t.value != Fmt.DASH }?.let { Txt(it, 23, 28, p.dim, family = CockpitFonts.Condensed) } },
    )
}

/** The moving part: the speed, and Trip A's distance, time, average and top speed. Read in leaf lambdas, as the full app's column. */
@Composable
internal fun LiteColumn(s: State<VehicleUiState>, gps: GpsWait) = Box(Modifier.fillMaxSize()) {
    val p = LocalPalette.current
    val u = LocalSettings.current.speedUnit
    val cond = CockpitFonts.Condensed
    SpeedReadout(s, u, if (gps == GpsWait.Searching) "Finding GPS" else "No GPS", hint(gps))
    SpeedBar(s)
    ValueUnit(
        752, 431,
        value = { LiveTxt({ Fmt.distance(s.value.trip.distanceKm, u) }, 56, 56, p.text, family = cond, weight = FontWeight.Medium, tnum = true) },
        unit = { Txt(Fmt.distUnit(u), 23, 28, p.dim, family = cond) },
    )
    val cells = listOf<Pair<Int, () -> String>>(
        752 to { TripFmt.duration(s.value.trip.elapsedSec.coerceIn(0, Int.MAX_VALUE.toLong()).toInt()) },
        890 to { Fmt.speed(s.value.trip.avgKmh, u) + " " + Units.label(u) },
        1028 to { Fmt.speed(s.value.trip.topKmh, u) + " " + Units.label(u) },
    )
    for ((x, read) in cells) LiveTxt(read, 24, 28, p.text, Modifier.at(x, 473), cond, FontWeight.Medium, tnum = true)
}

private fun hint(gps: GpsWait) = when (gps) {
    GpsWait.NotAllowed -> "Tap to allow location"
    GpsWait.Approximate -> "Only approximate now. Tap for precise"
    GpsWait.SwitchedOff -> "Location is off. Tap to switch it on"
    GpsWait.Searching -> "It needs a clear view of the sky"
}

private const val FIGURE_CHARS = 5
