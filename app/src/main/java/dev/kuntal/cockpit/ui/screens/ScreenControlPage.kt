package dev.kuntal.cockpit.ui.screens

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.kuntal.cockpit.ScreenAccess
import dev.kuntal.cockpit.data.AppEntry
import dev.kuntal.cockpit.data.AppIndex
import dev.kuntal.cockpit.data.ScreenBlocking
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.data.SpeedNow
import dev.kuntal.cockpit.data.SpeedSource
import dev.kuntal.cockpit.ui.components.Chips
import dev.kuntal.cockpit.ui.components.Ic
import dev.kuntal.cockpit.ui.components.Icon
import dev.kuntal.cockpit.ui.components.Para
import dev.kuntal.cockpit.ui.components.PillBtn
import dev.kuntal.cockpit.ui.components.SettingRow
import dev.kuntal.cockpit.ui.components.SettingToggle
import dev.kuntal.cockpit.ui.components.Txt
import dev.kuntal.cockpit.ui.components.at
import dev.kuntal.cockpit.ui.components.key
import dev.kuntal.cockpit.ui.components.tap
import dev.kuntal.cockpit.ui.theme.CockpitFonts
import dev.kuntal.cockpit.ui.theme.LocalPalette
import dev.kuntal.cockpit.voice.android.AppStarts

/** What Android says about screen control's parts, read when the page opens and each time the driver comes back to it. */
private data class Access(val inBuild: Boolean, val on: Boolean, val listenerInBuild: Boolean, val listenerOn: Boolean)

private fun access(ctx: Context) = Access(
    ScreenAccess.inBuild(ctx), ScreenAccess.enabled(ctx), ScreenAccess.listenerInBuild(ctx), ScreenAccess.listenerEnabled(ctx),
)

/**
 * Settings > Screen control (ADR-0016): whether Android lets Meg read and use other apps (its Accessibility switch for Cockpit, and
 * on Android 13+ "Allow restricted settings" before it), Notification access (what Maps and the music apps show her), the driver's
 * own on/off, "while driving", and the apps she never enters. In a build without the service (the plain phone demo) the page says
 * so and shows no switch that could do nothing.
 */
@Composable
internal fun ScreenControlPage(s: Settings, set: ((Settings) -> Settings) -> Unit) = Box(Modifier.fillMaxSize()) {
    val ctx = LocalContext.current
    var reads by remember { mutableIntStateOf(0) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        var first = true             // adding the observer replays the current resume: the first read is the remember below
        val o = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) { if (first) first = false else reads++ } }
        owner.lifecycle.addObserver(o)
        onDispose { owner.lifecycle.removeObserver(o) }
    }
    val a = remember(reads) { access(ctx) }
    var choosing by rememberSaveable { mutableStateOf(false) }
    when {
        !a.inBuild -> NotInBuild(a)
        choosing -> BlockedList(s.screenBlocked, { pkg, on -> set { it.copy(screenBlocked = if (on) it.screenBlocked + pkg else it.screenBlocked - pkg) } }) {
            choosing = false
        }
        else -> Controls(s, set, a, speedFrom(reads, s.screenWhileMoving)) { choosing = true }
    }
}

private fun open(ctx: Context, i: Intent) { AppStarts.start(ctx, i) }

@Composable
private fun Controls(s: Settings, set: ((Settings) -> Settings) -> Unit, a: Access, speed: SpeedSource, onChoose: () -> Unit) =
    Box(Modifier.fillMaxSize()) {
    val ctx = LocalContext.current
    var y = Y0
    SettingRow(X, y, "Android's Accessibility switch",
        if (a.on) "On: Meg can read and use the app in front" else "Off: switch Cockpit on there for Meg") {
        PillBtn(0, 0, BTN_W, if (a.on) "Open" else "Switch on", { open(ctx, ScreenAccess.accessibilityPage()) }, size = BTN_TEXT)
    }
    y += ROW
    if (!a.on && ScreenAccess.restricted) {
        // Android 13+ greys the switch out for a sideloaded app until this is allowed in the app's info (its ⋮ menu)
        SettingRow(X, y, "Greyed out?", "App info, ⋮ menu > Allow restricted settings first") {
            PillBtn(0, 0, BTN_W, "App info", { open(ctx, ScreenAccess.appInfoPage(ctx)) }, size = BTN_TEXT)
        }
        y += ROW
    }
    if (a.listenerInBuild) {
        val line = if (a.listenerOn) "On: Maps' next turn and what is playing reach Meg" else "Off: Meg can't see Maps' turns or other apps' music"
        SettingRow(X, y, "Notification access", line) {
            PillBtn(0, 0, BTN_W, if (a.listenerOn) "Open" else "Allow", { open(ctx, ScreenAccess.listenerPage()) }, size = BTN_TEXT)
        }
        y += ROW
    }
    SettingToggle(X, y, "Screen control", s.screenControl, { set { it.copy(screenControl = !it.screenControl) } },
        help = if (s.screenControl) SCREEN_ON else SCREEN_OFF)
    y += ROW
    // Parked only goes by the car's speed: where it comes from is said under the switch (team maps' speed picker)
    val moving = if (s.screenWhileMoving) "She asks before anything final, moving or not" else speedLine(speed)
    SettingRow(X, y, "While driving", moving) {
        Chips(listOf(true, false), s.screenWhileMoving, { if (it) "Allowed" else "Parked only" }) { v -> set { it.copy(screenWhileMoving = v) } }
    }
    y += ROW
    SettingRow(X, y, "Blocked apps", blockedLine(s.screenBlocked.size), last = true) {
        PillBtn(0, 0, BTN_W, "Choose", onChoose, size = BTN_TEXT)
    }
    // night round M15: what is sent, said where it is decided, in the page's empty space
    Para(SENT, 18, 24, LocalPalette.current.dim, 708, Modifier.at(X, y + ROW + SENT_GAP))
}

/** Screen control's switch and what it sends (night round M15, M37). */
internal const val SCREEN_ON = "When you ask, that app's screen goes to her chat model"
internal const val SCREEN_OFF = "Off: she reads no other app"
internal const val SENT = "She sends the words on that screen, and sometimes a picture of it, to OpenRouter. Password fields and " +
    "blocked apps are never sent. To keep an app private, block it."
private const val SENT_GAP = 16

/** Where the speed comes from now, read again on each new GPS fix and each return to the page; only while parked only is chosen. */
@Composable
private fun speedFrom(reads: Int, whileMoving: Boolean): SpeedSource {
    val fixes by SpeedNow.changes.collectAsState()
    return remember(fixes, reads, whileMoving) { if (whileMoving) SpeedSource.NONE else SpeedNow.read().source }
}

private fun speedLine(src: SpeedSource) = "Speed from: " + when (src) {
    SpeedSource.CAR -> "car adapter"
    SpeedSource.GPS -> "GPS"
    SpeedSource.SIMULATED -> "simulator (demo)"
    SpeedSource.NONE -> "unknown, so she won't start (allow location)"
}

private fun blockedLine(n: Int) = when (n) {
    0 -> "None: she may enter any app"
    1 -> "1 app she never reads or touches"
    else -> "$n apps she never reads or touches"
}

/** The plain phone demo: no accessibility service, no notification listener. Said once, with nothing to switch that would do nothing. */
@Composable
private fun NotInBuild(a: Access) = Box(Modifier.fillMaxSize()) {
    val p = LocalPalette.current
    Para(
        "Screen control comes with the -media build of the demo and with the head-unit builds. This build has no accessibility " +
            "service, so Meg cannot read or use other apps here.",
        19, 26, p.text, 708, Modifier.at(X, Y0),
    )
    if (!a.listenerInBuild) {
        Para("Notification access (Maps' next turn and other apps' music for Meg) is in the -media build too.", 18, 24, p.dim, 708,
            Modifier.at(X, Y0 + NOTE_Y))
    }
}

/**
 * The apps she stays out of: every installed app with a tick box, ticked ones first, and a search. A blocked app that is not installed
 * (a default, or one removed since) is listed too, so it can be unticked.
 */
@Composable
private fun BlockedList(blocked: Set<String>, onTick: (String, Boolean) -> Unit, onClose: () -> Unit) = Box(Modifier.fillMaxSize()) {
    val p = LocalPalette.current
    val installed by rememberInstalledApps()
    var query by rememberSaveable { mutableStateOf("") }
    val apps = installed.orEmpty()
    // the order is fixed when the list opens: a row that jumped to the top under the driver's finger would be untickable
    val order = remember(apps) { blocked }
    val index = remember(apps, order) {                       // sorted and prepared once per list, not for every letter typed
        val missing = order.filter { pkg -> apps.none { it.pkg == pkg } }.map { AppEntry(ScreenBlocking.name(it, apps), it, "") }
        AppIndex.Search(apps.distinctBy { it.pkg } + missing)
    }
    val rows = remember(index, query) { index.filter(query).sortedBy { it.pkg !in order } }
    PillBtn(X, Y0 - 4, DONE_W, "Done", onClose, size = BTN_TEXT, ic = Ic.Chevl)
    SearchBox(query) { query = AppIndex.clampQuery(it) }
    Txt("${blocked.size} blocked", 18, 22, p.dim, Modifier.at(X + 708 - COUNT_W, Y0 + 13).width(COUNT_W.dp),
        align = androidx.compose.ui.text.style.TextAlign.End)
    if (installed == null) {
        Txt("Loading apps\u2026", 19, 24, p.dim, Modifier.at(X, LIST_Y + 8))
        return@Box
    }
    LazyColumn(Modifier.at(X, LIST_Y).size(708.dp, LIST_H.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        items(rows, key = { it.pkg }) { app -> TickRow(app.label, app.pkg in blocked) { onTick(app.pkg, app.pkg !in blocked) } }
    }
}

@Composable
private fun SearchBox(query: String, onQuery: (String) -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.at(X + DONE_W + 12, Y0 - 4).size(SEARCH_W.dp, 56.dp).key(fill = p.s1), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(18.dp)); Icon(Ic.Search, 22, p.dim); Box(Modifier.width(10.dp))
        Box(Modifier.width((SEARCH_W - 70).dp)) {
            if (query.isEmpty()) Txt("Search apps", 19, 24, p.dim)
            BasicTextField(
                value = query, onValueChange = onQuery, singleLine = true, cursorBrush = SolidColor(p.cyan), modifier = Modifier.fillMaxWidth(),
                textStyle = TextStyle(color = p.text, fontSize = 19.sp, fontFamily = CockpitFonts.Sans, fontWeight = FontWeight.Medium),
            )
        }
    }
}

@Composable
private fun TickRow(label: String, on: Boolean, onClick: () -> Unit) {
    val p = LocalPalette.current
    Row(
        Modifier.fillMaxWidth().height(TICK_ROW.dp).key(fill = p.sky.copy(alpha = .08f)).tap(onClick).padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(
            Modifier.size(28.dp).background(if (on) p.text else p.s1, BOX_SHAPE).border(2.dp, if (on) p.text else p.hair, BOX_SHAPE),
            contentAlignment = Alignment.Center,
        ) { if (on) Icon(Ic.Check, 20, p.bg) }
        Txt(label, 20, 24, p.text, Modifier.weight(1f), weight = FontWeight.SemiBold, maxLines = 1)
        if (on) Txt("Blocked", 17, 21, p.dim)
    }
}

private const val X = 412
private const val Y0 = 150
private const val ROW = 72
private const val BTN_W = 200
private const val BTN_TEXT = 19
private const val NOTE_Y = 92
private const val DONE_W = 140
private const val SEARCH_W = 380
private const val COUNT_W = 150
private const val LIST_Y = Y0 + 66
private const val LIST_H = 776 - 16 - LIST_Y
private const val TICK_ROW = 56
private val BOX_SHAPE = RoundedCornerShape(7.dp)
