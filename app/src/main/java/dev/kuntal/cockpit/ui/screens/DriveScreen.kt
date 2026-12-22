package dev.kuntal.cockpit.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.kuntal.cockpit.data.BoostBar
import dev.kuntal.cockpit.data.Fmt
import dev.kuntal.cockpit.data.PressureUnit
import dev.kuntal.cockpit.data.SpeedUnit
import dev.kuntal.cockpit.data.Units
import dev.kuntal.cockpit.data.VehicleUiState
import dev.kuntal.cockpit.ui.components.Ic
import dev.kuntal.cockpit.ui.components.Icon
import dev.kuntal.cockpit.ui.components.LiveTxt
import dev.kuntal.cockpit.ui.components.SegBar
import dev.kuntal.cockpit.ui.components.StaticLayer
import dev.kuntal.cockpit.ui.components.TachArc
import dev.kuntal.cockpit.ui.components.TachFace
import dev.kuntal.cockpit.ui.components.Txt
import dev.kuntal.cockpit.ui.components.ValueUnit
import dev.kuntal.cockpit.ui.components.at
import dev.kuntal.cockpit.ui.components.baselineAt
import dev.kuntal.cockpit.ui.components.card
import dev.kuntal.cockpit.ui.components.pill
import dev.kuntal.cockpit.ui.components.smoothed
import dev.kuntal.cockpit.ui.theme.CockpitFonts
import dev.kuntal.cockpit.ui.theme.LocalPalette
import dev.kuntal.cockpit.ui.theme.LocalSettings


/**
 * Drive: tach + speed, boost, four vitals, trip strip. Layout is the measured design (1280 x 800 grid).
 * Every value is read from [s] inside a text/draw lambda, so telemetry at 20 Hz recomposes only the strings that changed.
 */
@Composable
fun DriveScreen(s: State<VehicleUiState>) {
    val p = LocalPalette.current
    val st = LocalSettings.current
    val u = st.speedUnit; val pu = st.pressureUnit; val tu = st.tempUnit
    val cond = CockpitFonts.Condensed
    val rpm = smoothed(0.06f) { (s.value.sample?.rpm ?: 0.0).toFloat() }
    val boostBar = smoothed(0.09f) { ((s.value.sample?.boostKpa ?: 0.0) / 100.0).toFloat() }

    // Four render nodes, so that whatever changes re-records only what it owns (the same trick Home uses):
    //   1. static furniture: recorded once and replayed;      2. rpm-driven, redrawn per frame while the rpm glides: tach arc + shift bar;
    //   3. boost bar, redrawn per frame while the boost glides; 4. everything that follows the 20 Hz sample: text, tile bars.
    // Stacking order is unchanged (furniture under values), so the pixels are identical.
    Box(Modifier.fillMaxSize()) {
        StaticLayer {
            Txt("Shift ${Fmt.grouped(st.shiftRpm)} rpm", 19, 21, p.dim, Modifier.at(1013, 70))
            TachFace(Modifier.at(24, 96).size(600.dp), maxRpm = st.tachMaxRpm.toFloat(), redRpm = st.redlineRpm.toFloat())
            Txt(Units.label(u), 22, 26, p.dim, Modifier.at(30, 460).width(594.dp), cond, FontWeight.Medium, TextAlign.Center)
            Box(Modifier.at(652, 100).size(492.dp, 262.dp).card())
            IconLabel(676, 121, Ic.Bolt, "Boost")
            BoostScale(pu)
            TileFrame(652, 374, Ic.Thermo, "Coolant")
            TileFrame(904, 374, Ic.Fan, "Intake air")
            TileFrame(652, 536, Ic.Gauge, "Throttle")
            TileFrame(904, 536, Ic.Fuel, "Fuel")
            Box(Modifier.at(24, 698).size(1120.dp, 78.dp).card(fillAlpha = .55f, flat = true))
            Txt("Trip A", 19, 21, p.dim, Modifier.at(46, 704))
            Txt("Average", 19, 21, p.dim, Modifier.at(270, 704))
            Txt("Top speed", 19, 21, p.dim, Modifier.at(494, 704))
            Txt("0\u2013100 km/h best", 19, 21, p.dim, Modifier.at(719, 704))
            Txt("Engine load", 19, 21, p.dim, Modifier.at(943, 704))
        }

        Layer {
            // shift-light bar (48 segments)
            val shiftLit = remember { derivedStateOf { Fmt.lit(((rpm.value - (st.shiftRpm - 2000)) / 2000f).toDouble().coerceIn(0.0, 1.0), 48) } }
            SegBar(48, 10.dp, Modifier.at(24, 75).width(977.dp), litCount = { shiftLit.value })
            TachArc(rpm, Modifier.at(24, 96).size(600.dp), maxRpm = st.tachMaxRpm.toFloat(), redRpm = st.redlineRpm.toFloat())
        }

        Layer {
            val segs = remember { derivedStateOf { BoostBar.segments(boostBar.value.toDouble()) } }       // one evaluation per read, equal segments = no redraw
            SegBar(
                BoostBar.N, 28.dp, Modifier.at(676, 276).width(444.dp),
                litFrom = { segs.value.litFrom }, litCount = { segs.value.litCount },
                vacuumFrom = { segs.value.vacFrom }, vacuumCount = { segs.value.vacCount },
            )
        }

        Layer {
            SpeedNumerals(s, u)
            Row(
                Modifier.at(248, 566).size(151.dp, 40.dp).pill(), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Txt("Gear", 20, 24, p.text, weight = FontWeight.SemiBold)
                LiveTxt({ Fmt.gear(s.value.gear) }, 26, 31, p.text, weight = FontWeight.SemiBold)
                // "est." qualifies a gear; with no gear (stopped, clutch in) the pill reads just "Gear –"
                val known by remember { derivedStateOf { s.value.gear != null } }
                if (known) Txt("\u00B7 est.", 20, 24, p.text, weight = FontWeight.SemiBold)
            }

            Row(
                Modifier.at(968, 120).size(152.dp, 32.dp).pill(border = p.cyan.copy(alpha = .5f)),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically,
            ) {
                Txt("Peak", 18, 22, p.cyan, weight = FontWeight.SemiBold)
                LiveTxt({ s.value.trip.peakBoostKpa?.let { Fmt.boost(it, pu) } ?: Fmt.DASH }, 18, 22, p.cyan, weight = FontWeight.SemiBold)
                Txt(Units.label(pu), 18, 22, p.cyan, weight = FontWeight.SemiBold)
            }
            BoostValue(s, pu)

            // four vitals
            TileLive(652, 374, Units.label(tu), { Fmt.temp(s.value.sample?.coolantC, tu) }, hot = { coolantHot(s) }) {
                Fmt.lit(Fmt.fraction(s.value.sample?.coolantC, 40.0, 120.0), 20)
            }
            TileLive(904, 374, Units.label(tu), { Fmt.temp(s.value.sample?.intakeC, tu) }) { Fmt.lit(Fmt.fraction(s.value.sample?.intakeC, 0.0, 110.0), 20) }
            TileLive(652, 536, "%", { Fmt.whole(s.value.sample?.throttlePct) }) { Fmt.lit(Fmt.fraction(s.value.sample?.throttlePct, 0.0, 100.0), 20) }
            TileLive(904, 536, "%", { Fmt.whole(s.value.sample?.fuelPct) }) { Fmt.lit(Fmt.fraction(s.value.sample?.fuelPct, 0.0, 100.0), 20) }

            // trip strip
            TripValue(46, if (u == SpeedUnit.KMH) "km" else "mi", { Fmt.distance(s.value.trip.distanceKm, u) })
            TripValue(270, Units.label(u), { Fmt.speed(s.value.trip.avgKmh, u) })
            TripValue(494, Units.label(u), { Fmt.speed(s.value.trip.topKmh, u) })
            val best by remember { derivedStateOf { s.value.trip.zeroTo100Best != null } }      // no run yet: a plain dash, no unit, no accent
            TripValue(719, if (best) "s" else "", { s.value.trip.zeroTo100Best?.let { Fmt.dec(it, 1) } ?: Fmt.DASH }, accent = best)
            TripValue(943, "%", { Fmt.whole(s.value.sample?.loadPct) })
        }
    }
}

/** The big boost reading. No reading yet: a small dim dash and no unit, not a 120 sp white bar (flips once, so this recomposes once). */
@Composable
private fun BoostValue(s: State<VehicleUiState>, pu: PressureUnit) {
    val p = LocalPalette.current
    val cond = CockpitFonts.Condensed
    val noBoost by remember { derivedStateOf { s.value.sample?.boostKpa == null } }
    ValueUnit(
        676, 261,
        value = {
            LiveTxt(
                { s.value.sample?.boostKpa?.let { Fmt.boost(it, pu) } ?: Fmt.DASH }, if (noBoost) 56 else 120, if (noBoost) 56 else 120,
                if (noBoost) p.dim else p.text, family = cond, weight = FontWeight.SemiBold, letterSpacing = 0.sp, tnum = true,
            )
        },
        unit = { if (!noBoost) Txt(Units.label(pu), 23, 28, p.dim, family = cond) },
    )
}

/**
 * The centre speed. 236 sp for one or two digits; three digits (130) at 236 sp ran into the tach numerals, so they drop to 176 sp.
 * The first baseline stays at design y 446 whatever the size. Recomposes only when the string changes.
 */
@Composable
private fun SpeedNumerals(s: State<VehicleUiState>, u: SpeedUnit) {
    val p = LocalPalette.current
    val text by remember(u) { derivedStateOf { Fmt.speed(s.value.sample?.speedKmh, u) } }
    // no reading yet: a quiet dim dash, not a 236 sp white block that reads as a redaction
    val none = text == Fmt.DASH
    val size = when { none -> 96; text.length >= 3 -> 176; else -> 236 }
    Txt(
        text, size, size, if (none) p.dim else p.text, Modifier.width(600.dp).baselineAt(24, 446),
        CockpitFonts.Condensed, FontWeight.SemiBold, TextAlign.Center, letterSpacing = 0.sp, tnum = true,
    )
}

/** A full-screen render node of its own: content inside is recorded once and replayed until something *inside* it changes. */
@Composable
private fun Layer(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().graphicsLayer()) { content() }
}

/** Dim label with its 22 px line icon in front (8 px gap), as every card label in the design. */
@Composable
private fun IconLabel(x: Int, y: Int, ic: Ic, text: String) {
    val p = LocalPalette.current
    Row(Modifier.at(x, y), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(ic, 22, p.dim)
        Txt(text, 19, 26, p.dim)
    }
}

@Composable
private fun BoostScale(pu: PressureUnit) {
    val p = LocalPalette.current
    val w = 444; val x0 = 676
    fun cx(bar: Double) = x0 + ((bar - BoostBar.MIN_BAR) / (BoostBar.MAX_BAR - BoostBar.MIN_BAR) * w).toInt()
    fun tick(bar: Double) = Fmt.boostTick(bar * 100.0, pu)            // labels follow the chosen pressure unit, positions stay on the bar scale
    Txt(tick(-1.0), 18, 22, p.dim, Modifier.at(x0, 310))
    Txt(tick(0.0), 18, 22, p.dim, Modifier.at(cx(0.0) - 5, 310))
    for (b in listOf(0.5, 1.0)) Txt(tick(b), 18, 22, p.dim, Modifier.at(cx(b) - 16, 310))
    Txt(tick(1.5), 18, 22, p.dim, Modifier.width(60.dp).at(x0 + w - 60, 310), align = TextAlign.End)
}

@Composable
private fun TileFrame(x: Int, y: Int, ic: Ic, label: String) {
    Box(Modifier.at(x, y).size(240.dp, 150.dp).card())
    IconLabel(x + 24, y + 18, ic, label)
}

@Composable
private fun TileLive(x: Int, y: Int, unit: String, value: () -> String, hot: () -> Boolean = { false }, lit: () -> Int) {
    val p = LocalPalette.current
    val warn by androidx.compose.runtime.remember { androidx.compose.runtime.derivedStateOf(hot) }   // stays amber after the alert is acknowledged
    ValueUnit(
        x + 24, y + 105,
        value = { LiveTxt(value, 64, 64, if (warn) p.warn else p.text, family = CockpitFonts.Condensed, weight = FontWeight.Bold, tnum = true) },
        unit = { Txt(unit, 23, 28, p.dim, family = CockpitFonts.Condensed) },
    )
    SegBar(20, 14.dp, Modifier.at(x + 24, y + 116).width(192.dp), litCount = lit)
}

@Composable
private fun TripValue(x: Int, unit: String, value: () -> String, accent: Boolean = false) {
    val p = LocalPalette.current
    ValueUnit(
        x, 765,
        value = { LiveTxt(value, 40, 40, if (accent) p.cyan else p.text, family = CockpitFonts.Condensed, weight = FontWeight.Bold, tnum = true) },
        unit = { Txt(unit, 23, 28, p.dim, family = CockpitFonts.Condensed) },
    )
}

/** Coolant at or over the warning limit: its readout stays amber after the alert is acknowledged. */
private fun coolantHot(s: androidx.compose.runtime.State<dev.kuntal.cockpit.data.VehicleUiState>) =
    (s.value.sample?.coolantC ?: 0.0) >= dev.kuntal.cockpit.data.OverlayRules.COOLANT_HIGH_C
