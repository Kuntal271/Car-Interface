package dev.kuntal.cockpit.ui.screens

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.kuntal.cockpit.data.AreaState
import dev.kuntal.cockpit.data.DriveTimeBook
import dev.kuntal.cockpit.data.GeoFix
import dev.kuntal.cockpit.data.KeepAsk
import dev.kuntal.cockpit.data.NavGuide
import dev.kuntal.cockpit.data.NavState
import dev.kuntal.cockpit.data.OfflineArea
import dev.kuntal.cockpit.data.OfflineHub
import dev.kuntal.cockpit.data.OfflineKeeper
import dev.kuntal.cockpit.data.OfflineWords
import dev.kuntal.cockpit.ui.components.Ic
import dev.kuntal.cockpit.ui.components.Icon
import dev.kuntal.cockpit.ui.components.PillBtn
import dev.kuntal.cockpit.ui.components.Txt
import dev.kuntal.cockpit.ui.components.at
import dev.kuntal.cockpit.ui.components.card
import dev.kuntal.cockpit.ui.components.key
import dev.kuntal.cockpit.ui.components.tap
import dev.kuntal.cockpit.ui.theme.LocalPalette
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * "Keep this area" on the map's own controls (backlog 17): a tap says the size first (or why not, and what would fit), a yes starts
 * the download, and the button then shows its progress. Only with no route on: the trip bar has the row then. The card it asks in sits
 * under the top buttons, clear of the car and the speed, and goes as soon as it is answered; nothing stays over the map or Meg.
 */
@Composable
internal fun KeepAreaControl(located: Boolean, fix: GeoFix?, nav: NavState, google: NavGuide?) {
    val show = located && fix != null && nav == NavState.Idle && google == null
    val keeper = remember { OfflineHub.keeper() } ?: return
    val areas by keeper.areas.collectAsState()
    var asked by remember { mutableStateOf<KeepAsk?>(null) }
    if (!show) return
    val running = areas.firstOrNull { it.state == AreaState.Downloading || it.state == AreaState.Waiting }
    val label = running?.let { if (it.state == AreaState.Waiting) "Waiting: ${it.percent}%" else "Keeping: ${it.percent}%" } ?: "Keep this area"
    PillBtn(KEEP_X, KEEP_Y, KEEP_W, label, { if (running == null) asked = keeper.ask(OfflineHub.shown()) }, h = BTN, ic = Ic.Storage, size = 19)
    asked?.let { a -> KeepCard(keeper, a) { asked = null } }
}

@Composable
private fun KeepCard(keeper: OfflineKeeper, a: KeepAsk, close: () -> Unit) {
    val p = LocalPalette.current
    Box(Modifier.at(ASK_X, ASK_Y).size(ASK_W.dp, ASK_H.dp).card()) {
        val says = when (a) { is KeepAsk.Confirm -> a.says; is KeepAsk.Refused -> a.says }
        Txt(says, 19, 24, p.text, Modifier.at(20, 16).width((ASK_W - 40).dp), maxLines = 3)
        when (a) {
            is KeepAsk.Confirm -> {
                val yes = { keeper.keep(a, OfflineWords.name(System.currentTimeMillis(), ZoneId.systemDefault())); close() }
                PillBtn(20, ASK_H - 72, 200, if (a.mobile) "Use mobile data" else "Keep it", yes, primary = true)
                PillBtn(232, ASK_H - 72, 160, "Not now", close)
            }
            is KeepAsk.Refused -> PillBtn(20, ASK_H - 72, 160, "OK", close)
        }
    }
}

/**
 * Settings > Maps: first what the map learned from the driver's own drives (arrival times, with a two-tap Forget), then each kept area
 * with its size and date, its progress, and Delete (two taps) or Resume.
 */
@Composable
internal fun OfflineMapsPage(
    s: dev.kuntal.cockpit.data.Settings = dev.kuntal.cockpit.data.Settings(),
    set: ((dev.kuntal.cockpit.data.Settings) -> dev.kuntal.cockpit.data.Settings) -> Unit = {},
) = Box(Modifier.fillMaxSize()) {
    val p = LocalPalette.current
    // the spoken directions' language: the driver's own (as they last spoke to Meg), or always one; the arrows on screen stay English
    Txt("Directions", 21, 26, p.text, Modifier.at(PAGE_X, DIRECTIONS_Y + 8), weight = FontWeight.SemiBold)
    Txt("Spoken turns; English without a Hindi voice", 18, 22, p.dim, Modifier.at(PAGE_X, DIRECTIONS_Y + 38).width(260.dp), maxLines = 2)
    dev.kuntal.cockpit.data.DirectionsLang.entries.forEachIndexed { i, v ->
        PillBtn(PAGE_X + LANG_X + i * (LANG_W + 8), DIRECTIONS_Y + 8, LANG_W, v.label, { set { it.copy(directions = v) } },
            h = 52, size = 19, primary = s.directions == v)
    }
    LearnedRows()
    val keeper = remember { OfflineHub.keeper() }
    if (keeper == null) {
        Txt(
            "Kept map areas need the map engine, which this device cannot run.", 20, 26, p.dim,
            Modifier.at(PAGE_X, AREAS_Y + 10).width(PAGE_W.dp), maxLines = 2,
        )
        return@Box
    }
    val areas by keeper.areas.collectAsState()
    Txt("Areas kept for driving without signal. Keep one from the map: \"Keep this area\".", 19, 24, p.dim,
        Modifier.at(PAGE_X, AREAS_Y).width(PAGE_W.dp), maxLines = 2)
    if (areas.isEmpty()) { Txt("Nothing kept yet.", 21, 26, p.text, Modifier.at(PAGE_X, AREAS_Y + 70)); return@Box }
    var armed by remember { mutableStateOf<Long?>(null) }
    var mobileAsked by remember { mutableStateOf<Long?>(null) }
    // five rows a page: with more kept, "N more ›" pages on (and "‹ First" back), so every area can be seen and deleted
    var page by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    val pages = (areas.size + MAX_ROWS - 1) / MAX_ROWS
    if (page >= pages) page = 0
    areas.drop(page * MAX_ROWS).take(MAX_ROWS).forEachIndexed { i, a ->
        val resume = {
            if (mobileAsked == a.id) { keeper.resume(a.id, useMobile = true); mobileAsked = null }
            else if (!keeper.resume(a.id)) mobileAsked = a.id          // on mobile data: asked first, never spent unasked
        }
        AreaRow(a, PAGE_Y + ROW_H * i, armed == a.id, mobileAsked == a.id, resume, { keeper.delete(a.id) }) { armed = if (armed == a.id) null else a.id }
    }
    if (pages > 1) {
        val left = areas.size - (page + 1) * MAX_ROWS
        val label = if (left > 0) "$left more \u203A" else "\u2039 First"
        PillBtn(PAGE_X + PAGE_W - MORE_W, PAGE_Y + ROW_H * MAX_ROWS + 8, MORE_W, label, { page = if (left > 0) page + 1 else 0 }, h = 52, size = 19)
    }
}

/** What the map learned from the driver: drive times, then the places driven to (Home and Work, saved by hand, stay). */
@Composable
private fun LearnedRows() {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    ForgetRow(
        TIMES_Y, "Arrival times from your drives", { DriveTimeBook.log.all().size },
        { if (it == 1) "1 drive kept on this unit" else "$it drives kept on this unit" }, "Forget arrival times from your drives",
    ) { DriveTimeBook.wipe() }
    ForgetRow(
        TIMES_Y + ROW_H, "Recent places", { dev.kuntal.cockpit.voice.android.RecentPlaces.count(ctx) },
        { if (it == 1) "1 place driven to, kept on this unit" else "$it places driven to, kept on this unit" }, "Forget recent places",
    ) { dev.kuntal.cockpit.voice.android.RecentPlaces.forget(ctx) }
}

/**
 * One thing learned, how much of it is kept, and Forget: two taps (the first arms it, "Sure?"; it stands down by itself), then it is
 * gone. Kept on this unit only.
 */
@Composable
private fun ForgetRow(y: Int, title: String, count: () -> Int, words: (Int) -> String, what: String, forget: () -> Unit) = Box(Modifier.fillMaxSize()) {
    val p = LocalPalette.current
    var version by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    val kept = remember(version) { count() }
    var armed by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(armed) { if (armed) { kotlinx.coroutines.delay(ARM_MS); armed = false } }
    Txt(title, 21, 26, p.text, Modifier.at(PAGE_X, y + 8).width(460.dp), weight = FontWeight.SemiBold, maxLines = 1)
    Txt(words(kept), 18, 22, p.dim, Modifier.at(PAGE_X, y + 38).width(460.dp), maxLines = 1)
    if (kept > 0) Row(
        Modifier.at(PAGE_X + 590, y + 8).size(118.dp, 52.dp)
            .key(fill = if (armed) p.warn else androidx.compose.ui.graphics.Color.Transparent, border = p.hair)
            .tap { if (armed) { forget(); armed = false; version++ } else armed = true }
            .semantics { contentDescription = what },
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Ic.Trash, 22, if (armed) p.onWarn else p.text)
        Txt(if (armed) "Sure?" else "Forget", 19, 24, if (armed) p.onWarn else p.text, weight = FontWeight.SemiBold)
    }
    Box(Modifier.at(PAGE_X, y + ROW_H - 1).size(PAGE_W.dp, 1.dp).background(p.hairSoft))
}

@Composable
private fun AreaRow(
    a: OfflineArea, y: Int, armed: Boolean, mobileAsked: Boolean, resume: () -> Unit, delete: () -> Unit, arm: () -> Unit,
) = Box(Modifier.fillMaxSize()) {
    val p = LocalPalette.current
    val warn = a.state == AreaState.Failed || a.state == AreaState.FullDisk || a.state == AreaState.TooBig
    Txt(a.name, 21, 26, p.text, Modifier.at(PAGE_X, y + 8).width(420.dp), weight = FontWeight.SemiBold, maxLines = 1)
    Txt(OfflineWords.line(a) + " \u00B7 " + DATE.format(Instant.ofEpochMilli(a.savedMs)), 18, 22, if (warn) p.warn else p.dim,
        Modifier.at(PAGE_X, y + 38).width(460.dp), maxLines = 1)
    // a download stopped by a full storage can go on once room is made, as a paused or failed one can
    val canGoOn = a.state == AreaState.Paused || a.state == AreaState.Failed || a.state == AreaState.FullDisk
    if (canGoOn) PillBtn(PAGE_X + 470, y + 8, 110, if (mobileAsked) "Use data" else "Resume", resume, h = 52, size = 19, primary = mobileAsked)
    Row(
        Modifier.at(PAGE_X + 590, y + 8).size(118.dp, 52.dp).key(fill = if (armed) p.warn else androidx.compose.ui.graphics.Color.Transparent, border = p.hair)
            .tap { if (armed) delete() else arm() }.semantics { contentDescription = "Delete ${a.name}" },
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Ic.Trash, 22, if (armed) p.onWarn else p.text)
        Txt(if (armed) "Sure?" else "Delete", 19, 24, if (armed) p.onWarn else p.text, weight = FontWeight.SemiBold)
    }
    Box(Modifier.at(PAGE_X, y + ROW_H - 1).size(PAGE_W.dp, 1.dp).background(p.hairSoft))
}

private val DATE = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH).withZone(ZoneId.systemDefault())
private const val KEEP_X = 16 + 210 + 12            // beside "Google Maps", clear of the zoom buttons
private const val KEEP_W = 220
private const val KEEP_Y = H - 48 - BTN
private const val ASK_X = 16                         // the speed badge and the car stay in sight while she asks
private const val ASK_W = 520
private const val ASK_H = 168
private const val ASK_Y = 176                        // under the top buttons, above the car (which sits low on the map)
private const val PAGE_X = 412
private const val PAGE_W = 708
private const val DIRECTIONS_Y = 140              // the directions' language first, then the drive times, then the kept areas
private const val TIMES_Y = DIRECTIONS_Y + 84
private const val LANG_X = 272
private const val LANG_W = 140
private const val AREAS_Y = TIMES_Y + 2 * 84 + 12             // under the drive times and the recent places
private const val PAGE_Y = AREAS_Y + 60
private const val ARM_MS = 5_000L
private const val ROW_H = 84
private const val MAX_ROWS = 3                   // with "N more" under them (one page fits the card)
private const val MORE_W = 150
