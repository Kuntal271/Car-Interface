package dev.kuntal.cockpit.ui.screens

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import android.content.Context
import android.content.Intent
import android.provider.Settings as AndroidSettings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.runtime.mutableIntStateOf
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.kuntal.cockpit.ui.theme.Radius
import dev.kuntal.cockpit.ui.components.PillBtn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.kuntal.cockpit.BuildConfig
import dev.kuntal.cockpit.data.NightLook
import dev.kuntal.cockpit.data.ClockFormat
import dev.kuntal.cockpit.data.Fmt
import dev.kuntal.cockpit.data.Link
import dev.kuntal.cockpit.data.MotionMode
import dev.kuntal.cockpit.data.PressureUnit
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.data.SourceKind
import dev.kuntal.cockpit.data.SpeedUnit
import dev.kuntal.cockpit.data.Standby
import dev.kuntal.cockpit.data.TempUnit
import dev.kuntal.cockpit.data.ThemeId
import dev.kuntal.cockpit.data.Thresholds
import dev.kuntal.cockpit.perf.Perf
import dev.kuntal.cockpit.perf.Smoothness
import dev.kuntal.cockpit.source.pairedAdapters
import dev.kuntal.cockpit.voice.android.AppStarts
import dev.kuntal.cockpit.voice.android.FreeformWindow
import dev.kuntal.cockpit.ui.components.Chips
import dev.kuntal.cockpit.ui.components.Ic
import dev.kuntal.cockpit.ui.components.Icon
import dev.kuntal.cockpit.ui.components.Para
import dev.kuntal.cockpit.ui.components.SettingRow
import dev.kuntal.cockpit.ui.components.SettingToggle
import dev.kuntal.cockpit.ui.components.Stepper
import dev.kuntal.cockpit.ui.components.Txt
import dev.kuntal.cockpit.ui.components.at
import dev.kuntal.cockpit.ui.components.card
import dev.kuntal.cockpit.ui.components.key
import dev.kuntal.cockpit.ui.components.tap
import dev.kuntal.cockpit.ui.theme.CockpitFonts
import dev.kuntal.cockpit.ui.theme.LocalPalette
import androidx.compose.runtime.collectAsState
import kotlinx.coroutines.delay

enum class SettingsPage(val label: String, val icon: Ic, private val inside: String? = null) {
    Ready("Ready to drive", Ic.Check),
    Display("Display", Ic.Sun), Home("Home", Ic.Home), Meg("Meg", Ic.Mic),
    // opened from the page they belong to (and by voice), not listed beside it
    Pictures("Your pictures", Ic.Camera, inside = "Display"),
    Screen("Screen control", Ic.Grid, inside = "Meg"), Notes("Notes and reminders", Ic.Chat, inside = "Meg"),
    Driving("Driving", Ic.Gauge),
    Connections("Connections", Ic.Bt), Vehicle("Units and gauges", Ic.Car), Maps("Maps", Ic.Nav),
    About("About", Ic.Flag),
    ;

    /** The page it is opened from, or null for one in the list on the left. */
    val parent: SettingsPage? get() = entries.firstOrNull { it.name == inside }

    /** Its name in the list: without [car] data the Vehicle page is the units alone. */
    fun label(car: Boolean): String = if (!car && this == Vehicle) "Units" else label

    companion object {
        /** The pages of this build: without [car] data (Cockpit Lite) there is nothing to connect. */
        fun pages(car: Boolean): List<SettingsPage> =
            // Driving only once one of its rows is built (Built.DRIVING): a page of nothing, or of switches that do nothing, is not listed
            (if (car) entries else entries - Connections).filter { it != Driving || drivingListed() }

        /** The rows of the list on the left. */
        fun listed(car: Boolean): List<SettingsPage> = pages(car).filter { it.parent == null }

        /** The page Meg opens by its spoken key (voice/core SettingsPhrases: "display", "wake", "meg"...), or null. */
        fun byKey(key: String): SettingsPage? = when (key) {
            "ready" -> Ready; "display" -> Display; "home" -> Home; "meg" -> Meg; "wake" -> Meg; "screen" -> Screen; "notes" -> Notes; "driving" -> Driving
            "connections" -> Connections; "vehicle" -> Vehicle; "maps" -> Maps; "about" -> About; else -> null
        }
    }
}

/** Only categories with something real behind them are listed; the rest of the design's list (Sound, Shortcuts, Storage...) arrives with its feature. */
@Composable
fun SettingsScreen(
    settings: Settings, link: Link, onChange: ((Settings) -> Settings) -> Unit, startPage: SettingsPage = SettingsPage.Display,
    meg: MegHooks? = null,
) {
    val p = LocalPalette.current
    val pages = SettingsPage.pages(settings.carData)
    var page by rememberSaveable { mutableStateOf(startPage.takeIf { it in pages } ?: SettingsPage.Display) }
    Box(Modifier.fillMaxSize()) {
        // category list: 340 wide, 76 high rows, selected = solid accent pill
        Box(Modifier.at(24, 80).size(340.dp, 696.dp).card())
        // the rows share the card's height, so any number of pages fits it (76 each up to nine, then closer)
        val list = SettingsPage.listed(settings.carData)
        val pitch = SettingsList.pitch(list.size)
        val inset = (pitch - ICON) / 2
        list.forEachIndexed { i, c ->
            val on = c == (page.parent ?: page)
            Box(Modifier.at(34, SettingsList.TOP + pitch * i).size(320.dp, pitch.dp).key(fill = if (on) p.s3 else Color.Transparent, border = Color.Transparent).tap { page = c }) {
                if (on) Box(Modifier.at(0, 12).size(5.dp, (pitch - 24).dp).background(p.accent))
                Icon(c.icon, ICON, if (on) p.text else p.dim, Modifier.at(20, inset))
                Txt(c.label(settings.carData), 23, 28, p.text, Modifier.at(62, inset), weight = FontWeight.SemiBold)
            }
        }
        // detail card
        Box(Modifier.at(388, 80).size(756.dp, 696.dp).card())
        val up = page.parent
        Txt(page.label(settings.carData), 32, 36, p.text, Modifier.at(if (up == null) X else X + BACK_W, 98), CockpitFonts.Condensed, FontWeight.SemiBold)
        if (up != null) Box(Modifier.at(X - 14, 88).size(56.dp).tap(true, label = "Back to ${up.label}") { page = up }, contentAlignment = Alignment.Center) {
            Txt("\u2039", 40, 44, p.text)
        }
        PageBody(page, settings, link, onChange, meg) { page = it }
    }
}


/** The page on the right of the list. */
@Composable
private fun PageBody(
    page: SettingsPage, settings: Settings, link: Link, onChange: ((Settings) -> Settings) -> Unit, meg: MegHooks?, go: (SettingsPage) -> Unit,
) {
    when (page) {
        SettingsPage.Ready -> ReadyPage(meg)
        SettingsPage.Display -> DisplayPage(settings, onChange) { go(SettingsPage.Pictures) }
        SettingsPage.Pictures -> PicturesPage()
        SettingsPage.Home -> HomePage(settings, onChange)
        SettingsPage.Meg -> MegPage(settings, onChange, meg, go)
        SettingsPage.Screen -> ScreenControlPage(settings, onChange)
        SettingsPage.Notes -> NotesPage(meg)
        SettingsPage.Driving -> DrivingPage(settings, onChange)
        SettingsPage.Connections -> ConnectionsPage(settings, link, onChange)
        SettingsPage.Vehicle -> VehiclePage(settings, onChange)
        SettingsPage.Maps -> OfflineMapsPage()
        SettingsPage.About -> AboutPage(settings, onChange)
    }
}

private const val X = 412
private const val BACK_W = 40

/** Where the rows of the list on the left are: shared with the tests that tap them, so a new page moves both. */
/** The pitch of the list's rows with [pages] pages (for tests: with every page listed it must stay easy to hit). */
internal fun settingsListPitch(pages: Int): Int = SettingsList.pitch(pages)

internal object SettingsList {
    const val TOP = 86
    private const val ROW = 76
    private const val HEIGHT = 684              // the list card's height less its insets
    fun pitch(pages: Int) = minOf(ROW, HEIGHT / pages)
}

private const val ICON = 28
private const val SMOOTH_Y = 390
private const val DEV_Y = 530
private const val Y0 = 150

@Composable
private fun DisplayPage(s: Settings, set: ((Settings) -> Settings) -> Unit, pictures: () -> Unit) {
    val p = LocalPalette.current
    ThemeRow(s.theme) { t -> set { it.copy(theme = t) } }
    SettingRow(X, Y0 + THEME_H, "Clock") { Chips(ClockFormat.entries, s.clock, { it.label }) { v -> set { it.copy(clock = v) } } }
    val motionHelp = if (s.carData) "Reduced: needles jump instead of sweeping" else "Reduced: things snap into place instead of sliding"
    SettingRow(X, Y0 + THEME_H + 72, "Motion", motionHelp) {
        Chips(MotionMode.entries, s.motion, { it.label }) { v -> set { it.copy(motion = v) } }
    }
    SettingToggle(X, Y0 + THEME_H + 144, "Start-up splash", s.bootSplash, { set { it.copy(bootSplash = !it.bootSplash) } },
        help = "A short welcome on a cold start. Any touch skips it")
    SettingRow(X, Y0 + THEME_H + 216, "Standby clock", "Only while parked") {
        Chips(Standby.CHOICES, s.standbyMin, { Standby.label(it) }) { v -> set { it.copy(standbyMin = v) } }
    }
    // Needs freeform windows switched on once over adb (docs/INSTALL.md); without them the apps open full screen whatever this says.
    val ctx = LocalContext.current
    val freeform = remember { FreeformWindow(ctx).supported() }
    // A unit without them is not shown a switch that could do nothing.
    // Songs are never in one: they play behind Cockpit's Media screen (SongStart).
    if (freeform) SettingToggle(
        X, Y0 + THEME_H + 288, "Open videos in a window", s.musicInWindow, { set { it.copy(musicInWindow = !it.musicInWindow) } },
        help = "Over Cockpit, beside the dock. Songs stay behind",
    )
    SettingRow(X, Y0 + THEME_H + if (freeform) 360 else 288, "Night colours", "When they come on", last = true) {
        Chips(NightLook.entries, s.nightLook, { it.label }) { v -> set { it.copy(nightLook = v) } }
    }
    Box(Modifier.at(X + 500, 88).size(208.dp, 56.dp).tap(pictures), contentAlignment = Alignment.CenterEnd) {
        Txt("Your pictures \u203A", 21, 25, p.text, weight = FontWeight.SemiBold)
    }
}

/**
 * Theme: one card per look under its own heading, three to a row, each card in that look's own background, accent and data colours,
 * so the choice is seen before it is made; a tap applies it everywhere at once. Six looks fit in two rows; more scroll in the same
 * space. (A single sideways row showed three of six, cut the fourth's name off and hid the rest.) The card marked is the look
 * being drawn: an id this version does not know shows (and draws) the default.
 */
@Composable
private fun ThemeRow(current: ThemeId, onPick: (ThemeId) -> Unit) = Box(Modifier.fillMaxSize()) {
    val p = LocalPalette.current
    val shown = ThemeChoices.resolve(current).id
    Txt("Theme", 21, 26, p.text, Modifier.at(X, Y0 + 4), weight = FontWeight.SemiBold)
    LazyVerticalGrid(
        GridCells.Fixed(THEME_COLUMNS), Modifier.at(X, Y0 + THEME_GRID_Y).size(708.dp, THEME_GRID_H.dp),
        horizontalArrangement = Arrangement.spacedBy(THEME_GAP.dp), verticalArrangement = Arrangement.spacedBy(THEME_GAP.dp),
    ) {
        gridItems(ThemeChoices.all, key = { it.id.id }) { t -> ThemeCard(t, t.id == shown) { onPick(t.id) } }
    }
    Box(Modifier.at(X, Y0 + THEME_H - 1).size(708.dp, 1.dp).background(p.hairSoft))
}

@Composable
private fun ThemeCard(t: ThemeChoice, on: Boolean, onClick: () -> Unit) {
    val p = LocalPalette.current
    val c = t.palette
    Row(
        Modifier.fillMaxWidth().height(THEME_CARD_H.dp).key(fill = c.s1, border = if (on) p.cyan else p.hair)
            .then(if (on) Modifier.border(2.dp, p.cyan, RoundedCornerShape(Radius.Key.dp)) else Modifier).tap(onClick).padding(start = 14.dp, end = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        // the marked one shows its tick in place of the second swatch, so the longest name still fits
        for (sw in if (on) listOf(c.accent) else listOf(c.accent, c.cyan))
            Box(Modifier.size(16.dp).background(sw, CircleShape).border(1.dp, c.hair, CircleShape))
        Box(Modifier.width(5.dp))
        Txt(t.name, 19, 23, c.text, Modifier.weight(1f), weight = FontWeight.SemiBold, maxLines = 1)
        if (on) Icon(Ic.Check, 20, c.cyan)
    }
}

private const val THEME_COLUMNS = 4
private const val THEME_CARD_H = 56
private const val THEME_GAP = 10
private const val THEME_GRID_Y = 38
private const val THEME_GRID_H = THEME_CARD_H * 2 + THEME_GAP     // two rows, eight looks, all in view
private const val THEME_H = THEME_GRID_Y + THEME_GRID_H + 14      // the theme block, hairline included

@Composable
private fun VehiclePage(s: Settings, set: ((Settings) -> Settings) -> Unit) {
    val p = LocalPalette.current
    if (s.carData) Txt("Units", 18, 22, p.dim, Modifier.at(X, 146))
    SettingRow(X, 168, "Speed and distance") { Chips(SpeedUnit.entries, s.speedUnit, { if (it == SpeedUnit.KMH) "km/h" else "mph" }) { v -> set { it.copy(speedUnit = v) } } }
    // tyres and boost only: nothing in Cockpit Lite shows a pressure
    if (s.carData) SettingRow(X, 240, "Pressure") {
        Chips(PressureUnit.entries, s.pressureUnit, { if (it == PressureUnit.KPA) "kPa" else it.name.lowercase() }) { v -> set { it.copy(pressureUnit = v) } }
    }
    SettingRow(X, if (s.carData) 312 else 240, "Temperature") {
        Chips(TempUnit.entries, s.tempUnit, { if (it == TempUnit.C) "\u00B0C" else "\u00B0F" }) { v -> set { it.copy(tempUnit = v) } }
    }
    if (!s.carData) return          // Cockpit Lite has no gauges to set
    Txt("Gauges", 18, 22, p.dim, Modifier.at(X, 396))
    SettingRow(X, 418, "Redline") { Stepper(Fmt.grouped(s.redlineRpm), "rpm", { set { Thresholds.redline(it, -1) } }, { set { Thresholds.redline(it, +1) } }) }
    SettingRow(X, 490, "Tach scale") { Stepper(Fmt.grouped(s.tachMaxRpm), "rpm", { set { Thresholds.tachMax(it, -1) } }, { set { Thresholds.tachMax(it, +1) } }) }
    SettingRow(X, 562, "Shift light from") { Stepper(Fmt.grouped(s.shiftRpm), "rpm", { set { Thresholds.shift(it, -1) } }, { set { Thresholds.shift(it, +1) } }) }
    SettingRow(X, 634, "Speed scale", last = true) { Stepper(Fmt.speed(s.speedScaleKmh.toDouble(), s.speedUnit), if (s.speedUnit == SpeedUnit.KMH) "km/h" else "mph", { set { Thresholds.speedScale(it, -1) } }, { set { Thresholds.speedScale(it, +1) } }) }
}

@Composable
private fun ConnectionsPage(s: Settings, link: Link, set: ((Settings) -> Settings) -> Unit) {
    val p = LocalPalette.current
    val ctx = LocalContext.current
    // live status of whatever is selected
    val (statusText, statusColor) = when (link) {
        Link.Connected -> "Connected" to p.cyan
        Link.Simulated -> "Simulated drive" to p.cyan
        Link.Connecting -> "Connecting\u2026" to p.dim
        Link.Lost -> "Connection lost, retrying" to p.warn
        Link.Off -> "No data source selected" to p.dim
    }
    Row(Modifier.at(X + 330, 98).size(378.dp, 36.dp), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
        Txt(statusText, 19, 23, statusColor, weight = FontWeight.SemiBold)
    }
    SourceRow(150, Ic.Gauge, "Simulator", "Drive-cycle replay for demos and testing", s.source == SourceKind.Simulator) { set { it.copy(source = SourceKind.Simulator) } }
    SourceRow(
        238, Ic.Bt, "OBD adapter \u00B7 Bluetooth", s.btName.ifBlank { "Choose a paired ELM327 adapter" }, s.source == SourceKind.ObdBluetooth,
        pending = s.btAddress.isBlank(),
    ) { set { it.copy(source = SourceKind.ObdBluetooth) } }
    SourceRow(326, Ic.Wifi, "OBD adapter \u00B7 Wi-Fi", "${s.tcpHost}:${s.tcpPort}", s.source == SourceKind.ObdTcp, last = true) { set { it.copy(source = SourceKind.ObdTcp) } }

    when (s.source) {
        SourceKind.ObdBluetooth -> AdapterList(s, set) {
            AppStarts.start(ctx, Intent(AndroidSettings.ACTION_BLUETOOTH_SETTINGS))
        }
        SourceKind.ObdTcp -> {
            Txt("Adapter address", 18, 22, p.dim, Modifier.at(X, 428))
            TextBox(X, 456, 528, s.tcpHost, "Host or IP") { v -> set { it.copy(tcpHost = v) } }
            TextBox(X + 548, 456, 160, s.tcpPort.toString(), "Port", number = true, maxLen = 5) { v ->
                v.toIntOrNull()?.let { n -> set { it.copy(tcpPort = n) } }
            }
            Para("Join the adapter's own Wi-Fi network first. Most ELM327 adapters answer on 192.168.0.10, port 35000.", 18, 24, p.dim, 708, Modifier.at(X, 530))
        }
        else -> {
            Para("Replaying a built-in drive cycle. None of these numbers come from the car. Choose an OBD adapter to see real data.", 18, 24, p.dim, 708, Modifier.at(X, 428))
        }
    }
    // Canbox and media have no real source yet: a labelled mock stands in. Off = the screens say "Waiting for ..." instead.
    // The row follows whatever the chosen source shows above it, 16 px under it, instead of sitting at the bottom of the card.
    val canboxY = when (s.source) { SourceKind.ObdBluetooth -> BT_LIST_Y + BT_LIST_H + 16; SourceKind.ObdTcp -> 594; else -> 492 }
    SettingRow(X, canboxY, "Doors, climate and media", "Made-up values for now, not from the car", last = true) {
        Chips(listOf(true, false), s.demoData, { if (it) "Demo data" else "Off" }) { v -> set { it.copy(demoData = v) } }
    }
}

private const val BT_LIST_Y = 484
private const val BT_ROW = 56
private const val BT_STEP = 62
private const val BT_LIST_H = BT_STEP * 3 - 6           // three adapters in view; more scroll

/**
 * The paired Bluetooth adapters to choose from. Every one is reachable (the list scrolls; only the first two used to be shown), the
 * list is read again when the driver comes back from Android's Bluetooth settings (a newly paired adapter used to appear only after
 * leaving this page), and the chosen adapter stays visible, marked, even when it is no longer paired.
 */
@Composable
private fun AdapterList(s: Settings, set: ((Settings) -> Settings) -> Unit, onPair: () -> Unit) = Box(Modifier.fillMaxSize()) {
    val p = LocalPalette.current
    var reads by remember { mutableIntStateOf(0) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        var first = true           // adding the observer replays the current resume: the first read is the remember below
        val o = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) { if (first) first = false else reads++ } }
        owner.lifecycle.addObserver(o)
        onDispose { owner.lifecycle.removeObserver(o) }
    }
    val paired = remember(reads) { pairedAdapters() }
    val shown = remember(paired, s.btAddress, s.btName) {
        val chosen = s.btAddress.takeIf { it.isNotBlank() && paired.none { (_, a) -> a == it } }
        (if (chosen != null) listOf(s.btName.ifBlank { chosen } to chosen) else emptyList()) + paired
    }
    Txt("Paired adapters", 18, 22, p.dim, Modifier.at(X, 440))
    PillBtn(X + 708 - 240, 420, 240, "Pair a new adapter", onPair, size = 19)
    if (shown.isEmpty()) {
        Para("None found. Pair the adapter in Android's Bluetooth settings first, then come back here.", 19, 24, p.dim, 708, Modifier.at(X, BT_LIST_Y + 8))
        return@Box
    }
    LazyColumn(Modifier.at(X, BT_LIST_Y).size(708.dp, BT_LIST_H.dp), verticalArrangement = Arrangement.spacedBy((BT_STEP - BT_ROW).dp)) {
        items(shown, key = { it.second }) { (name, addr) ->
            val on = addr == s.btAddress
            val gone = paired.none { it.second == addr }
            Row(
                Modifier.fillMaxWidth().height(BT_ROW.dp)
                    .key(fill = if (on) p.text else p.chip, border = Color.Transparent)
                    .tap { set { it.copy(btAddress = addr, btName = name) } }
                    .padding(horizontal = 22.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                val label = Settings.cleanName(name).ifBlank { addr }
                Txt(label, 20, 24, if (on) p.bg else p.text, Modifier.weight(1f), weight = FontWeight.SemiBold, maxLines = 1)
                Txt(if (gone) "Not paired any more" else addr, 18, 22, if (on) p.bg else if (gone) p.warn else p.dim, maxLines = 1)
            }
        }
    }
}

@Composable
private fun SourceRow(y: Int, ic: Ic, title: String, sub: String, selected: Boolean, last: Boolean = false, pending: Boolean = false, onClick: () -> Unit) {
    val p = LocalPalette.current
    Box(Modifier.at(X, y).size(708.dp, 88.dp).tap(onClick)) {
        Icon(ic, 32, if (selected) p.cyan else p.sky, Modifier.at(0, 28))
        Txt(title, 22, 27, p.text, Modifier.at(52, 16), weight = FontWeight.SemiBold)
        Txt(sub, 18, 22, p.dim, Modifier.at(52, 48).width(490.dp), weight = FontWeight.Normal, maxLines = 1)
        // Bluetooth chosen but no adapter picked yet is not "In use" (the status above says no data source): it asks for the adapter
        val inUse = selected && !pending
        Row(Modifier.at(558, 22).size(150.dp, 44.dp).key(fill = if (inUse) p.text else p.chip, border = if (selected && !inUse) p.warn else Color.Transparent), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            Txt(if (inUse) "In use" else if (selected) "Pick below" else "Use", 18, 22, if (inUse) p.bg else p.text, weight = FontWeight.SemiBold)
        }
        if (!last) Box(Modifier.at(0, 87).size(708.dp, 1.dp).background(p.hairSoft))
    }
}

private const val COMMIT_PAUSE_MS = 800L

@Composable
private fun TextBox(x: Int, y: Int, w: Int, value: String, hint: String, number: Boolean = false, maxLen: Int = Settings.MAX_HOST, onValue: (String) -> Unit) {
    val p = LocalPalette.current
    var text by remember(value) { mutableStateOf(value) }
    // Stored when typing pauses, on Done, or when the box goes away; not per keystroke (PERF-19): host and port are part of the
    // connection key, so every keystroke tore the adapter link down and dialled a half-typed address.
    val latest by rememberUpdatedState(text)
    val store by rememberUpdatedState(onValue)
    val stored by rememberUpdatedState(value)
    fun commit() { if (latest.isNotBlank() && latest != value) store(latest) }
    LaunchedEffect(text) {
        delay(COMMIT_PAUSE_MS); commit()
        // Text that Settings refused or cleaned to the value it had (port 99999, a host of no usable characters) shows the stored value
        // again; it used to stay in the box while the app dialled something else. An emptied box is mid-edit and stays empty.
        withFrameNanos { }
        if (text.isNotBlank() && text != stored) text = stored
    }
    DisposableEffect(Unit) { onDispose { commit() } }
    Box(Modifier.at(x, y).size(w.dp, 56.dp).key(fill = p.s1), contentAlignment = Alignment.CenterStart) {
        if (text.isEmpty()) Txt(hint, 20, 26, p.dim, Modifier.padding(start = 22.dp))
        BasicTextField(
            // an empty box is mid-edit, not a new setting: only non-blank text is stored
            value = text, onValueChange = { v -> text = v.take(maxLen) }, singleLine = true,       // the field itself is capped too: laying out a pasted megabyte on every keystroke froze the UI
            textStyle = TextStyle(color = p.text, fontSize = 20.sp, fontFamily = CockpitFonts.Sans, fontWeight = FontWeight.Medium),
            cursorBrush = SolidColor(p.cyan),
            keyboardOptions = KeyboardOptions(keyboardType = if (number) KeyboardType.Number else KeyboardType.Uri, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { commit() }),
            modifier = Modifier.padding(horizontal = 22.dp).width((w - 44).dp),
        )
    }
}

@Composable
private fun AboutPage(s: Settings, set: ((Settings) -> Settings) -> Unit) {
    val p = LocalPalette.current
    val ctx = LocalContext.current
    val info = remember { appInfo(ctx) }
    SettingRow(X, Y0, "Version") { Txt(info, 21, 26, p.text, weight = FontWeight.SemiBold) }
    // a copy of everything, to take from the phone to the car (backlog 13)
    CopyRows(Y0 + 72)
    val access = if (s.carData) "Only reads the car, never changes it" else "Not read. Speed comes from the GPS"
    SettingRow(X, Y0 + 216, "Vehicle access", last = true) { Txt(access, 19, 24, p.dim) }
    // the font credit joins the trademark note: with the copy rows a row of its own pushed the developer rows off the card
    Para(
        "Font: Fira Sans, SIL Open Font License 1.1. Ford and the Blue Oval are trademarks of Ford Motor Company. This is an " +
            "independent, non-commercial personal project, not affiliated with or endorsed by Ford.",
        18, 26, p.dim, 708, Modifier.at(X, Y0 + 300),
    )
    // how smooth the last minute of use was (backlog 19), read as the page opens: its own frames are never the answer
    SmoothRows(remember { Smoothness.read() }, Y0 + SMOOTH_Y)
    // the frame-time overlay is for whoever develops the app: debug builds only, under its own heading
    if (BuildConfig.DEBUG) DeveloperGroup(s, set, Y0 + DEV_Y)
}

/** "Smooth: 99 of 100 frames under 8 ms", the minute's median and 99th percentile, the slowest screen, and this screen's limit. */
@Composable
private fun SmoothRows(r: Smoothness.Report, y: Int) = Box(Modifier.fillMaxSize()) {
    val p = LocalPalette.current
    Txt("Smoothness", 21, 26, p.text, Modifier.at(X, y), weight = FontWeight.SemiBold)
    Para(r.headline(), 19, 24, if (r.enough) p.text else p.dim, 708, Modifier.at(X, y + 30))
    val more = listOfNotNull(r.detail(), r.limit()).joinToString(". ")
    if (more.isNotEmpty()) Para(more, 17, 22, p.dim, 708, Modifier.at(X, y + 58))
}

@Composable
private fun DeveloperGroup(s: Settings, set: ((Settings) -> Settings) -> Unit, y: Int) = Box(Modifier.fillMaxSize()) {
    val p = LocalPalette.current
    val perf by Perf.summary.collectAsState()
    val gate = if (perf.count == 0) "" else ": p50 %.1f, p99 %.1f ms now".format(perf.p50, perf.p99)
    Txt("Developer (debug build)", 18, 22, p.dim, Modifier.at(X, y))
    SettingToggle(X, y + 22, "Frame-time overlay", s.perfOverlay, { set { it.copy(perfOverlay = !it.perfOverlay) } },
        help = "Live verdict on every screen$gate", last = true)
}

private fun appInfo(ctx: Context): String =
    try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName.orEmpty() } catch (_: Exception) { "" }
