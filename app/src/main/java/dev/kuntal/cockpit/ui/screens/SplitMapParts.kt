package dev.kuntal.cockpit.ui.screens

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.kuntal.cockpit.data.Destination
import dev.kuntal.cockpit.data.GeoFix
import dev.kuntal.cockpit.data.LaneSpot
import dev.kuntal.cockpit.data.MapMath
import dev.kuntal.cockpit.data.NetFail
import dev.kuntal.cockpit.data.PlaceSearch
import dev.kuntal.cockpit.data.RouteWords
import dev.kuntal.cockpit.data.SaveHere
import dev.kuntal.cockpit.data.SaveWait
import dev.kuntal.cockpit.data.SavedKind
import dev.kuntal.cockpit.data.SavedPlaces
import dev.kuntal.cockpit.data.SpeedUnit
import dev.kuntal.cockpit.data.Turn
import dev.kuntal.cockpit.ui.components.Ic
import kotlin.math.roundToInt
import dev.kuntal.cockpit.ui.components.Icon
import dev.kuntal.cockpit.ui.components.PillBtn
import dev.kuntal.cockpit.ui.components.Txt
import dev.kuntal.cockpit.ui.components.at
import dev.kuntal.cockpit.ui.components.card
import dev.kuntal.cockpit.ui.components.key
import dev.kuntal.cockpit.ui.components.tap
import dev.kuntal.cockpit.ui.theme.CockpitFonts
import dev.kuntal.cockpit.ui.theme.LocalPalette
import dev.kuntal.cockpit.ui.theme.LocalSettings
import kotlin.math.cos
import kotlin.math.sin

/** The manoeuvre's arrow, drawn: a stem coming up from below and a head turned by the turn's angle. */
@Composable
fun TurnArrow(turn: Turn, color: Color, modifier: Modifier = Modifier) {
    if (turn == Turn.Arrive) { Icon(Ic.Flag, 80, color, modifier); return }
    Canvas(modifier) {
        val w = size.minDimension
        val stroke = Stroke(w * ARROW_STROKE, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val base = Offset(w * HALF, w * ARROW_BASE)
        val knee = Offset(w * HALF, w * ARROW_KNEE)
        when (turn) {
            Turn.UTurn -> {
                val p = Path().apply {
                    moveTo(w * U_UP, base.y); lineTo(w * U_UP, w * U_TOP)
                    quadraticTo(w * U_UP, w * U_ARC, w * HALF, w * U_ARC)
                    quadraticTo(w * U_DOWN, w * U_ARC, w * U_DOWN, w * U_TOP); lineTo(w * U_DOWN, w * U_END)
                }
                drawPath(p, color, style = stroke)
                head(Offset(uTurnHeadX(w), w * U_END), 180.0, w, color, stroke)
            }
            Turn.Roundabout -> {
                drawCircle(color, w * RING_R, Offset(w * HALF, w * RING_Y), style = stroke)
                drawLine(color, base, Offset(w * HALF, w * RING_Y + w * RING_R), stroke.width, StrokeCap.Round)
                val out = angle(Turn.Right)
                val from = Offset(w * HALF + (w * RING_R * sin(Math.toRadians(out))).toFloat(), w * RING_Y - (w * RING_R * cos(Math.toRadians(out))).toFloat())
                val tip = Offset(from.x + w * LIMB * HALF, from.y - w * LIMB * HALF)
                drawLine(color, from, tip, stroke.width, StrokeCap.Round)
                head(tip, 45.0, w, color, stroke)
            }
            else -> {
                val deg = angle(turn)
                val r = Math.toRadians(deg)
                val tip = Offset(knee.x + (w * LIMB * sin(r)).toFloat(), knee.y - (w * LIMB * cos(r)).toFloat())
                val p = Path().apply { moveTo(base.x, base.y); lineTo(knee.x, knee.y); lineTo(tip.x, tip.y) }
                drawPath(p, color, style = stroke)
                head(tip, deg, w, color, stroke)
            }
        }
    }
}

private fun angle(t: Turn): Double = when (t) {
    Turn.SlightLeft -> -45.0
    Turn.Left -> -90.0
    Turn.SharpLeft -> -135.0
    Turn.SlightRight -> 45.0
    Turn.Right -> 90.0
    Turn.SharpRight -> 135.0
    else -> 0.0
}

/** An open arrow head at [tip] pointing along [deg] (0 = up, clockwise). */
private fun DrawScope.head(tip: Offset, deg: Double, w: Float, color: Color, stroke: Stroke) {
    val r = Math.toRadians(deg)
    for (side in listOf(-1, 1)) {
        val a = r + Math.PI + side * Math.toRadians(HEAD_DEG)
        drawLine(color, tip, Offset(tip.x + (w * HEAD_LEN * sin(a)).toFloat(), tip.y - (w * HEAD_LEN * cos(a)).toFloat()), stroke.width, StrokeCap.Round)
    }
}

private const val ARROW_STROKE = 0.1f
private const val HALF = 0.5f
private const val ARROW_BASE = 0.84f
private const val ARROW_KNEE = 0.44f
private const val LIMB = 0.36f
private const val HEAD_LEN = 0.2f
private const val HEAD_DEG = 40.0
/** India drives on the left: a U-turn is made at the median, to the right. Not read from the router (night review M20). */
private const val LEFT_HAND_TRAFFIC = true
private val U_UP = if (LEFT_HAND_TRAFFIC) 0.3f else 0.66f        // the stem the car drives up
private val U_DOWN = if (LEFT_HAND_TRAFFIC) 0.66f else 0.3f      // and the way it comes back, with the head

/** Where the U-turn arrow's head is across a [w]-wide icon: the right half, where the car comes back on a left-hand road. */
internal fun uTurnHeadX(w: Float): Float = w * U_DOWN
private const val U_TOP = 0.36f
private const val U_ARC = 0.1f
private const val U_END = 0.7f
private const val RING_R = 0.16f
private const val RING_Y = 0.42f

/** An indeterminate progress arc: something is on its way. */
@Composable
fun Spinner(color: Color, modifier: Modifier = Modifier) {
    val spin = remember { Animatable(0f) }
    LaunchedEffect(Unit) { spin.animateTo(360f, infiniteRepeatable(tween(SPIN_MS, easing = LinearEasing))) }
    // Turned in the layer (read at draw time): the arc itself is drawn once, nothing recomposes per frame.
    Canvas(modifier.graphicsLayer { rotationZ = spin.value }) {
        val w = size.minDimension
        drawArc(color, 0f, SPIN_SWEEP, false, style = Stroke(w * ARROW_STROKE, cap = StrokeCap.Round))
    }
}

private const val SPIN_MS = 900
private const val SPIN_SWEEP = 270f

/**
 * Finding a place: a search field, then the places found (or the recent ones while the field is empty). Typing is off while the car
 * moves (a driver must not type), by the speed the map shows, as in every other search field: the keyboard goes away, recent places
 * stay one tap away, and Meg can be asked instead ([askDestination]).
 */
@Composable
fun SearchPanel(
    m: SplitMap, fix: GeoFix?, askDestination: () -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier, startSetting: SavedKind? = null,
) {
    val nav = m.nav
    val search by nav.search.collectAsStateWithLifecycle()
    val recents by nav.recents.collectAsStateWithLifecycle()
    val saved by nav.saved.collectAsStateWithLifecycle()
    // Choosing a place for Home or Work: a row then saves it instead of driving to it
    // [startSetting]: opened by Home's "Go home" with no Home saved, so a tapped place is saved as Home (it used to start a drive)
    var setting by rememberSaveable { mutableStateOf(startSetting) }
    var query by rememberSaveable { mutableStateOf(search.query) }
    // A search started elsewhere (Meg, a retry) takes over the field, so its results show: a half-typed word left there would hide
    // them (results only show for the words in the field). The driver's own search is already the field's words and changes nothing.
    LaunchedEffect(search.query) { if (search.query.isNotEmpty() && search.query != query.trim()) query = search.query }
    // the adapter's speed, else the GPS's while it is fresh: a tunnel does not unlock the keyboard, a basement does (drive finding 8)
    val driving = rememberTypingLocked(m.speed, m.speedChanges)
    val keyboard = LocalSoftwareKeyboardController.current
    fun close() { keyboard?.hide(); nav.clearSearch(); onClose() }
    fun pick(d: Destination) { keyboard?.hide(); nav.go(d); onClose() }
    fun tapRow(d: Destination) { val k = setting; if (k == null) pick(d) else { nav.save(k, d); setting = null } }
    Box(modifier.at(16, 16).size(CARD_W.dp, (H - 32).dp).card()) {
        SearchField(query, driving, { query = it }, { query = ""; nav.clearSearch() }) { keyboard?.hide(); nav.find(query) }
        RoundClose("Close search", ::close, Modifier.at(CARD_W - 20 - BTN, 24))
        val k = setting
        if (k == null) SavedRow(saved, ::pick) { setting = it }
        else SettingBanner(k, saved[k] != null, { nav.save(k, null); setting = null }, { d -> nav.saveHere(k, replace = true, done = d) }) { setting = null }
        AskMegRow(askDestination)
        SearchBody(search, recents, query, fix, LIST_Y, ::tapRow) { nav.find(query) }
    }
}

/**
 * The field, with Clear and Search once something is typed. While [driving] it is read-only and the keyboard is away
 * ([rememberTypingLocked]). The keyboard comes up by itself once, on opening the search parked: slowing down in traffic must not
 * raise it over the map.
 */
@Composable
private fun SearchField(query: String, driving: Boolean, edit: (String) -> Unit, clear: () -> Unit, submit: () -> Unit) {
    val p = LocalPalette.current
    val focus = remember { FocusRequester() }
    fun go() { if (query.isNotBlank() && !driving) submit() }
    LaunchedEffect(Unit) { if (!driving) runCatching { focus.requestFocus() } }
    Row(
        Modifier.at(20, 20).size((CARD_W - 40 - BTN - 12).dp, 64.dp).key(fill = if (driving) p.s1 else p.s2, border = p.hair)
            .padding(start = 20.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(Ic.Search, 26, if (driving) p.dim else p.cyan)
        Box(Modifier.weight(1f)) {
            if (query.isEmpty()) Txt(if (driving) "Pull over to type" else "Search a place or address", 22, 28, p.dim, maxLines = 1)
            BasicTextField(
                value = query, onValueChange = { edit(it.take(MAX_QUERY)) }, singleLine = true, readOnly = driving,
                textStyle = TextStyle(color = p.text, fontSize = 22.sp, fontFamily = CockpitFonts.Sans, fontWeight = FontWeight.Medium),
                cursorBrush = SolidColor(p.cyan), modifier = Modifier.fillMaxWidth().noFocusWhile(driving).focusRequester(focus),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { go() }),
            )
        }
        if (query.isNotEmpty() && !driving) {
            Box(Modifier.size(48.dp).tap(clear), contentAlignment = Alignment.Center) { Icon(Ic.Close, 20, p.dim) }
            Box(Modifier.size(112.dp, BTN.dp).key(fill = p.accent).tap(::go), contentAlignment = Alignment.Center) {
                Txt("Search", 20, 24, p.onAccent, weight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun RoundClose(label: String, onTap: () -> Unit, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    Box(
        modifier.size(BTN.dp).key(fill = p.sky.copy(alpha = .14f), border = p.hair).tap(onTap).semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { Icon(Ic.Close, 24, p.text) }
}

/** Meg instead of the keyboard: the way while driving, and a shortcut when parked. */
@Composable
private fun AskMegRow(askDestination: () -> Unit) {
    val p = LocalPalette.current
    Row(
        Modifier.at(20, MEG_Y).size((CARD_W - 40).dp, BTN.dp).key(fill = p.accent.copy(alpha = .16f), border = p.accent.copy(alpha = .4f))
            .tap(askDestination).padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Ic.Mic, 24, p.cyan)
        Txt("Set destination with Meg", 20, 24, p.text, weight = FontWeight.SemiBold, maxLines = 1)
    }
}

/** Home and Work, one tap to drive there; "Set home" / "Set work" the first time; Edit beside a saved one (replace or remove). */
@Composable
private fun SavedRow(saved: SavedPlaces, go: (Destination) -> Unit, set: (SavedKind) -> Unit) {
    SavedKind.entries.forEachIndexed { i, kind ->
        val x = 20 + i * (HALF_W + 12)
        val place = saved[kind]
        if (place == null) {
            PillBtn(x, SAVED_Y, HALF_W, "Set ${kind.label.lowercase()}", { set(kind) }, h = BTN, ic = Ic.Plus, size = 20)
        } else {
            SavedPill(kind, place, x) { go(place) }
            PillBtn(x + HALF_W - EDIT_W, SAVED_Y, EDIT_W, "Edit", { set(kind) }, h = BTN, size = 18)
        }
    }
}

@Composable
private fun SavedPill(kind: SavedKind, place: Destination, x: Int, y: Int = SAVED_Y, w: Int = HALF_W - EDIT_W - 8, onTap: () -> Unit) {
    val p = LocalPalette.current
    Row(
        Modifier.at(x, y).size(w.dp, BTN.dp).key(fill = p.s2, border = p.hair)
            .tap(enabled = true, label = "Drive to ${kind.label}", onClick = onTap).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(if (kind == SavedKind.Home) Ic.Home else Ic.Flag, 22, p.cyan)
        Column {
            Txt(kind.label, 18, 20, p.text, weight = FontWeight.SemiBold, maxLines = 1)
            Txt(place.name, 18, 20, p.dim, maxLines = 1)          // 18: the 14 sp name was under the floor a driver can read
        }
    }
}

/**
 * Home and Work on the idle map itself, one tap each (night review M9): the daily drive took three taps inside the search. Only the
 * saved ones; nothing when neither is saved. Gives back the height it took (0 when none), for what goes under it.
 */
@Composable
fun savedQuick(saved: SavedPlaces, go: (Destination) -> Unit, y: Int): Int {
    val shown = SavedKind.entries.mapNotNull { k -> saved[k]?.let { k to it } }
    if (shown.isEmpty()) return 0
    val w = (CARD_W - (shown.size - 1) * 12) / shown.size
    shown.forEachIndexed { i, (kind, place) -> SavedPill(kind, place, 16 + i * (w + 12), y, w) { go(place) } }
    return BTN + 8
}

/**
 * Choosing a place for [kind]: what to do, "Here" (where the car stands, [here]), Remove when one is saved, and Cancel. Edit was the
 * driver's choice to replace it, so Here replaces without asking again. When the position cannot be saved, the line says why.
 */
@Composable
private fun SettingBanner(kind: SavedKind, has: Boolean, remove: () -> Unit, here: ((SaveHere) -> Unit) -> SaveWait, close: () -> Unit) {
    val p = LocalPalette.current
    var why by remember(kind) { mutableStateOf<String?>(null) }
    // a wait for the GPS goes with the banner: closed, or another kind chosen, nothing is saved and the GPS rests again
    var wait by remember(kind) { mutableStateOf<SaveWait?>(null) }
    DisposableEffect(kind) { onDispose { wait?.cancel() } }
    val closeNow by rememberUpdatedState(close)        // the answer may come seconds later: the banner's close as it is then
    fun saveHere() {
        wait?.cancel()
        val w = here { r -> wait = null; if (r is SaveHere.Saved) closeNow() else why = hereWhy(r) }
        if (w.waiting) { wait = w; why = FINDING }
    }
    val buttons = if (has) 3 else 2
    val textW = CARD_W - 40 - buttons * (BANNER_BTN_W + 12)
    Txt(
        why ?: if (has) "Tap a place below, or Here" else "${kind.label} isn't saved yet: tap a place, or Here", 19, 24, if (why != null) p.warn else p.text,
        Modifier.at(28, SAVED_Y + 4).width(textW.dp), weight = FontWeight.SemiBold, maxLines = 2,
    )
    var x = CARD_W - 20 - BANNER_BTN_W
    PillBtn(x, SAVED_Y, BANNER_BTN_W, "Cancel", close, h = BTN, size = 19)
    if (has) { x -= BANNER_BTN_W + 12; PillBtn(x, SAVED_Y, BANNER_BTN_W, "Remove", remove, h = BTN, size = 19) }
    x -= BANNER_BTN_W + 12
    PillBtn(x, SAVED_Y, BANNER_BTN_W, "Here", ::saveHere, h = BTN, size = 19)
}

/**
 * The lanes of the junction ahead, left to right, under the turn (item 18): the ones the route can take bright, the others faint.
 * A lane with two arrows (straight and right) shows both. Inside the turn card, from [y], clear of the turn's words.
 */
@Composable
fun LaneRow(spot: LaneSpot, y: Int, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    Row(modifier.at(24, y), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        spot.lanes.forEach { lane ->
            val ink = if (lane.take) p.text else p.dim.copy(alpha = .45f)
            Box(
                Modifier.size(LANE_W.dp, LANE_W.dp).key(fill = if (lane.take) p.s3 else p.s1, border = p.hair)
                    .semantics { contentDescription = (if (lane.take) "Lane: " else "Other lane: ") + lane.arrows.joinToString(" or ") },
                contentAlignment = Alignment.Center,
            ) {
                val turns = lane.arrows.mapNotNull(::laneTurn).ifEmpty { listOf(Turn.Straight) }      // "none": a lane with no arrow painted
                turns.forEach { TurnArrow(it, ink, Modifier.size(LANE_ARROW.dp)) }
            }
        }
    }
}

/** OSRM's lane arrow as ours; one we do not draw ("merge to left") is left out rather than drawn as something else. */
internal fun laneTurn(arrow: String): Turn? = when (arrow) {
    "straight" -> Turn.Straight
    "left" -> Turn.Left
    "slight left" -> Turn.SlightLeft
    "sharp left" -> Turn.SharpLeft
    "right" -> Turn.Right
    "slight right" -> Turn.SlightRight
    "sharp right" -> Turn.SharpRight
    "uturn" -> Turn.UTurn
    else -> null
}

private const val LANE_W = 44
private const val LANE_ARROW = 30

/** While the GPS is woken to find where the car stands. */
internal const val FINDING = "One moment, finding where we are"

/** Why where the car stands was not saved, in words for the banner. */
internal fun hereWhy(r: SaveHere): String = when (r) {
    SaveHere.NoFix -> "No position yet: is location on?"
    SaveHere.Stale -> "The position is old: wait for the GPS"
    is SaveHere.Rough -> "Only within ${r.accuracyM.roundToInt()} m: wait a moment"
    is SaveHere.Taken -> "${r.current.name} is saved there"
    is SaveHere.Saved -> "Saved"
    SaveHere.NotHere -> "This map cannot save places"
    SaveHere.Imprecise -> "Allow precise location for Cockpit in Android's settings"      // waiting would never help (drive 61)
    SaveHere.Moving -> "Home and Work are saved parked, not while driving"
}

@Composable
private fun SearchBody(
    search: PlaceSearch, recents: List<Destination>, query: String, fix: GeoFix?, y: Int, pick: (Destination) -> Unit, retry: () -> Unit,
) {
    val p = LocalPalette.current
    val showResults = search.query.isNotEmpty() && search.query == query.trim()
    val failed = search.failed.takeIf { showResults && search.results.isEmpty() }
    when {
        showResults && search.busy -> Row(Modifier.at(40, y + 8), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Spinner(p.cyan, Modifier.size(24.dp))
            Txt("Searching…", 21, 26, p.dim)
        }
        showResults && search.results.isNotEmpty() -> PlaceList(search.results, fix, y, Ic.Route, pick)
        failed != null -> {
            // without the search the places driven to before are what is left; a place not found is only misspelt
            val old = if (failed == NetFail.NotFound) emptyList() else recents.take(RECENTS_UNDER_FAIL)
            SearchFailed(failed, search.query, y, old.isNotEmpty(), retry)
            if (old.isNotEmpty()) RecentPlaces(old, fix, y + FAILED_H, pick)
        }
        recents.isNotEmpty() -> RecentPlaces(recents, fix, y, pick)
        else -> Txt("Type a place, then Search.", 21, 28, p.dim, Modifier.at(40, y + 8).width((CARD_W - 56).dp), maxLines = 2)
    }
}

@Composable
private fun RecentPlaces(places: List<Destination>, fix: GeoFix?, y: Int, pick: (Destination) -> Unit) {
    Txt("Recent", 18, 22, LocalPalette.current.dim, Modifier.at(40, y), weight = FontWeight.SemiBold)
    PlaceList(places, fix, y + 30, Ic.Clock, pick)
}

/** Why nothing was found; [recents]: places driven to before are listed under it. */
@Composable
private fun SearchFailed(why: NetFail, q: String, y: Int, recents: Boolean, retry: () -> Unit) {
    val p = LocalPalette.current
    val text = when (why) {
        NetFail.NotFound -> "Nothing found for “$q”. Try a fuller name, or add the city."
        NetFail.Offline -> if (recents) "No internet connection. Recent places still work." else "No internet connection. Search needs it."
        NetFail.Server -> "The search service didn't answer."
    }
    Txt(text, 21, 28, p.text, Modifier.at(40, y + 8).width((CARD_W - 56).dp), maxLines = 2)
    if (why != NetFail.NotFound) PillBtn(40, y + 80, 200, "Try again", retry, primary = true)
}

@Composable
private fun PlaceList(places: List<Destination>, fix: GeoFix?, y: Int, ic: Ic, pick: (Destination) -> Unit) {
    val p = LocalPalette.current
    val miles = LocalSettings.current.speedUnit == SpeedUnit.MPH
    val rowW = CARD_W - 40
    places.take(MAX_ROWS).forEachIndexed { i, d ->
        Box(Modifier.at(20, y + i * ROW_PITCH).size(rowW.dp, ROW_H.dp).card(radius = 6.dp, s2 = true).tap { pick(d) }) {
            Icon(ic, 24, p.cyan, Modifier.at(20, 24))
            val textW = rowW - 64 - 120
            Txt(d.name, 21, 26, p.text, Modifier.at(64, 12).width(textW.dp), weight = FontWeight.SemiBold, maxLines = 1)
            Txt(d.detail, 16, 20, p.dim, Modifier.at(64, 40).width(textW.dp), maxLines = 1)
            fix?.let {
                Txt(
                    RouteWords.distance(MapMath.distanceM(it.at, d.at), miles), 18, 22, p.dim,
                    Modifier.at(rowW - 24 - 100, 25).width(100.dp), align = TextAlign.End, maxLines = 1,
                )
            }
        }
    }
}

/**
 * The stops of the trip, in order from the top, stacked on the left above the speed (item 14): a number, the name, and a 56 px cross
 * that takes that stop off (the route is asked again through the rest). [bottom] is where the last one ends. A column, not a row:
 * three names side by side were cut to two letters, and a row would meet the recentre button.
 */
@Composable
fun StopChips(stops: List<Destination>, remove: (Int) -> Unit, bottom: Int, modifier: Modifier = Modifier) {
    if (stops.isEmpty()) return
    val p = LocalPalette.current
    stops.forEachIndexed { i, d ->
        val y = bottom - BTN - (stops.size - 1 - i) * (BTN + STOP_GAP)
        Row(
            modifier.at(16, y).size(STOP_W.dp, BTN.dp).key(fill = p.s1, border = p.hair).padding(start = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(28.dp).key(fill = p.sky.copy(alpha = .22f)), contentAlignment = Alignment.Center) {
                Txt("${i + 1}", 17, 20, p.text, weight = FontWeight.SemiBold)
            }
            // the place's own name, not its address: "Bharat Petroleum, 100 Feet Road, Indiranagar" was cut to "Bharat Petroleum, 10…"
            Txt(stopName(d.name), 18, 22, p.text, Modifier.weight(1f), weight = FontWeight.SemiBold, maxLines = 1)
            Box(
                Modifier.size(BTN.dp).tap(enabled = true, label = "Remove stop ${d.name}") { remove(i) },
                contentAlignment = Alignment.Center,
            ) { Icon(Ic.Close, 22, p.dim) }
        }
    }
}

/** A stop's name on its chip: up to the first comma (the place, without its street and area), else the whole name. */
internal fun stopName(name: String): String = name.substringBefore(',').trim().ifEmpty { name.trim() }

private const val STOP_W = 300
private const val STOP_GAP = 8
private const val MAX_QUERY = 120
private const val MAX_ROWS = 4
private const val RECENTS_UNDER_FAIL = 3          // what fits under the message and its button
private const val FAILED_H = 152
private const val SAVED_Y = 96
private const val MEG_Y = 164
private const val LIST_Y = 236
private const val HALF_W = (CARD_W - 40 - 12) / 2
private const val EDIT_W = 72
private const val BANNER_BTN_W = 132
private const val ROW_H = 72
private const val ROW_PITCH = 80
