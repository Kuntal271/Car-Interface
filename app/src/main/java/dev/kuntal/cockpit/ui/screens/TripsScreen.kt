package dev.kuntal.cockpit.ui.screens

import androidx.compose.runtime.setValue
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.kuntal.cockpit.ui.theme.Drawing
import dev.kuntal.cockpit.ui.theme.Radius
import dev.kuntal.cockpit.data.TwoTapDelete
import dev.kuntal.cockpit.data.CockpitData
import dev.kuntal.cockpit.data.DriveScore
import dev.kuntal.cockpit.data.Fmt
import dev.kuntal.cockpit.data.FuelFill
import dev.kuntal.cockpit.data.WallClock
import dev.kuntal.cockpit.data.FuelStats
import dev.kuntal.cockpit.data.PressureUnit
import dev.kuntal.cockpit.data.SpeedUnit
import dev.kuntal.cockpit.data.TripEventKind
import dev.kuntal.cockpit.data.TripFmt
import dev.kuntal.cockpit.ui.components.Para
import dev.kuntal.cockpit.ui.components.BaselineRow
import dev.kuntal.cockpit.data.TripTotals
import dev.kuntal.cockpit.data.TripRecord
import dev.kuntal.cockpit.data.TripResets
import dev.kuntal.cockpit.data.StoreChanges
import androidx.compose.runtime.collectAsState
import dev.kuntal.cockpit.data.Units
import dev.kuntal.cockpit.data.VehicleUiState
import dev.kuntal.cockpit.ui.components.DemoMark
import dev.kuntal.cockpit.ui.components.Ic
import dev.kuntal.cockpit.ui.components.Icon
import dev.kuntal.cockpit.ui.components.LiveTxt
import dev.kuntal.cockpit.ui.components.PillBtn
import dev.kuntal.cockpit.ui.components.StaticLayer
import dev.kuntal.cockpit.ui.components.TabPills
import dev.kuntal.cockpit.ui.components.Txt
import dev.kuntal.cockpit.ui.components.TxtR
import dev.kuntal.cockpit.ui.components.ValueUnit
import dev.kuntal.cockpit.ui.components.WaitingCard
import dev.kuntal.cockpit.ui.components.at
import dev.kuntal.cockpit.ui.components.card
import dev.kuntal.cockpit.ui.components.key
import dev.kuntal.cockpit.ui.components.tap
import dev.kuntal.cockpit.ui.theme.CockpitFonts
import dev.kuntal.cockpit.ui.theme.LocalPalette
import dev.kuntal.cockpit.ui.theme.LocalSettings
import dev.kuntal.cockpit.voice.core.DriveHabit
import java.time.ZoneId

private const val LIST_TOP = 298            // the list card starts at 286
private const val TABS_H = 58
private const val STRIP_H = 78
private const val LIST_BOTTOM = 770

/** The listed trips under the tabs, or what an empty period means. Tapping one selects it ([onPick] with its index). */
@Composable
private fun TripList(
    shown: List<TripRecord>, cur: TripRecord?, listY: Int, filter: TripFilter, none: Boolean, nowMs: Long, zone: ZoneId,
    gps: dev.kuntal.cockpit.data.GpsWait, onPick: (Int) -> Unit,
) {
    val p = LocalPalette.current
    val st = LocalSettings.current
    val u = st.speedUnit
    val cond = CockpitFonts.Condensed
    if (shown.isEmpty()) {
        // an empty period says so, and where the earlier drives are; with no drive at all, how they get recorded
        EmptyList(
            listY, if (none) "No trips yet" else if (filter == TripFilter.Week) NONE_THIS_WEEK else "No drives in 30 days",
            if (none) (if (st.carData) NEEDS_ADAPTER else needsGps(gps)) else "Tap All for your earlier drives.",
        )
        return
    }
    LazyColumn(Modifier.at(32, listY).size(454.dp, (LIST_BOTTOM - listY).dp)) {
        itemsIndexed(shown, key = { _, t -> t.id }) { i, t ->
            val on = t === cur
            Box(
                Modifier.size(454.dp, 80.dp).tap { onPick(i) }
                    .then(if (on) Modifier.background(p.s3, androidx.compose.foundation.shape.RoundedCornerShape(Radius.Card.dp)) else Modifier),
            ) {
                val fg = p.text; val sub = if (on) p.text else p.dim
                if (on) Box(Modifier.at(0, 12).size(5.dp, 56.dp).background(p.accent))
                // "Home to Work" when its ends were seen near saved places (data/TripPlaces.kt), with its day and time under it
                val name = t.ends?.label()
                val emblem = drivenIn(t)?.skin?.art?.emblem
                emblem?.let { Drawing(it, Modifier.at(12, 20).size(40.dp)) }           // the look it was driven in (night C48)
                val x = if (emblem == null) 14 else 62
                Txt(name ?: TripFmt.title(t.startMs, nowMs, zone, st.clock), 22, 26, fg, Modifier.at(x, 15), weight = FontWeight.SemiBold, maxLines = 1)
                Txt(if (name != null) TripFmt.title(t.startMs, nowMs, zone, st.clock) + " \u00B7 " + TripFmt.duration(t.durationSec) else TripFmt.sub(t, u),
                    18, 22, sub, Modifier.at(x, 41), weight = FontWeight.Normal, maxLines = 1)
                TxtR(Fmt.distance(t.distanceKm, u), 34, 41, fg, 391, 19, 92, cond, FontWeight.SemiBold, tnum = true)
                Txt(if (u == SpeedUnit.KMH) "km" else "mi", 23, 28, sub, Modifier.at(398, 25), family = cond)
            }
        }
    }
}

/** What the listed period adds up to: distance, drives and time on the first line; the average score and the fuel spend under it. */
@Composable
private fun TotalsStrip(t: TripTotals, u: SpeedUnit) {
    val p = LocalPalette.current
    val y = LIST_TOP + TABS_H
    val time = TripFmt.duration(t.seconds.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
    val second = listOfNotNull(
        t.score?.let { "Score $it on average" }, t.rupees?.let { "${rupees(it)} of fuel" }, if (t.demo) "demo" else null,
    ).joinToString("  \u00B7  ").ifEmpty { "No drive score and no priced fill-up yet" }
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.at(40, y).size(438.dp, (STRIP_H - 10).dp).background(p.chip, androidx.compose.foundation.shape.RoundedCornerShape(Radius.Card.dp)))
        BaselineRow(56, y + 32, gap = 6) {
            Txt(Fmt.distance(t.km, u), 28, 30, p.text, family = CockpitFonts.Condensed, weight = FontWeight.Bold, tnum = true)
            Txt(if (u == SpeedUnit.KMH) "km" else "mi", 19, 23, p.dim, family = CockpitFonts.Condensed)
            Txt("\u00B7  ${t.drives} ${if (t.drives == 1) "drive" else "drives"}  \u00B7  $time", 19, 23, p.text)
        }
        Txt(second, 18, 22, p.dim, Modifier.at(56, y + 40).width(410.dp))
    }
}

/** The list card's empty state, under the tabs (a WaitingCard would draw a second card over the list's own). */
@Composable
private fun EmptyList(top: Int, title: String, body: String) {
    val p = LocalPalette.current
    Box(Modifier.at(24, top).size(470.dp, (LIST_BOTTOM - top).dp), contentAlignment = Alignment.Center) {
        androidx.compose.foundation.layout.Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Ic.Route, 48, p.sky)
            androidx.compose.foundation.layout.Spacer(Modifier.size(14.dp))
            Txt(title, 34, 38, p.text, family = CockpitFonts.Condensed, weight = FontWeight.SemiBold)
            androidx.compose.foundation.layout.Spacer(Modifier.size(8.dp))
            Para(body, 19, 25, p.dim, 380, align = TextAlign.Center)
        }
    }
}

private const val NEEDS_ADAPTER = "Trips are recorded while the app is connected to the car's OBD adapter and the car moves."
/** Lite's empty history: how drives get recorded, or what stops it now (the same words Home's speed card acts on). */
internal fun needsGps(gps: dev.kuntal.cockpit.data.GpsWait): String = when (gps) {
    dev.kuntal.cockpit.data.GpsWait.NotAllowed -> "Drives are recorded by the GPS, and location is not allowed yet. Allow it on Home."
    dev.kuntal.cockpit.data.GpsWait.Approximate -> "Drives need precise location; only approximate is allowed. Allow precise on Home."
    dev.kuntal.cockpit.data.GpsWait.SwitchedOff -> "Drives are recorded by the GPS, and location is switched off. Switch it on from Home."
    dev.kuntal.cockpit.data.GpsWait.Searching -> NEEDS_GPS
}
private const val NEEDS_GPS = "Drives are recorded by the GPS. Open Cockpit when you set off: it goes on behind Maps and your music."
private const val NONE_THIS_WEEK = "No drives this week"

/** The list's periods: everything, the last 7 days, the last 30 days (each period adds up what it lists, see [TotalsStrip]). */
private enum class TripFilter(val label: String, val days: Long) { All("All", 0), Week("Week", TripFmt.WEEK_DAYS), Month("Month", TripFmt.MONTH_DAYS) }

/**
 * Trips: Trip A / B counters, the history (real recorded trips, plus demo ones while Demo data is on) and the selected trip's
 * detail with a speed and boost chart. Fuel figures are estimates (no fuel-rate PID). Layout is the measured design.
 */
@Composable
fun TripsScreen(
    state: State<VehicleUiState>, data: CockpitData, nowMs: Long, zone: ZoneId,
    onExport: (List<TripRecord>) -> String, onNotice: (String) -> Unit,
    /** Today, for the fuel figures ([nowMs] is when the app started): "since the last fill", "this month". */
    clock: () -> Long = System::currentTimeMillis,
    /** The Canbox's odometer, when it reads one: where the fuel form's starts. */
    odoKm: () -> Int? = { null },
    /** Lite: what stands in the way of the GPS, so an empty list does not promise recording it cannot do (night C43). */
    gps: dev.kuntal.cockpit.data.GpsWait = dev.kuntal.cockpit.data.GpsWait.Searching,
) {
    val p = LocalPalette.current
    val st = LocalSettings.current
    val cond = CockpitFonts.Condensed
    val u = st.speedUnit; val pu = st.pressureUnit
    var version by remember { mutableIntStateOf(0) }
    var filter by rememberSaveable { mutableStateOf(TripFilter.All) }
    // the trip shown, by its id: by its place in the list, a drive the recorder saved meanwhile put another trip in its place, and Export
    // took that one. Null: the first listed
    var selId by rememberSaveable { mutableStateOf<Long?>(null) }
    // the trip the first tap on Delete armed: Confirm deletes that one, never a trip saved in between (TwoTapDelete)
    var armedId by remember { mutableStateOf<Long?>(null) }
    var fuelView by rememberSaveable { mutableStateOf(false) }
    var fuelVersion by remember { mutableIntStateOf(0) }
    // StoreChanges: a trip the recorder saved, or a fill-up Meg logged, while this screen is open shows at once
    val stored by StoreChanges.changes.collectAsState()
    val all = remember(data, version, stored) { data.trips.all() }
    val fills = remember(data, fuelVersion, stored) { data.fuel.all() }
    val fuel = remember(fills, all) { FuelStats.of(fills, all, clock(), zone) }
    val shown = remember(all, filter) { if (filter == TripFilter.All) all else all.filter { TripFmt.within(it.startMs, nowMs, zone, filter.days) } }
    val totals = remember(shown, fills, filter) { if (filter == TripFilter.All) null else TripTotals.of(shown, fills, clock(), zone, filter.days) }
    val cur = shown.firstOrNull { it.id == selId } ?: shown.firstOrNull()
    LaunchedEffect(cur?.id, selId) { selId = cur?.id }               // the first one, once shown, stays too

    Box(Modifier.fillMaxSize()) {
        StaticLayer {
            Txt("Trips", 34, 34, p.text, Modifier.at(24, 85), cond, FontWeight.SemiBold)
            Box(Modifier.at(24, 136).size(229.dp, 138.dp).card())
            Box(Modifier.at(265, 136).size(229.dp, 138.dp).card())
            Txt("Trip A", 19, 21, p.dim, Modifier.at(48, 156))
            Txt("Trip B", 19, 21, p.dim, Modifier.at(289, 156))
            Icon(Ic.Fuel, 20, p.cyan, Modifier.at(380, 156))
            Box(Modifier.at(24, 286).size(470.dp, 490.dp).card())
            Box(Modifier.at(518, 80).size(626.dp, 265.dp).card())
            Box(Modifier.at(518, 357).size(626.dp, 193.dp).card())
            Box(Modifier.at(518, 562).size(626.dp, 138.dp).card())
        }
        // The period tabs head the list they filter (three no longer fit beside the title). They disarm Delete too: the tab shows
        // another trip, and an armed Delete deleted that one with a single tap (monkey).
        TabPills(40, LIST_TOP, TripFilter.entries, filter, { it.label }, h = 44) { filter = it; selId = null; armedId = null }
        totals?.let { TotalsStrip(it, u) }
        val listY = if (totals != null) LIST_TOP + TABS_H + STRIP_H else LIST_TOP + TABS_H
        if (data.demo) DemoMark(130, 86)

        // Trip A (real: the OBD trip counters) and Trip B (the recorded trips since the last fill-up in the fuel log)
        TripA(state, u, onNotice)
        SinceFillUp(fuel.kmSinceLast, u, fuelView) { fuelView = !fuelView; armedId = null }

        TripList(shown, cur, listY, filter, all.isEmpty(), nowMs, zone, gps) { i -> selId = shown.getOrNull(i)?.id; armedId = null; fuelView = false }

        if (fuelView) {
            FuelPanel(fills, fuel, nowMs, zone, data.demo, startOdoKm = odoKm().takeIf { !data.demo }, onSave = { l, rs, odo ->
                val now = System.currentTimeMillis()
                if (WallClock.plausible(now)) {
                    data.fuel.add(FuelFill(now, now, l, rs.takeIf { it > 0 }, odo))
                    fuelVersion++
                    onNotice(loggedNotice(l, rs))
                    true
                } else false.also { onNotice("The unit's clock isn't set yet, so the fill-up can't be dated.") }
            }, onDeleteLatest = { id -> data.fuel.delete(id); fuelVersion++; onNotice("Fill-up removed") })
        } else if (cur != null) Detail(cur, nowMs, zone, u, st.pressureUnit, armedId == cur.id, onExport = {
            onNotice(onExport(listOf(cur)))
        }, onDelete = {
            val tap = TwoTapDelete.tap(armedId, cur.id)
            armedId = tap.armed
            if (tap.delete == null) onNotice("Tap Delete again to remove this trip")
            else { data.trips.delete(tap.delete); selId = null; version++ }
        }, onExportAll = { onNotice(onExport(shown)) }.takeIf { shown.size > 1 }, allLabel = "${filter.label} ${shown.size}")
        else {
            // the full height of the column, as the trip card it stands in for; it says what will be here, not "nothing"
            NoDetail(never = all.isEmpty(), month = filter == TripFilter.Month)
        }
    }
}

@Composable
private fun NoDetail(never: Boolean, month: Boolean) = WaitingCard(
    518, 80, 626, 696, Ic.Gauge, if (never) "Your first drive" else if (month) "No drives in 30 days" else NONE_THIS_WEEK,
    "Its distance, time, speeds and drive score show here when it ends.",
)

/** Trip A: the OBD trip counters, and its Reset (two taps, as Delete: one stray tap at a light wiped the trip with no way back). */
@Composable
private fun TripA(state: State<VehicleUiState>, u: SpeedUnit, onNotice: (String) -> Unit) {
    val p = LocalPalette.current
    val cond = CockpitFonts.Condensed
    var armed by remember { mutableStateOf(false) }
    LaunchedEffect(armed) { if (armed) { kotlinx.coroutines.delay(RESET_CONFIRM_MS); armed = false } }
    Box {
        Box(Modifier.at(150, 136).size(103.dp, 76.dp).tap {
            if (armed) { TripResets.a.set(true); armed = false; onNotice("Trip A reset") }
            else { armed = true; onNotice("Tap Reset again to zero Trip A") }
        })
        Txt(if (armed) "Confirm" else "Reset", 19, 21, if (armed) p.warn else p.cyan, Modifier.at(149, 156).width(80.dp), align = TextAlign.End)
        ValueUnit(
            48, 223,
            value = { LiveTxt({ Fmt.distance(state.value.trip.distanceKm, u) }, 38, 34, p.text, family = cond, weight = FontWeight.Bold, tnum = true) },
            unit = { Txt(Fmt.distUnit(u), 23, 28, p.dim, family = cond) },
        )
        // not "since ignition": Trip A runs until Reset, across ignition cycles the app outlives
        LiveTxt(
            { TripFmt.duration(state.value.trip.elapsedSec.coerceIn(0, Int.MAX_VALUE.toLong()).toInt()) + " of driving" }, 20, 24, p.dim,
            Modifier.at(48, 230).width(181.dp), cond,
        )
    }
}

/** Trip B: the recorded trips since the last fill-up in the fuel log; its link opens the log on the right. */
@Composable
private fun SinceFillUp(km: Double?, u: SpeedUnit, fuelView: Boolean, onToggle: () -> Unit) {
    val p = LocalPalette.current
    val cond = CockpitFonts.Condensed
    Box {
        Box(Modifier.at(370, 136).size(124.dp, 76.dp).tap(onToggle))      // 76 px to hit, like every link
        Txt(if (fuelView) "Trips" else "Fuel log", 19, 21, p.cyan, Modifier.at(406, 156))
        if (km != null) {
            ValueUnit(
                289, 223,
                value = { Txt(Fmt.distance(km, u), 38, 34, p.text, family = cond, weight = FontWeight.Bold, tnum = true) },
                unit = { Txt(if (u == SpeedUnit.KMH) "km" else "mi", 23, 28, p.dim, family = cond) },
            )
            Txt("since last fill-up", 20, 24, p.dim, Modifier.at(289, 230), cond)
        } else {
            Txt(Fmt.DASH, 38, 34, p.dim, Modifier.at(289, 190), cond, FontWeight.Bold)
            Txt("No fill-ups logged yet", 20, 24, p.dim, Modifier.at(289, 230), cond)
        }
    }
}

@Composable
private fun Detail(
    t: TripRecord, nowMs: Long, zone: ZoneId, u: SpeedUnit, pu: dev.kuntal.cockpit.data.PressureUnit, armed: Boolean,
    onExport: () -> Unit, onDelete: () -> Unit,
    /** Every trip listed (night C35, C36), named after the list ("Month 12"); null with one trip listed. */
    onExportAll: (() -> Unit)?, allLabel: String,
) {
    val p = LocalPalette.current
    val cond = CockpitFonts.Condensed
    var postcard by rememberSaveable { mutableStateOf(false) }
    val turn = { postcard = !postcard }
    val all = onExportAll?.let { allLabel to it }
    if (postcard) { TripPostcard(t, nowMs, zone, Modifier.at(518, 80)); Buttons(armed, "Figures", turn, onExport, onDelete, all); return }
    // header
    val cf = LocalSettings.current.clock
    val heading = (t.ends?.label() ?: TripFmt.title(t.startMs, nowMs, zone, cf).substringBefore(" \u00B7")) + " \u00B7 " +
        TripFmt.range(t.startMs, t.endMs, zone, cf)
    Txt(heading, 26, 29, p.text, Modifier.at(542, 101), cond, FontWeight.SemiBold)
    val score = remember(t) { DriveScore.of(t) }
    var scoreView by rememberSaveable { mutableStateOf(true) }
    if (score == null) {
        Row(
            Modifier.at(924, 100).height(32.dp).width(196.dp).key(border = p.hair),
            horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
        ) {
            val hop = t.habits != null && !DriveScore.scored(t)
            Txt(if (t.demo) "Demo trip" else if (hop) "Too short to score" else "Recorded by Cockpit", 18, 22, p.dim, weight = FontWeight.SemiBold)
        }
    } else ScorePill(score, scoreView) { scoreView = !scoreView }
    val unitDist = if (u == SpeedUnit.KMH) "km" else "mi"
    Txt("Distance", 19, 21, p.dim, Modifier.at(560, 144)); Txt("Average", 19, 21, p.dim, Modifier.at(781, 144)); Txt("Top", 19, 21, p.dim, Modifier.at(960, 144))
    ValueUnit(560, 235, value = { Txt(Fmt.distance(t.distanceKm, u), 72, 65, p.text, family = cond, weight = FontWeight.Bold, tnum = true) }, unit = { Txt(unitDist, 23, 28, p.dim, family = cond) })
    ValueUnit(781, 235, value = { Txt(Fmt.speed(t.avgKmh, u), 40, 36, p.text, family = cond, weight = FontWeight.Bold, tnum = true) }, unit = { Txt(Units.label(u), 23, 28, p.dim, family = cond) })
    ValueUnit(960, 235, value = { Txt(Fmt.speed(t.topKmh, u), 40, 36, p.text, family = cond, weight = FontWeight.Bold, tnum = true) }, unit = { Txt(Units.label(u), 23, 28, p.dim, family = cond) })
    Box(Modifier.at(542, 252).size(578.dp, 1.dp).background(p.hairSoft))
    if (LocalSettings.current.carData) BoostAndFuel(t, pu) else TimeRow(t, zone)

    Txt(if (LocalSettings.current.carData) "Speed & boost" else "Speed", 19, 21, p.dim, Modifier.at(542, 370))
    Chart(t, u, zone)

    if (score != null && scoreView) { ScoreCard(score, u); Buttons(armed, POSTCARD, turn, onExport, onDelete, all); return }
    // events
    val icons = mapOf(TripEventKind.PeakBoost to Ic.Turbo, TripEventKind.TopSpeed to Ic.Gauge, TripEventKind.LongestStop to Ic.Clock)
    t.events.take(3).forEachIndexed { i, e ->
        val cy = 588.7f + 42.3f * i
        Icon(icons.getValue(e.kind), 24, p.cyan, Modifier.at(542, (cy - 12).toInt()))
        Txt(TripFmt.eventText(t, e, { Fmt.boost(it * 100.0, pu) + " " + Units.label(pu) }, { Fmt.speed(it, u) + " " + Units.label(u) }), 21, 25, p.text, Modifier.at(584, (cy - 12.5f).toInt()))
        TxtR(TripFmt.clockAt(t, e.atSec, zone, LocalSettings.current.clock), 28, 34, p.text, 1120, (cy - 17).toInt(), 80, cond, FontWeight.Bold, tnum = true)
    }
    Buttons(armed, POSTCARD, turn, onExport, onDelete, all)
}

/** What the adapter adds to a trip: the highest boost and the estimated fuel. */
@Composable
private fun BoostAndFuel(t: TripRecord, pu: PressureUnit) = Box {
    val p = LocalPalette.current
    val cond = CockpitFonts.Condensed
    Txt("Max boost", 19, 21, p.dim, Modifier.at(560, 265)); Txt("Fuel \u00B7 est.", 19, 21, p.dim, Modifier.at(781, 265)); Txt("Avg \u00B7 est.", 19, 21, p.dim, Modifier.at(960, 265))
    ValueUnit(560, 328, value = { Txt(t.maxBoostBar?.let { Fmt.boost(it * 100.0, pu) } ?: Fmt.DASH, 40, 36, p.cyan, family = cond, weight = FontWeight.Bold, tnum = true) }, unit = { Txt(Units.label(pu), 23, 28, p.dim, family = cond) })
    ValueUnit(781, 328, value = { Txt(t.fuelL?.let { Fmt.dec(it, 1) } ?: Fmt.DASH, 40, 36, p.text, family = cond, weight = FontWeight.Bold, tnum = true) }, unit = { Txt("L", 23, 28, p.dim, family = cond) })
    ValueUnit(
        960, 328,
        value = { Txt(t.avgLPer100?.let { Fmt.dec(it, 1) } ?: Fmt.DASH, 40, 36, p.text, family = cond, weight = FontWeight.Bold, tnum = true) },
        unit = { Txt("L/100 km", 23, 28, p.dim, family = cond) },
    )
}

/** The same row without car data (Cockpit Lite): how long the drive took, and when. */
@Composable
private fun TimeRow(t: TripRecord, zone: ZoneId) = Box {
    val p = LocalPalette.current
    val cond = CockpitFonts.Condensed
    val cells = listOf(
        Triple(560, "Driving time", TripFmt.duration(t.durationSec)),
        Triple(781, "Started", TripFmt.clockAt(t, 0, zone, LocalSettings.current.clock)),
        Triple(960, "Arrived", TripFmt.clockAt(t, t.durationSec, zone, LocalSettings.current.clock)),
    )
    for ((x, label, value) in cells) {
        Txt(label, 19, 21, p.dim, Modifier.at(x, 265))
        Txt(value, 40, 36, p.text, Modifier.at(x, 295), cond, FontWeight.Bold, tnum = true)
    }
}

private const val POSTCARD = "Postcard"
private const val EXPORT = "Export CSV"

/** The other side of the card ([turnTo]), Export and the two-tap Delete under the detail. */
@Composable
private fun Buttons(armed: Boolean, turnTo: String, onTurn: () -> Unit, onExport: () -> Unit, onDelete: () -> Unit, all: Pair<String, () -> Unit>?) {
    val p = LocalPalette.current
    Box {
        val face = if (turnTo == POSTCARD) Ic.Picture else Ic.Gauge
        // this trip, and with more listed a second key for all of them: the wiring for it had no button (night C35, C36)
        if (all == null) {
            PillBtn(518, 712, 224, turnTo, onTurn, h = 64, ic = face)
            PillBtn(754, 712, 225, EXPORT, onExport, h = 64, ic = Ic.Export)
        } else {
            PillBtn(518, 712, 149, turnTo, onTurn, h = 64, ic = face, size = 19)
            PillBtn(675, 712, 158, EXPORT, onExport, h = 64, ic = Ic.Export, size = 19)
            PillBtn(841, 712, 142, all.first, all.second, h = 64, ic = Ic.Export, size = 19)
        }
        Row(
            Modifier.at(991, 712).size(153.dp, 64.dp)
                .key(fill = if (armed) p.warn else Color.Transparent, border = if (armed) Color.Transparent else p.hair).tap(onDelete),
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Ic.Trash, 24, if (armed) p.onWarn else p.text)
            Txt(if (armed) "Confirm" else "Delete", 21, 26, if (armed) p.onWarn else p.text, weight = FontWeight.SemiBold)
        }
    }
}

/** The trip's drive score in the header; a tap swaps the bottom card between the score's breakdown and the trip's events. */
@Composable
private fun ScorePill(score: DriveScore, on: Boolean, onTap: () -> Unit) {
    val p = LocalPalette.current
    Row(
        Modifier.at(924, 96).height(40.dp).width(196.dp).key(fill = if (on) p.text else p.chip).tap(onTap),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        Txt("Score ${score.total} \u00B7 ${score.grade}", 19, 23, if (on) p.bg else p.text, weight = FontWeight.SemiBold, maxLines = 1)
    }
}

/** Where the points went: one column per habit (points lost, then how much of it), and one tip for the costliest. */
@Composable
private fun ScoreCard(score: DriveScore, u: SpeedUnit) {
    val p = LocalPalette.current
    val cond = CockpitFonts.Condensed
    val cols = listOf(
        DriveHabit.Braking to "Braking", DriveHabit.Starts to "Pull-aways", DriveHabit.Idling to "Long stops",
        DriveHabit.Speed to "Over " + DriveScore.fastLabel(u),
    )
    Box {
        cols.forEachIndexed { i, (h, label) ->
            val x = 542 + 150 * i
            val l = score.loss(h)
            val lost = l.points > 0
            Txt(label, 18, 22, p.dim, Modifier.at(x, 572).width(140.dp), maxLines = 1)
            Row(Modifier.at(x, 592).width(140.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                // not measured (idling with no engine data): a dash, never a 0 it did not earn
                Txt(if (!l.measured) "\u2013" else if (lost) "\u2212${l.points}" else "0", 30, 34, if (lost) p.warn else p.text, family = cond,
                    weight = FontWeight.Bold, tnum = true)
                Txt(if (l.measured) amount(h, l.amount) else "not read", 18, 22, p.dim, maxLines = 1)
            }
        }
        // four rows in a 138 px card: the basis line sat on the card's edge at 16 sp; each row moved up a few px to fit it at 18
        Box(Modifier.at(542, 634).size(578.dp, 1.dp).background(p.hairSoft))
        Txt(score.tip(u), 20, 24, p.text, Modifier.at(542, 644).width(578.dp), maxLines = 1)
        Txt(score.basis, 18, 22, p.dim, Modifier.at(542, 671).width(578.dp), maxLines = 1)
    }
}

private fun amount(h: DriveHabit, n: Int): String = when (h) {
    DriveHabit.Braking -> if (n == 1) "1 stop" else "$n stops"
    DriveHabit.Starts -> if (n == 1) "1 start" else "$n starts"
    DriveHabit.Idling, DriveHabit.Speed -> "$n min"
}

private const val CX0 = 592f
private const val CW = 484f
private const val RESET_CONFIRM_MS = 5_000L
private const val AXIS_PX = 81.0                       // 0 to the top tick, design px

/**
 * The speed axis in the chosen unit: round ticks (90 / 60 / 30 mph, not "93 / 62 / 31"), and taller when the trip went faster than the
 * usual top (a 180 km/h stretch was drawn flat on the 150 line).
 */
internal fun speedAxisTop(topKmh: Double, u: SpeedUnit): Int {
    val top = Units.speed(topKmh.takeIf { it.isFinite() } ?: 0.0, u)
    val axes = if (u == SpeedUnit.MPH) MPH_AXES else KMH_AXES          // each divides by three into round ticks
    return axes.firstOrNull { it >= top } ?: axes.last()
}
private val KMH_AXES = listOf(150, 180, 210, 240, 300)
private val MPH_AXES = listOf(90, 120, 150, 180)
private fun spY(kmh: Double, axisKmh: Double) = (511.0 - kmh.coerceIn(0.0, axisKmh) / axisKmh * AXIS_PX).toFloat()
/** The speed area and line, and the dashed boost line, across the chart. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.traces(t: TripRecord, axisKmh: Double, speed: Color, boost: Color) {
    val d = 1.dp.toPx(); val n = t.points.size
    fun px(i: Int) = (CX0 + i.toFloat() / (n - 1) * CW) * d
    val area = Path().apply {
        moveTo(px(0), 511 * d); for (i in 0 until n) lineTo(px(i), spY(t.points[i].speedKmh, axisKmh) * d); lineTo(px(n - 1), 511 * d); close()
    }
    drawPath(area, speed.copy(alpha = .16f))
    val line = Path().apply { for (i in 0 until n) { val y = spY(t.points[i].speedKmh, axisKmh) * d; if (i == 0) moveTo(px(i), y) else lineTo(px(i), y) } }
    drawPath(line, speed, style = Stroke(2.5f * d))
    val bl = Path(); var started = false
    for (i in 0 until n) { val b = t.points[i].boostBar ?: continue; val y = bY(b) * d; if (!started) { bl.moveTo(px(i), y); started = true } else { bl.lineTo(px(i), y) } }
    if (started) drawPath(bl, boost, style = Stroke(2.5f * d, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6 * d, 5 * d))))
}

private fun bY(bar: Double) = (484.0 - bar.coerceIn(-1.0, 2.0) * 27.0).toFloat()

/** Which line is which: solid speed, dashed boost. */
@Composable
private fun Legend() = Box(Modifier.fillMaxSize()) {
    val p = LocalPalette.current
    Canvas(Modifier.fillMaxSize()) {
        val d = 1.dp.toPx()
        drawLine(p.cyan, Offset(916 * d, 380.5f * d), Offset(946 * d, 380.5f * d), 3 * d)
        drawLine(p.text, Offset(1032.7f * d, 380.5f * d), Offset(1060.7f * d, 380.5f * d), 3 * d, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6 * d, 5 * d)))
    }
    Txt("Speed", 19, 23, p.dim, Modifier.at(954, 369)); Txt("Boost", 19, 23, p.dim, Modifier.at(1069, 369))
}

@Composable
private fun Chart(trip: TripRecord, u: SpeedUnit, zone: ZoneId) {
    // the drive's own points: the parked minutes at the end squeezed it under the time axis (night C28)
    val t = remember(trip) { trip.copy(points = dev.kuntal.cockpit.data.TripPlaces.drivenPoints(trip)) }
    val p = LocalPalette.current
    val pu = LocalSettings.current.pressureUnit       // both axes in the units chosen in Settings, as their numbers are
    val axis = speedAxisTop(t.topKmh, u)
    val axisKmh = axis / Units.speed(1.0, u)
    val boost = LocalSettings.current.carData         // Cockpit Lite has the speed alone: no second axis, no second line
    Txt(Units.label(u), 18, 22, p.text, Modifier.at(542, 396)); if (boost) Txt(Units.label(pu), 18, 22, p.text, Modifier.at(1092, 396))
    listOf(axis, axis * 2 / 3, axis / 3, 0).forEachIndexed { i, v ->
        TxtR(v.toString(), 18, 22, p.text, 576, 418 + 27 * i, 40)
        // whole bars read as the design's "+2"; psi and kPa need their own figures
        val tick = if (pu == PressureUnit.BAR) listOf("+2", "+1", "0", "\u22121")[i] else Fmt.boostTick(listOf(200.0, 100.0, 0.0, -100.0)[i], pu)
        if (boost) Txt(tick, 18, 22, p.text, Modifier.at(1092, 418 + 27 * i))
    }
    if (boost) Legend()
    Canvas(Modifier.at(0, 0).fillMaxSize()) {
        val d = 1.dp.toPx()
        for (y in listOf(430f, 457f, 484f)) drawLine(p.dim.copy(alpha = .3f), Offset(582 * d, y * d), Offset(1086 * d, y * d), d)
        drawLine(p.dim.copy(alpha = .6f), Offset(582 * d, 511 * d), Offset(1086 * d, 511 * d), 1.5f * d)
        if (t.points.size >= 2) {
            traces(t, axisKmh, p.cyan, p.text)
            // x ticks every few minutes, labelled with the clock time
            val durMin = t.durationSec / 60.0
            val step = (Math.ceil(durMin / 4.0 / 6.0) * 6).coerceAtLeast(6.0)
            var m = 0.0
            while (m < durMin - step / 3) { val x = (CX0 + (m / durMin * CW).toFloat()) * d; drawLine(p.dim.copy(alpha = .6f), Offset(x, 511 * d), Offset(x, 517 * d), 1.5f * d); m += step }
            drawLine(p.dim.copy(alpha = .6f), Offset((CX0 + CW) * d, 511 * d), Offset((CX0 + CW) * d, 517 * d), 1.5f * d)
        }
    }
    val cf = LocalSettings.current.clock
    // an old trip kept as a record alone says so (night C9, C26)
    val charts = dev.kuntal.cockpit.data.TripCharts
    val noChart = if (charts.dropped(t)) "Chart kept for the last ${charts.KEPT} drives" else "Too short to chart"
    if (t.points.size < 2) Txt(noChart, 19, 23, p.dim, Modifier.at(CX0.toInt(), 455).width(CW.toInt().dp), align = TextAlign.Center)
    val durMin = t.durationSec / 60.0
    val step = (Math.ceil(durMin / 4.0 / 6.0) * 6).coerceAtLeast(6.0)
    var m = 0.0
    while (m < durMin - step / 3) {
        val x = CX0 + (m / durMin * CW).toFloat()
        Txt(TripFmt.clockAt(t, (m * 60).toInt(), zone, cf), 18, 22, p.text, Modifier.at((x - 25).toInt(), 517).width(50.dp), align = TextAlign.Center)
        m += step
    }
    Txt(TripFmt.clockAt(t, t.durationSec, zone, cf), 18, 22, p.text, Modifier.at((CX0 + CW - 25).toInt(), 517).width(50.dp), align = TextAlign.Center)
}
