package dev.kuntal.cockpit.ui.screens

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import dev.kuntal.cockpit.ui.theme.Radius
import dev.kuntal.cockpit.data.DiagNote
import androidx.compose.runtime.collectAsState
import dev.kuntal.cockpit.data.DiagSource
import dev.kuntal.cockpit.data.Dtc
import dev.kuntal.cockpit.data.OverlayRules
import dev.kuntal.cockpit.data.BatteryHold
import dev.kuntal.cockpit.data.DtcText
import dev.kuntal.cockpit.data.Fmt
import dev.kuntal.cockpit.data.Link
import dev.kuntal.cockpit.data.ServiceRow
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.data.StoreChanges
import dev.kuntal.cockpit.data.SourceKind
import dev.kuntal.cockpit.data.Units
import dev.kuntal.cockpit.data.VehicleUiState
import dev.kuntal.cockpit.ui.components.StatusTag
import dev.kuntal.cockpit.ui.components.DemoMark
import dev.kuntal.cockpit.ui.components.Ic
import dev.kuntal.cockpit.ui.components.Icon
import dev.kuntal.cockpit.ui.components.LiveTxt
import dev.kuntal.cockpit.ui.components.Para
import dev.kuntal.cockpit.ui.components.PillBtn
import dev.kuntal.cockpit.ui.components.StaticLayer
import dev.kuntal.cockpit.ui.components.Txt
import dev.kuntal.cockpit.ui.components.TxtR
import dev.kuntal.cockpit.ui.components.ValueUnit
import dev.kuntal.cockpit.ui.components.at
import dev.kuntal.cockpit.ui.components.card
import dev.kuntal.cockpit.ui.components.key
import dev.kuntal.cockpit.ui.components.tap
import dev.kuntal.cockpit.ui.theme.CockpitFonts
import dev.kuntal.cockpit.ui.theme.LocalPalette
import dev.kuntal.cockpit.ui.theme.LocalSettings
import dev.kuntal.cockpit.vehicle.Pid
import dev.kuntal.cockpit.vehicle.PollSchedule
import dev.kuntal.cockpit.vehicle.VehicleSample
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay

private class PidRow(val code: String, val name: String, val unit: String, val pid: Pid, val value: (VehicleSample) -> Double?, val fmt: (Double) -> String, val lo: Double, val hi: Double)

private fun rows(tu: dev.kuntal.cockpit.data.TempUnit): List<PidRow> = listOf(
    PidRow("010C", "Engine speed", "rpm", Pid.RPM, { it.rpm }, { Fmt.grouped(Math.round(it).toInt()) }, 800.0, 6500.0),
    PidRow("010D", "Vehicle speed", "km/h", Pid.SPEED, { it.speedKmh }, { Fmt.whole(it) }, 0.0, 140.0),
    PidRow("010B", "Manifold pressure", "kPa", Pid.MAP, { it.mapKpa }, { Fmt.whole(it) }, 20.0, 220.0),
    PidRow("0133", "Barometric", "kPa", Pid.BARO, { it.baroKpa }, { Fmt.whole(it) }, 90.0, 110.0),
    PidRow("010F", "Intake air temp", Units.label(tu), Pid.INTAKE_TEMP, { it.intakeC }, { Fmt.temp(it, tu) }, 20.0, 60.0),
    PidRow("0105", "Coolant temp", Units.label(tu), Pid.COOLANT_TEMP, { it.coolantC }, { Fmt.temp(it, tu) }, 40.0, 110.0),
    PidRow("0111", "Throttle position", "%", Pid.THROTTLE, { it.throttlePct }, { Fmt.whole(it) }, 0.0, 100.0),
    PidRow("0104", "Engine load", "%", Pid.ENGINE_LOAD, { it.loadPct }, { Fmt.whole(it) }, 0.0, 100.0),
    PidRow("012F", "Fuel level", "%", Pid.FUEL_LEVEL, { it.fuelPct }, { Fmt.whole(it) }, 0.0, 100.0),
    PidRow("0142", "Control module V", "V", Pid.MODULE_VOLTAGE, { it.batteryV }, { Fmt.dec(it, 1) }, 10.0, 16.0),
)

/** Last 30 readings of each row, one per second, filled while the screen is open. */
private class Trend(n: Int) { val v = Array(n) { DoubleArray(30) { Double.NaN } }; var count by mutableIntStateOf(0) }

/**
 * Diagnostics: the live OBD adapter state and every PID being read (real data from the current source), the read-only command
 * guard, and a Faults card. A live adapter session reads the fault memory (modes 03 and 07; never 04, which would clear it);
 * with Demo data on the code list is invented and labelled.
 */
@Suppress("CyclomaticComplexMethod") // one screen of absolute tiles; was baselined before the Service panel
@Composable
fun DiagnosticsScreen(
    state: State<VehicleUiState>, diag: DiagSource?,
    /** The service items at an odometer reading (read again after one is marked done); see [ServicePanel]. */
    service: (odoKm: Int?) -> List<ServiceRow> = { emptyList() },
    /** The odometer, when the car reports one (Canbox): read in a derived state, so the screen recomposes only when the km change. */
    odoKm: () -> Int? = { null },
    onMarkService: (String) -> Unit = {},
    /** The date the driver set for a service item (done on, or for insurance and PUC, runs out on). */
    onDateService: (String, java.time.LocalDate) -> Unit = { _, _ -> },
) {
    val p = LocalPalette.current
    val st = LocalSettings.current
    val cond = CockpitFonts.Condensed
    var panel by remember { mutableStateOf(DiagPanel.Live) }
    var serviceVersion by remember { mutableIntStateOf(0) }
    val odo by remember { derivedStateOf { odoKm() } }
    val stored by StoreChanges.changes.collectAsState()           // "oil change done" said with the Service panel open
    val serviceRows = remember(serviceVersion, odo, stored) { service(odo) }
    val faults by remember(diag) { diag?.updates() ?: kotlinx.coroutines.flow.flowOf(null) }.collectAsState(initial = diag?.faults())
    val rs = remember(st.tempUnit) { rows(st.tempUnit) }
    val trend = remember { Trend(rs.size) }
    val rate = remember { RateMeter() }
    LaunchedEffect(Unit) { snapshotFlow { state.value.sample?.tsMs }.collect { rate.update(it) } }
    if (dev.kuntal.cockpit.DebugHooks.snapshot) remember {
        // frozen fixture: a short, deterministic history so the trend column is not empty in screenshots
        state.value.sample?.let { s -> rs.forEachIndexed { i, r -> r.value(s)?.let { v -> for (k in 0 until 30) trend.v[i][k] = v + (r.hi - r.lo) * 0.05 * Math.sin(k * 0.55 + i * 1.7) } } }
        true
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        // not behind another app: the reading stands still there, and the trends came back as flat lines that never happened
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                state.value.sample?.let { s ->
                    rs.forEachIndexed { i, r ->
                        val a = trend.v[i]; System.arraycopy(a, 1, a, 0, a.size - 1); a[a.size - 1] = r.value(s) ?: Double.NaN
                    }
                    trend.count++
                }
                delay(1_000)
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        StaticLayer {
            Txt("Diagnostics", 34, 34, p.text, Modifier.at(24, 85), cond, FontWeight.SemiBold)
            StatusTag("Read-only", Modifier.at(242, 88))           // a status, not a button
            Box(Modifier.at(24, 136).size(352.dp, 308.dp).card())
            Txt("OBD adapter", 19, 21, p.dim, Modifier.at(48, 154))
            for ((i, k) in listOf("Type", "Protocol", "PIDs seen", "Poll rate", "Source").withIndex()) Txt(k, 20, 24, p.dim, Modifier.at(48, 200 + 50 * i + if (i == 4) 1 else 0))
            Box(Modifier.at(24, 456).size(352.dp, 320.dp).card())
            Icon(Ic.Key, 22, p.dim, Modifier.at(48, 475))
            Txt("Command guard", 19, 26, p.dim, Modifier.at(78, 476))
            for ((i, t) in listOf("Mode 03 / 07 \u00B7 read", "Mode 04 \u00B7 blocked", "Mode 22 \u00B7 blocked").withIndex()) {
                // statuses, not buttons: what the guard lets through gets the data dot, what it blocks a dim one
                StatusTag(t, Modifier.at(48, 638 + 44 * i), dot = if (i == 0) p.cyan else p.dim)
            }
            for (i in 0..3) Box(Modifier.at(400 + 189 * i, 80).size(177.dp, 120.dp).card())
            Txt("Battery", 19, 21, p.dim, Modifier.at(424, 100)); Txt("Coolant", 19, 21, p.dim, Modifier.at(613, 100)); Txt("Service", 19, 21, p.dim, Modifier.at(802, 100)); Txt("Faults", 19, 21, p.dim, Modifier.at(991, 100))
            Box(Modifier.at(400, 212).size(744.dp, 564.dp).card())
        }
        // guard text with the two allowed families picked out
        val guard = buildAnnotatedString {
            append("Only "); withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append("AT") }
            append(" setup, "); withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append("Mode 01") }
            append(" live reads and fault reads are sent. Clearing codes and writes are blocked in code and tests.")
        }
        BasicText(
            guard, Modifier.at(48, 514).width(304.dp),
            style = TextStyle(
                color = p.text, fontSize = 20.sp, lineHeight = 27.sp, fontWeight = FontWeight.Normal, fontFamily = CockpitFonts.Sans, letterSpacing = 0.em,
                platformStyle = PlatformTextStyle(includeFontPadding = false),
                lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
            ),
        )

        // adapter
        val link by remember { derivedStateOf { state.value.link } }
        val (linkText, linkOn) = when (link) { Link.Connected -> "Connected" to true; Link.Simulated -> "Simulated" to true; Link.Connecting -> "Connecting\u2026" to false; Link.Lost -> "Lost" to false; Link.Off -> "No source" to false }
        Row(Modifier.at(212, 148).width(140.dp).height(32.dp), horizontalArrangement = Arrangement.End) {      // right edge 24 px inside the card
            StatusTag(linkText, dot = if (linkOn) p.cyan else p.warn)
        }
        val (typeT, protoT, srcT) = describe(st)
        Kv(0, typeT); Kv(1, protoT)
        val pids = {
            state.value.sample?.let { s ->
                listOf(s.rpm, s.speedKmh, s.coolantC, s.intakeC, s.ambientC, s.oilC, s.mapKpa, s.baroKpa, s.throttlePct, s.loadPct, s.fuelPct, s.batteryV)
                    .count { it != null }.toString()
            } ?: Fmt.DASH
        }
        LiveTxt(pids, 20, 24, p.text, Modifier.at(150, 300).width(202.dp), weight = FontWeight.SemiBold, align = TextAlign.End)
        LiveTxt({ rate.text }, 20, 24, p.text, Modifier.at(150, 350).width(202.dp), weight = FontWeight.SemiBold, align = TextAlign.End)
        Kv(4, srcT)

        // summary
        // amber with a word when the battery is low or not charging, or the engine hot: not colour alone (night review C21)
        val hold = remember { BatteryHold() }
        val battery by remember { derivedStateOf { hold.of(state.value.sample) } }
        val hot by remember { derivedStateOf { (state.value.sample?.coolantC ?: 0.0) >= OverlayRules.COOLANT_HIGH_C } }
        val volts = if (battery.warn) p.warn else p.text
        ValueUnit(424, 171,
            value = {
                LiveTxt({ state.value.sample?.batteryV?.let { Fmt.dec(it, 1) } ?: Fmt.DASH }, 48, 43, volts, family = cond, weight = FontWeight.Bold,
                    tnum = true)
            },
            unit = { Txt("V", 23, 28, p.dim, family = cond) })
        ValueUnit(613, 171,
            value = {
                LiveTxt({ Fmt.temp(state.value.sample?.coolantC, st.tempUnit) }, 48, 43, if (hot) p.warn else p.text, family = cond, weight = FontWeight.Bold,
                    tnum = true)
            },
            unit = { Txt(Units.label(st.tempUnit), 23, 28, p.dim, family = cond) })
        battery.word?.let { Txt(it, 18, 22, p.warn, Modifier.at(424, 178), weight = FontWeight.SemiBold) }
        if (hot) Txt("Hot", 18, 22, p.warn, Modifier.at(613, 178), weight = FontWeight.SemiBold)
        // engine load is in the table below; its tile is the service reminders
        ServiceTile(serviceRows, panel == DiagPanel.Service) { panel = if (panel == DiagPanel.Service) DiagPanel.Live else DiagPanel.Service }
        val faultsOpen = panel == DiagPanel.Faults
        val faultsTap = if (diag != null) Modifier.tap { panel = if (faultsOpen) DiagPanel.Live else DiagPanel.Faults } else Modifier
        Box(Modifier.at(967, 80).size(177.dp, 120.dp).then(faultsTap))
        if (diag != null) Icon(if (faultsOpen) Ic.Close else Ic.ChevR, 22, p.dim, Modifier.at(1098, 99))        // the card is a button
        val fl = faults
        val (big, sub) = when {
            diag == null -> DiagNote.NOT_READ to DiagNote.WAITING
            fl == null -> DiagNote.NOT_READ to if (diag.demo) DiagNote.DEMO_SUB else DiagNote.WAITING
            fl.isEmpty() -> "None" to "Stored + pending"
            else -> fl.size.toString() to if (diag.demo) DiagNote.DEMO_SUB else "Tap to see"
        }.let { (b, s) -> b to (if (s == DiagNote.WAITING) "Not read yet" else s) }           // "Waiting for adapter" ran off the tile
        Txt(big, 34, 31, if (fl.isNullOrEmpty()) p.text else p.warn, Modifier.at(991, 122), cond, FontWeight.Bold)
        Txt(sub, 18, 22, p.dim, Modifier.at(991, 164).width(140.dp), weight = FontWeight.Normal)

        when {
            panel == DiagPanel.Faults && diag != null -> FaultList(diag, faults.orEmpty(), onClose = { panel = DiagPanel.Live })
            panel == DiagPanel.Service -> ServicePanel(
                serviceRows, java.time.ZoneId.systemDefault(), { onMarkService(it); serviceVersion++ }, { i, d -> onDateService(i, d); serviceVersion++ },
            )
            else -> Table(state, rs, trend, rate)
        }
    }
}

/** What the big card shows: the live PID table, the fault codes, or the service items. */
private enum class DiagPanel { Live, Faults, Service }

@Composable
private fun Kv(i: Int, v: String) {
    val p = LocalPalette.current
    Txt(v, 20, 24, p.text, Modifier.at(150, 200 + 50 * i + if (i == 4) 1 else 0).width(202.dp), weight = FontWeight.SemiBold, align = TextAlign.End)
}

private fun describe(s: Settings): Triple<String, String, String> = when (s.source) {
    SourceKind.Simulator -> Triple("Simulator", "Built-in drive cycle", "No adapter")
    SourceKind.ObdTcp -> Triple("ELM327 \u00B7 Wi-Fi", "CAN 11-bit 500k", "${s.tcpHost}:${s.tcpPort}")
    SourceKind.Gps -> Triple("None", "None", "GPS")          // not shown: that build has the service dates alone (ServiceScreen)
    SourceKind.ObdBluetooth -> Triple("ELM327 \u00B7 Bluetooth", "CAN 11-bit 500k", s.btName.ifBlank { "Not chosen" })
}

/** Updates per second, measured from the sample timestamps (each emitted sample is one poll cycle). */
private class RateMeter {
    private val ts = LongArray(24); private var n = 0; private var last = -1L
    private var hz = 0.0
        set(v) { field = v; text = total(v); each = Triple(whole(v), whole(v / 3), whole(v / 10)) }
    /** The rate as shown, not as measured: that differs with every reading, and eleven texts were worked out anew each time. */
    var text by mutableStateOf(Fmt.DASH); private set
    /** Of one PID in the fast group (each cycle), the medium one (every third) and the slow one (every tenth). */
    private var each by mutableStateOf(Triple(Fmt.DASH, Fmt.DASH, Fmt.DASH))
    init { if (dev.kuntal.cockpit.DebugHooks.snapshot) hz = 12.0 }

    fun of(pid: Pid): String = when (pid) { in PollSchedule.FAST -> each.first; in PollSchedule.MEDIUM -> each.second; else -> each.third }
    private fun whole(v: Double) = if (v <= 0.0) Fmt.DASH else Fmt.whole(v)
    private fun total(v: Double) = if (v <= 0.0) Fmt.DASH else (if (v >= 10) Fmt.whole(v) else Fmt.dec(v, 1)) + " Hz"

    fun update(t: Long?) {
        if (t == null) { n = 0; last = -1L; hz = 0.0; return }          // adapter gone: "12 Hz" stayed on screen as if it were still polling
        if (t == last) return
        last = t; ts[n % ts.size] = t; n++
        if (n >= 3) { val cnt = minOf(n, ts.size); val newest = ts[(n - 1) % ts.size]; val oldest = ts[(n - cnt) % ts.size]; hz = if (newest > oldest) (cnt - 1) * 1000.0 / (newest - oldest) else 0.0 }
    }
}

/**
 * The live table, in three layers, so that a reading draws again only the values: with everything in one, each did the forty fixed words
 * and the ten trends too, and those move once a second.
 */
@Composable
private fun Table(state: State<VehicleUiState>, rs: List<PidRow>, trend: Trend, rate: RateMeter) {
    val p = LocalPalette.current
    StaticLayer {
        Txt("PID", 18, 22, p.dim, Modifier.at(418, 230)); Txt("Parameter", 18, 22, p.dim, Modifier.at(490, 230)); TxtR("Value", 18, 22, p.dim, 788, 230, 90)
        Txt("Unit", 18, 22, p.dim, Modifier.at(809, 230)); Txt("Trend", 18, 22, p.dim, Modifier.at(885, 230)); TxtR("Hz", 18, 22, p.dim, 1130, 230, 50)
        Box(Modifier.at(414, 260).size(716.dp, 1.dp).background(p.hair))
        rs.forEachIndexed { i, r ->
            val y = 260 + 46 * i
            Txt(r.code, 18, 22, p.dim, Modifier.at(418, y + 12))
            Txt(r.name, 20, 24, p.text, Modifier.at(490, y + 11))
            Txt(r.unit, 18, 22, p.dim, Modifier.at(809, y + 12))
            if (i < rs.size - 1) Box(Modifier.at(414, y + 45).size(716.dp, 1.dp).background(p.hairSoft))
        }
    }
    Layer { rs.forEachIndexed { i, r -> TrendLine(r, trend, i, Modifier.at(885, 268 + 46 * i).size(150.dp, 30.dp)) } }
    Layer {
        rs.forEachIndexed { i, r ->
            val y = 260 + 46 * i
            LiveTxt(
                { state.value.sample?.let(r.value)?.let(r.fmt) ?: Fmt.DASH }, 28, 33, p.text, Modifier.at(698, y + 6).width(90.dp),
                CockpitFonts.Condensed, FontWeight.SemiBold, TextAlign.End, tnum = true,
            )
            LiveTxt({ rate.of(r.pid) }, 18, 22, p.dim, Modifier.at(1070, y + 12).width(60.dp), align = TextAlign.End)
        }
    }
}

@Composable
private fun TrendLine(r: PidRow, trend: Trend, i: Int, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    Canvas(modifier) {
        trend.count                                                    // redraw when a new point arrives
        val a = trend.v[i]; val d = 1.dp.toPx()
        val ok = a.filter { !it.isNaN() }
        if (ok.size < 2) return@Canvas
        val lo = minOf(r.lo, ok.min()); val hi = maxOf(r.hi, ok.max())
        val path = Path(); var started = false
        a.forEachIndexed { k, v ->
            if (v.isNaN()) return@forEachIndexed
            val x = k / (a.size - 1f) * 150 * d; val y = (30 - 3 - ((v - lo) / (hi - lo)) * 24).toFloat() * d
            if (started) path.lineTo(x, y) else { path.moveTo(x, y); started = true }
        }
        if (r.pid in PollSchedule.FAST || r.pid in PollSchedule.MEDIUM) {
            val fill = Path().apply { addPath(path); lineTo(150 * d, 30 * d); lineTo(0f, 30 * d); close() }
            drawPath(fill, p.cyan.copy(alpha = .10f))
        }
        drawPath(path, p.cyan, style = Stroke(2 * d))
    }
}

/** The fault list (real codes from the adapter, or the labelled demo list): tap a code for its detail and freeze frame. */
@Composable
private fun FaultList(diag: DiagSource, all: List<Dtc>, onClose: () -> Unit) {
    val p = LocalPalette.current
    val cond = CockpitFonts.Condensed
    val codes = remember(all) { DtcText.byUrgency(all) }           // most urgent first, as Meg names them
    // the selection is the code itself: an index moved the highlight to another code when the fault memory was read again
    var sel by remember { mutableStateOf<String?>(null) }
    val cur: Dtc? = codes.firstOrNull { it.code == sel } ?: codes.firstOrNull()
    Txt("Fault codes", 26, 29, p.text, Modifier.at(424, 232), cond, FontWeight.SemiBold)
    if (diag.demo) DemoMark(560, 230)
    PillBtn(1000, 220, 120, "Close", onClose, h = 56)
    Para(if (diag.demo) DiagNote.EXPLAIN_DEMO else DiagNote.EXPLAIN_REAL, 19, 25, p.dim, 560, Modifier.at(424, 284))
    val empty = if (diag.faults() == null) DiagNote.WAITING else "No fault codes stored or pending"
    if (codes.isEmpty()) Txt(empty, 22, 26, p.text, Modifier.at(424, 360), weight = FontWeight.SemiBold)
    // Every code can be reached: the list scrolls (it showed three and a "+27 more" that led nowhere).
    if (all.size > MAX_ROWS) TxtR("${all.size} codes \u00B7 scroll", 18, 22, p.dim, 980, 238, 220)
    LazyColumn(Modifier.at(414, 342).size(716.dp, (66 * MAX_ROWS - 6).dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        items(codes, key = { it.code }) { c ->
            val on = c === cur
            Box(Modifier.size(716.dp, 60.dp).then(if (on) Modifier.background(p.accent, androidx.compose.foundation.shape.RoundedCornerShape(Radius.Card.dp)) else Modifier).tap { sel = c.code }) {
                Txt(c.code, 26, 30, if (on) p.onAccent else p.text, Modifier.at(18, 15), cond, FontWeight.Bold)
                Txt(c.title, 21, 26, if (on) p.onAccent else p.text, Modifier.at(120, 17).width(430.dp), weight = FontWeight.SemiBold)
                Txt(c.status.label, 18, 22, if (on) p.onAccent else p.dim, Modifier.at(560, 19).width(138.dp), align = TextAlign.End)
            }
        }
    }
    if (cur != null) {
        Box(Modifier.at(414, 552).size(716.dp, 1.dp).background(p.hair))
        Para(cur.detail, 20, 26, p.text, 690, Modifier.at(424, 566))
        val f = cur.freeze
        val noFreeze = if (diag.demo) "No freeze frame stored for this code" else "Freeze frame not read (Mode 02 is not used)"
        if (f == null) Txt(noFreeze, 19, 24, p.dim, Modifier.at(424, 626))
        else {
            Txt("Freeze frame", 19, 21, p.dim, Modifier.at(424, 622))
            val st = LocalSettings.current          // in the units the tiles above use (the Coolant tile said \u00B0F, the freeze frame \u00B0C)
            val cells = listOf(
                "RPM" to Fmt.grouped(f.rpm), "Speed" to "${Fmt.speed(f.speedKmh.toDouble(), st.speedUnit)} ${Units.label(st.speedUnit)}",
                "Coolant" to "${Fmt.temp(f.coolantC.toDouble(), st.tempUnit)} ${Units.label(st.tempUnit)}", "Load" to "${f.loadPct} %",
                "Boost" to "${Fmt.boost(f.boostKpa.toDouble(), st.pressureUnit)} ${Units.label(st.pressureUnit)}",
                "Fuel trim" to Fmt.signed(f.fuelTrimPct, 1) + " %",
            )
            cells.forEachIndexed { i, (k, v) ->
                val x = 424 + 116 * i
                Txt(k, 18, 22, p.dim, Modifier.at(x, 658)); Txt(v, 24, 28, p.text, Modifier.at(x, 684).width(110.dp), cond, FontWeight.SemiBold, tnum = true)
            }
        }
    }
}

/** Rows visible at once between the explanation and the detail panel; the rest scroll. */
private const val MAX_ROWS = 3
