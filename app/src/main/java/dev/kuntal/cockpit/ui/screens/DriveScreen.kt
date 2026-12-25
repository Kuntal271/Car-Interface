package dev.kuntal.cockpit.ui.screens

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.rememberUpdatedState
import dev.kuntal.cockpit.DebugHooks
import dev.kuntal.cockpit.data.Link
import dev.kuntal.cockpit.data.MotionMode
import dev.kuntal.cockpit.ui.components.NeedleSweep
import androidx.compose.runtime.getValue
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.platform.LocalDensity
import dev.kuntal.cockpit.ui.theme.displayFont
import dev.kuntal.cockpit.ui.components.Tabular
import dev.kuntal.cockpit.data.BoostBar
import dev.kuntal.cockpit.data.Fmt
import dev.kuntal.cockpit.data.PressureUnit
import dev.kuntal.cockpit.data.SpeedUnit
import dev.kuntal.cockpit.data.Units
import dev.kuntal.cockpit.data.VehicleUiState
import dev.kuntal.cockpit.ui.components.BaselineRow
import dev.kuntal.cockpit.ui.components.Ic
import dev.kuntal.cockpit.ui.components.LabelIcon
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
import dev.kuntal.cockpit.ui.components.smoothed
import dev.kuntal.cockpit.ui.theme.CockpitFonts
import dev.kuntal.cockpit.ui.theme.filling
import dev.kuntal.cockpit.ui.theme.PictureSlot
import dev.kuntal.cockpit.ui.theme.ownPicture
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
    val own = ownPicture(PictureSlot.Drive)
    val (needle, stopSweep) = rememberSweep(rpm, st.tachMaxRpm.toFloat()) { s.value.link == Link.Simulated || (s.value.sample?.speedKmh ?: 0.0) < 1.0 }
    Box(Modifier.fillMaxSize().pointerInput(Unit) {
        awaitEachGesture { awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial); stopSweep() }     // any touch ends it
    }) {
        StaticLayer {
            // the driver's picture, so faint that every figure on it keeps its contrast
            own?.let { androidx.compose.foundation.Canvas(Modifier.at(0, 0).size(1168.dp, 800.dp)) { filling(it, OWN_ALPHA) } }
            Txt("Shift ${Fmt.grouped(st.shiftRpm)}", 21, 25, p.dim, Modifier.at(1020, 68).width(100.dp), align = TextAlign.End)
            TachFace(Modifier.at(24, 96).size(600.dp), maxRpm = st.tachMaxRpm.toFloat(), redRpm = st.redlineRpm.toFloat())
            Txt(Units.label(u), 26, 30, p.dim, Modifier.at(24, 462).width(600.dp), cond, FontWeight.Medium, TextAlign.Center)
            Rule(676, 352, 444); Rule(676, 518, 444); Rule(48, 696, 1072)      // hairlines, no cards: the readings lie on the background
            IconLabel(676, 121, Ic.Turbo, "Boost")
            BoostScale(pu)
            TileFrame(652, 374, Ic.Thermo, "Coolant")
            TileFrame(904, 374, Ic.Fan, "Intake air")
            TileFrame(652, 536, Ic.Gauge, "Throttle")
            TileFrame(904, 536, Ic.Fuel, "Fuel")
            Txt("Trip A", 21, 25, p.dim, Modifier.at(48, 704))
            Txt("Average", 21, 25, p.dim, Modifier.at(270, 704))
            Txt("Top speed", 21, 25, p.dim, Modifier.at(494, 704))
            Txt("0\u2013100 km/h best", 21, 25, p.dim, Modifier.at(719, 704))
            Txt("Engine load", 21, 25, p.dim, Modifier.at(943, 704))
        }

        Layer {
            // shift-light bar (48 segments)
            val shiftLit = remember { derivedStateOf { Fmt.lit(((rpm.value - (st.shiftRpm - 2000)) / 2000f).toDouble().coerceIn(0.0, 1.0), 48) } }
            // the shift bar turns to the warning colour at the redline (it flips once, so this recomposes once)
            val pastRed by remember { derivedStateOf { rpm.value >= st.redlineRpm } }
            SegBar(48, 6.dp, Modifier.at(48, 78).width(960.dp), litCount = { shiftLit.value }, litColor = if (pastRed) p.warn else p.cyan)
            TachArc(rpm, Modifier.at(24, 96).size(600.dp), maxRpm = st.tachMaxRpm.toFloat(), redRpm = st.redlineRpm.toFloat(), numerals = true, needle = needle)
        }

        Layer {
            val segs = remember { derivedStateOf { BoostBar.segments(boostBar.value.toDouble()) } }       // one evaluation per read, equal segments = no redraw
            SegBar(
                BoostBar.N, 16.dp, Modifier.at(676, 282).width(444.dp),
                litFrom = { segs.value.litFrom }, litCount = { segs.value.litCount },
                vacuumFrom = { segs.value.vacFrom }, vacuumCount = { segs.value.vacCount },
            )
        }

        Layer {
            SpeedNumerals(s, u)
            BaselineRow(324, 594, gap = 10, center = true) {
                Txt("Gear", 24, 28, p.dim)
                // "est." qualifies a gear; with no gear (stopped, clutch in) it reads just "Gear –"
                LiveTxt({ Fmt.gear(s.value.gear) }, 48, 48, p.text, family = cond, weight = FontWeight.Medium)
                val known by remember { derivedStateOf { s.value.gear != null } }
                if (known) Txt("est.", 21, 25, p.dim)
            }
            BaselineRow(1120, 140, gap = 6, alignEnd = true) {
                Txt("Peak", 22, 26, p.dim)
                LiveTxt({ s.value.trip.peakBoostKpa?.let { Fmt.boost(it, pu) } ?: Fmt.DASH }, 24, 28, p.text, family = cond)
                Txt(Units.label(pu), 22, 26, p.dim, family = cond)
            }
            BoostValue(s, pu)

            // four vitals
            TileLive(652, 374, Units.label(tu), { Fmt.temp(s.value.sample?.coolantC, tu) }, hot = { coolantHot(s.value) }) {
                Fmt.lit(Fmt.fraction(s.value.sample?.coolantC, 40.0, 120.0), 20)
            }
            TileLive(904, 374, Units.label(tu), { Fmt.temp(s.value.sample?.intakeC, tu) }) { Fmt.lit(Fmt.fraction(s.value.sample?.intakeC, 0.0, 110.0), 20) }
            TileLive(652, 536, "%", { Fmt.whole(s.value.sample?.throttlePct) }) { Fmt.lit(Fmt.fraction(s.value.sample?.throttlePct, 0.0, 100.0), 20) }
            TileLive(904, 536, "%", { Fmt.whole(s.value.sample?.fuelPct) }) { Fmt.lit(Fmt.fraction(s.value.sample?.fuelPct, 0.0, 100.0), 20) }

            // trip strip
            TripValue(48, if (u == SpeedUnit.KMH) "km" else "mi", { Fmt.distance(s.value.trip.distanceKm, u) })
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
        676, 262,
        value = {
            LiveTxt(
                { s.value.sample?.boostKpa?.let { Fmt.boost(it, pu) } ?: Fmt.DASH }, if (noBoost) 56 else 120, if (noBoost) 56 else 120,
                if (noBoost) p.dim else p.text, family = cond, weight = FontWeight.Medium, letterSpacing = 0.sp, tnum = true,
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
    // three-digit size from 100 up and back only under 95, so 99/100/99 at a steady speed does not jump between sizes (night review L5)
    val held = remember(u) { BooleanArray(1) }
    held[0] = threeDigits(text.toIntOrNull(), held[0])
    val size = when { none -> 96; held[0] -> threeSize(); else -> 236 }
    Txt(
        text, size, size, if (none) p.dim else p.text, Modifier.width(600.dp).baselineAt(24, 446),
        CockpitFonts.Condensed, FontWeight.Medium, TextAlign.Center, letterSpacing = 0.sp, tnum = true,
    )
}

/**
 * The needle, sweeping once to full scale and back as Drive first opens in this process (night review L19), if [still] says the car
 * stands still or the drive is simulated; then [rpm]. Reduced motion and screenshots skip it. The second value ends the sweep.
 */
@Composable
private fun rememberSweep(rpm: State<Float>, top: Float, still: () -> Boolean): Pair<State<Float>, () -> Unit> {
    val reduced = LocalSettings.current.motion == MotionMode.Reduced
    val going = remember { mutableStateOf(false) }
    val up = remember { mutableFloatStateOf(0f) }
    val stillNow by rememberUpdatedState(still)
    LaunchedEffect(Unit) {
        if (!NeedleSweep.claim(!reduced && !DebugHooks.snapshot && stillNow())) return@LaunchedEffect
        going.value = true
        val t0 = withFrameNanos { it }
        while (going.value) {
            val ms = (withFrameNanos { it } - t0) / 1_000_000
            up.floatValue = NeedleSweep.at(ms)
            if (ms >= NeedleSweep.TOTAL_MS) going.value = false
        }
    }
    val needle = remember { derivedStateOf { if (going.value) maxOf(rpm.value, up.floatValue * top) else rpm.value } }
    return needle to { going.value = false }
}

/** Whether the speed [v] is set at the three-digit size, given whether it [was]: 100 and up yes, under 95 no, between as before. */
internal fun threeDigits(v: Int?, was: Boolean): Boolean = when {
    v == null -> false
    v >= THREE_FROM -> true
    v < BIG_UNDER -> false
    else -> was
}

/**
 * The three-digit speed's size: 176, or less in a world font whose widest digit would carry "188" into the dial's 1 and 6
 * (every digit now has one cell, as wide as its widest of 2 to 9).
 */
@Composable
private fun threeSize(): Int {
    val style = TextStyle(fontFamily = displayFont(THREE_SP), fontWeight = FontWeight.Medium, fontSize = THREE_SP.sp)
    val m = rememberTextMeasurer()
    val d = LocalDensity.current
    return remember(style, d) {
        val cell = Tabular.cell(Tabular.widths(style, m, d)) / d.density                    // design px at 176
        if (cell * 3 <= THREE_FIT) THREE_SP else (THREE_SP * THREE_FIT / (cell * 3)).toInt()
    }
}

private const val THREE_FROM = 100
private const val BIG_UNDER = 95
private const val THREE_SP = 176
private const val THREE_FIT = 350f                // "188" in M PLUS and Young Serif is 343 wide and clears the dial

/** Dim label with its 22 px line icon in front (8 px gap), as every card label in the design. */
@Composable
private fun IconLabel(x: Int, y: Int, ic: Ic, text: String) {
    val p = LocalPalette.current
    Row(Modifier.at(x, y), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        LabelIcon(ic, 24, p.dim)
        Txt(text, 22, 26, p.dim)
    }
}

@Composable
private fun BoostScale(pu: PressureUnit) {
    val p = LocalPalette.current
    val w = 444; val x0 = 676
    fun cx(bar: Double) = x0 + ((bar - BoostBar.MIN_BAR) / (BoostBar.MAX_BAR - BoostBar.MIN_BAR) * w).toInt()
    fun tick(bar: Double) = Fmt.boostTick(bar * 100.0, pu)            // labels follow the chosen pressure unit, positions stay on the bar scale
    Txt(tick(-1.0), 20, 24, p.dim, Modifier.at(x0, 306))
    Txt(tick(0.0), 20, 24, p.dim, Modifier.at(cx(0.0) - 5, 306))
    for (b in listOf(0.5, 1.0)) Txt(tick(b), 20, 24, p.dim, Modifier.at(cx(b) - 16, 306))
    Txt(tick(1.5), 20, 24, p.dim, Modifier.width(60.dp).at(x0 + w - 60, 306), align = TextAlign.End)
}

@Composable
private fun TileFrame(x: Int, y: Int, ic: Ic, label: String) {
    IconLabel(x + 24, y + 6, ic, label)
}

@Composable
private fun TileLive(x: Int, y: Int, unit: String, value: () -> String, hot: () -> Boolean = { false }, lit: () -> Int) {
    val p = LocalPalette.current
    val warn by androidx.compose.runtime.remember { androidx.compose.runtime.derivedStateOf(hot) }   // stays amber after the alert is acknowledged
    ValueUnit(
        x + 24, y + 98,
        value = { LiveTxt(value, 64, 64, if (warn) p.warn else p.text, family = CockpitFonts.Condensed, weight = FontWeight.Medium, tnum = true) },
        unit = { Txt(unit, 23, 28, p.dim, family = CockpitFonts.Condensed) },
    )
    SegBar(20, 8.dp, Modifier.at(x + 24, y + 116).width(192.dp), litCount = lit, litColor = if (warn) p.warn else p.cyan)     // a hot coolant bar too
}

@Composable
private fun TripValue(x: Int, unit: String, value: () -> String, accent: Boolean = false) {
    val p = LocalPalette.current
    ValueUnit(
        x, 765,
        value = { LiveTxt(value, 40, 40, if (accent) p.cyan else p.text, family = CockpitFonts.Condensed, weight = FontWeight.Medium, tnum = true) },
        unit = { Txt(unit, 23, 28, p.dim, family = CockpitFonts.Condensed) },
    )
}

private const val OWN_ALPHA = .18f          // over a white photo the dim labels still keep 4.5:1
