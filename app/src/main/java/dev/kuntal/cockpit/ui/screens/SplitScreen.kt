package dev.kuntal.cockpit.ui.screens

import dev.kuntal.cockpit.data.SavedKind
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import java.time.ZoneId
import dev.kuntal.cockpit.ui.theme.Radius
import dev.kuntal.cockpit.data.ShownTime
import dev.kuntal.cockpit.data.LaneSpot
import dev.kuntal.cockpit.data.arrivalName
import dev.kuntal.cockpit.data.lanesAhead
import dev.kuntal.cockpit.data.goesThrough
import dev.kuntal.cockpit.data.DriveTimes
import dev.kuntal.cockpit.data.DriveTimeBook
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.kuntal.cockpit.data.Fmt
import dev.kuntal.cockpit.data.Destination
import dev.kuntal.cockpit.data.GeoFix
import dev.kuntal.cockpit.data.LatLon
import dev.kuntal.cockpit.data.MapMath
import dev.kuntal.cockpit.data.MediaSource
import dev.kuntal.cockpit.data.NavGuide
import dev.kuntal.cockpit.data.NavState
import dev.kuntal.cockpit.data.Navigator
import dev.kuntal.cockpit.data.NetFail
import dev.kuntal.cockpit.data.SpeedNow
import dev.kuntal.cockpit.data.SpeedRead
import dev.kuntal.cockpit.data.Route
import dev.kuntal.cockpit.data.RouteProgress
import dev.kuntal.cockpit.data.RouteWords
import dev.kuntal.cockpit.data.SpeedUnit
import dev.kuntal.cockpit.data.Step
import dev.kuntal.cockpit.data.Turn
import dev.kuntal.cockpit.ui.components.Ic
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * The location permission and the GPS, which runs while the map is on screen. [enabled] is Android's own location switch;
 * [openSettings] opens it.
 */
class LocationAccess(
    val allowed: () -> Boolean,
    val ask: () -> Unit,
    val start: () -> Boolean,
    val stop: () -> Unit,
    val enabled: () -> Boolean = { true },
    val openSettings: () -> Unit = {},
)

/** Whether the map has drawn: [Offline] when its style could not be loaded (no signal on a first run) and the sketch stands in. */
enum class MapStatus { Loading, Ready, Offline }

/**
 * Where the map looks, shared by the screen's buttons and the map's own gestures: the zoom, and whether it follows the car ([follow]
 * goes false when the driver drags the map, and Recentre sets it back). [touches] counts the driver's drags, so the map can come
 * back to the car on its own a while after the last one. Lives as long as the app, so the zoom is kept between visits.
 */
@Stable
class MapCamera {
    var zoom by mutableDoubleStateOf(MapMath.DRIVE_ZOOM)
    var follow by mutableStateOf(true)
    var status by mutableStateOf(MapStatus.Loading)
    var touches by mutableIntStateOf(0)
    /** The whole route in view instead of following the car; following comes back by itself after [WHOLE_MS] (SplitScreen). */
    var whole by mutableStateOf(false)

    /** One step of the buttons (or Meg's "zoom out"). The steps are those of the followed car's zoom, so the whole route gives way to it. */
    fun zoomBy(d: Double) {
        if (whole) followAgain()
        zoom = (zoom + d).coerceIn(MapMath.MIN_ZOOM, MapMath.MAX_ZOOM)
    }

    /** Shows the whole route of [nav]; false when no route is being guided (nothing to show). */
    fun showWhole(nav: NavState): Boolean {
        if (nav !is NavState.Guiding) return false
        whole = true
        follow = false
        return true
    }

    /** Back to following the car. */
    fun followAgain() { whole = false; follow = true }
}

/** The map's colours, from the palette: the route, its darker edge, the car and destination, and the sketch's land and streets. */
@Immutable
data class MapInk(val route: Color, val casing: Color, val car: Color, val carEdge: Color, val land: Color, val street: Color)

/**
 * What the map draws: the car, day or night, the part of the route still ahead and the destination, and whether to lean the view
 * forward the way a navigating map does ([tilt]).
 */
@Immutable
data class MapScene(
    val fix: GeoFix?,
    /** The map is drawn dark: at night, and by day in a dark look ([MapInks.darkMap]). */
    val night: Boolean,
    val route: List<LatLon> = emptyList(),
    val destination: LatLon? = null,
    val tilt: Boolean = false,
    /** The stops left on the way, in order (item 14). */
    val stops: List<LatLon> = emptyList(),
    val ink: MapInk,
)

/**
 * The map itself, behind an interface so the screen does not care what draws it: MapLibre (vector tiles, GPU) on the unit, and
 * [SketchMap] where the GPU map cannot run (Robolectric screenshot tests) or has nothing to draw yet (offline on a first run).
 */
@Stable
interface MapSurface {
    @Composable
    fun Map(scene: MapScene, camera: MapCamera, modifier: Modifier)
}

/** What the map side needs: where the car is, Google Maps' next turn (with its arrow image), the map, the GPS, our own navigation. */
class SplitMap(
    val fix: StateFlow<GeoFix?>,
    val guide: StateFlow<NavGuide?>,
    val arrow: StateFlow<Bitmap?>,
    val surface: MapSurface,
    val location: LocationAccess,
    val nav: Navigator,
    val openMaps: () -> Unit,
    val voiceMuted: StateFlow<Boolean> = MutableStateFlow(false),
    val toggleVoice: () -> Unit = {},
    /** The car's speed now (team maps' item 3): the shell's reading, adapter or GPS ([SpeedNow]); the map shows it, large. */
    val speed: () -> SpeedRead = { SpeedNow.read() },
    /** Moves on with every new GPS fix: the speed is read again at once. */
    val speedChanges: StateFlow<Long> = SpeedNow.changes,
    /**
     * The time left as shown, from the router's seconds: stretched by the driver's own drives at this hour when there are enough of
     * them (DriveTimes), marked "from your drives". Never live traffic.
     */
    val shownTime: (Double) -> ShownTime = { s ->
        DriveTimes.shown(s, System.currentTimeMillis(), ZoneId.systemDefault(), DriveTimeBook.log.all(), nav.startedMs)
    },
    /** Google Maps on its traffic layer, beside Cockpit (the map's "Traffic" button); null: no button. Our guidance goes on. */
    val showTraffic: (() -> Unit)? = null,
    /** The directions cannot be spoken (no speech engine on the unit): said under the turn while guided, unless muted. */
    val voiceFailed: StateFlow<Boolean> = MutableStateFlow(false),
) {
    val camera = MapCamera()
}

/**
 * Maps and music side by side, drawn by this app: an open map (OpenStreetMap data) that follows the car, with turn-by-turn either from
 * Google Maps' notification (when Maps navigates, voice included) or from the open router, and a minimal player for YouTube Music.
 * [askDestination] has Meg ask where to (by voice, the way to choose a place while driving). [grantAccess] asks for the notification access the player needs.
 */
@Composable
fun SplitScreen(
    map: SplitMap,
    media: MediaSource?,
    modifier: Modifier = Modifier,
    night: Boolean = false,
    grantAccess: () -> Unit = {},
    askDestination: () -> Unit = {},
    /** Open on the place search (Home's "Go home" with no Home saved yet). */
    startSearching: Boolean = false,
    /** Open on the search choosing this saved place ("Go home" with no Home saved): a tapped place is saved, not driven to. */
    startSetting: SavedKind? = null,
    /** False during a phone call: Meg cannot ask then, so "Set destination" opens the search to type in. */
    canListen: () -> Boolean = { true },
    openMusic: () -> Unit,
) = Box(modifier.fillMaxSize()) {
    Box(Modifier.at(MAP_X, TOP).size(MAP_W.dp, H.dp).card().clip(RoundedCornerShape(Radius.Card.dp))) {
        MapSide(map, night, askDestination, startSearching || startSetting != null, canListen, startSetting)
    }
    Box(Modifier.at(MUSIC_X, TOP).size(MUSIC_W.dp, H.dp).card()) { MusicSide(media, grantAccess, openMusic) }
}

@Composable
private fun MapSide(
    m: SplitMap, night: Boolean, askDestination: () -> Unit, startSearching: Boolean, canListen: () -> Boolean, startSetting: SavedKind? = null,
) = Box(Modifier.fillMaxSize()) {
    val loc = rememberLocation(m.location)
    // A visit starts on the car, wherever the map was left, unless Meg opened it to show the whole route, which ends with the visit.
    LaunchedEffect(Unit) { if (!m.camera.whole) m.camera.follow = true }
    DisposableEffect(m) { onDispose { m.camera.whole = false } }
    val gps by m.fix.collectAsStateWithLifecycle()
    // A fix that is not a place on the earth (a broken GPS, a mock-location app) is no fix: drawn, it would hang the sketch's street
    // grid (a step too small to move a huge number) and throw inside MapLibre.
    val fix = gps?.takeIf { it.at.valid }
    val nav by m.nav.state.collectAsStateWithLifecycle()
    val guide by m.guide.collectAsStateWithLifecycle()
    var searching by remember { mutableStateOf(startSearching) }
    SearchFollowsNav(m.nav, nav) { searching = it }
    val g = guide
    AutoRecentre(m.camera, nav is NavState.Guiding || g != null)
    WholeRouteReturns(m.camera, nav is NavState.Guiding)
    LaunchedEffect(nav is NavState.Guiding) { if (nav is NavState.Guiding && !m.camera.whole) m.camera.follow = true }
    // While Google Maps navigates its card is the one to follow: our line would only disagree with it.
    val stops by (m.nav.stops?.list ?: NO_STOPS).collectAsStateWithLifecycle()
    val scene = scene(fix, if (g != null) NavState.Idle else nav, night, stops)
    m.surface.Map(scene, m.camera, Modifier.fillMaxSize())
    if (sketchStandsIn(m.camera.status, nav is NavState.Guiding)) SketchMap.Map(scene, m.camera, Modifier.fillMaxSize())
    if (searching) SearchPanel(m, fix, askDestination, { searching = false }, startSetting = startSetting)
    else Chrome(m, nav, g, fix, loc, { if (canListen()) askDestination() else searching = true }) { searching = true }
}

/**
 * Whether the sketch lies over the map: without a style to draw (no signal on a first run), and on a guided drive also while the map
 * is still being built, as it is at every visit: the road ahead shows at once, just when the driver looks for the next turn.
 */
internal fun sketchStandsIn(status: MapStatus, guiding: Boolean): Boolean = status == MapStatus.Offline || guiding && status == MapStatus.Loading

/** Whether location is allowed and switched on, checked again each time the screen resumes (the dialog and Settings return so). */
private class LocationState(val allowed: Boolean, val enabled: Boolean)

@Composable
private fun rememberLocation(access: LocationAccess): LocationState {
    var allowed by remember { mutableStateOf(access.allowed()) }
    var enabled by remember { mutableStateOf(access.enabled()) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val o = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME) { allowed = access.allowed(); enabled = access.enabled() }
        }
        lifecycle.addObserver(o)
        onDispose { lifecycle.removeObserver(o) }
    }
    DisposableEffect(allowed) {
        if (allowed) access.start()
        onDispose { access.stop() }
    }
    return LocationState(allowed, enabled)
}

/**
 * The search panel follows the drive: a drive started elsewhere (Meg, by voice) closes it, since it would hide the turn card and End;
 * places found elsewhere (Meg's "find a petrol pump", or a name with several matches) open it, for the driver to pick one.
 */
@Composable
private fun SearchFollowsNav(nav: Navigator, state: NavState, open: (Boolean) -> Unit) {
    val setOpen by rememberUpdatedState(open)
    val goingTo = goingTo(state)
    // Not for the drive already under way when the map opens: "Go home" with no Home saved opens the search over it, to choose one.
    val opening = remember { booleanArrayOf(true) }
    LaunchedEffect(goingTo) {
        if (goingTo != null && !opening[0]) setOpen(false)
        opening[0] = false
    }
    val asked by nav.search.collectAsStateWithLifecycle()
    LaunchedEffect(asked.results) { if (asked.results.isNotEmpty() && goingTo(state) == null) setOpen(true) }
}

/** Everything over the map but the search: buttons, the top card, notes under it, the bottom bar and the location cards. */
@Composable
private fun Chrome(
    m: SplitMap, nav: NavState, g: NavGuide?, fix: GeoFix?, loc: LocationState, askDestination: () -> Unit, search: () -> Unit,
) = Box(Modifier.fillMaxSize()) {
        if (loc.allowed && fix != null) MapButtons(m.camera, true, nav is NavState.Guiding)
        // Google's traffic (no fix: Google Maps opens where it is): over the zoom buttons and Recentre, clear of the trip bar
        m.showTraffic?.let { MapBtn(MAP_W - 16 - BTN, Ic.Traffic, "Traffic in Google Maps", y = BOTTOM_Y - TRAFFIC_ROWS * (BTN + 12), onTap = it) }
        Attribution(m.camera.status)
        val cardH = topCard(m, nav, g, loc.allowed, askDestination, search)
        Notes(m, nav, g, fix, loc.allowed && loc.enabled, 16 + cardH + 8)
        SpeedBadge(m)
        BottomBar(m, nav, fix, g)
        KeepAreaControl(loc.allowed, fix, nav, g)       // kept areas (OfflineMapsUi.kt)
        StopsOnTheWay(m, nav, g)
        if (!loc.allowed) LocationAsk(m.location.ask) else if (!loc.enabled) LocationOff(m.location.openSettings)
    }

/** The stops still ahead on our own trip, above the speed: a touch on a cross takes one off and the route goes through the rest. */
@Composable
private fun StopsOnTheWay(m: SplitMap, nav: NavState, google: NavGuide?) {
    val book = m.nav.stops?.takeIf { google == null && nav is NavState.Guiding } ?: return
    val stops by book.list.collectAsStateWithLifecycle()
    StopChips(stops, book::remove, SPEED_Y - 8)
}

/** The card at the top of the map (Google's turn, our own trip, or "Where to?"); gives back its height, for what goes under it. */
@Composable
private fun topCard(m: SplitMap, nav: NavState, g: NavGuide?, allowed: Boolean, askDestination: () -> Unit, search: () -> Unit): Int = when {
    g != null -> { GoogleTurnCard(g, m.arrow, m.openMaps); TURN_H }
    nav != NavState.Idle -> { NavCard(nav, m); (nav as? NavState.Guiding)?.let(::turnCardH) ?: STATUS_H }
    allowed -> {
        WhereTo(askDestination, search)
        val saved by m.nav.saved.collectAsStateWithLifecycle()
        WHERE_H + savedQuick(saved, m.nav::go, 16 + WHERE_H + 8)
    }
    else -> 0
}

/**
 * Brings the map back to the car ten seconds after the driver last dragged it, while there is a route to follow. The whole route
 * ends by itself, a little later ([WholeRouteReturns]).
 */
@Composable
private fun AutoRecentre(camera: MapCamera, navigating: Boolean) {
    LaunchedEffect(camera.follow, camera.touches, navigating, camera.whole) {
        if (camera.follow || !navigating || camera.whole) return@LaunchedEffect
        delay(RECENTRE_MS)
        camera.follow = true
    }
}

private fun goingTo(s: NavState) = when (s) {
    is NavState.Guiding -> s.route.to
    is NavState.Planning -> s.to
    is NavState.Failed -> s.to
    else -> null
}

/** The scene for this fix and drive: the route is cut at the car, so only the road still ahead is drawn. */
@Composable
private fun scene(fix: GeoFix?, nav: NavState, night: Boolean, stops: List<Destination>): MapScene {
    val p = LocalPalette.current
    val dark = MapInks.darkMap(p, night)                 // a dark look keeps the dark map by day too (night review M8)
    val ink = remember(p, dark) { MapInks.of(p, lightMap = !dark) }
    val route = (nav as? NavState.Guiding)?.route
    val progress = (nav as? NavState.Guiding)?.progress
    val cutter = remember(route) { RoadCutter(route?.points.orEmpty()) }
    val ahead = remember(cutter, progress, fix?.lat, fix?.lon) { ahead(cutter, progress, fix) }
    val dest = when (nav) {
        is NavState.Guiding -> nav.route.to.at
        is NavState.Planning -> nav.to.at
        is NavState.Failed -> nav.to.at
        else -> null
    }
    val via = if (route != null) stops.map { it.at }.filter { it.valid } else emptyList()
    return MapScene(fix, dark, ahead, dest, tilt = route != null, stops = via, ink = ink)
}

private fun ahead(road: RoadCutter, progress: RouteProgress?, fix: GeoFix?): RoadAhead =
    if (progress == null || fix == null || progress.offM > RouteProgress.OFF_ROUTE_M) road.whole else road.at(progress.segment, fix.at)

/**
 * The whole route lasts [WHOLE_MS], then the map follows the car again (a glance, not a mode to forget); a drag ends it where the
 * driver left the map, as any drag does, and so does the end of the route.
 */
@Composable
private fun WholeRouteReturns(camera: MapCamera, guiding: Boolean) {
    LaunchedEffect(camera.whole, guiding) {
        if (!camera.whole) return@LaunchedEffect
        if (!guiding) { camera.followAgain(); return@LaunchedEffect }
        withContext(Dispatchers.Main) { delay(WHOLE_MS) }
        camera.followAgain()
    }
}

/** Zoom out, zoom in, the whole route or following (while guided), and Recentre once the map was dragged away from the car. */
@Composable
private fun MapButtons(camera: MapCamera, hasFix: Boolean, route: Boolean) = Box(Modifier.fillMaxSize()) {
    val p = LocalPalette.current
    val x = MAP_W - 16 - BTN
    if (!camera.follow && hasFix) {
        Row(
            Modifier.at(MAP_W - 16 - RECENTRE_W, BOTTOM_Y - BTN - 12).size(RECENTRE_W.dp, BTN.dp).key(fill = p.accent).tap(camera::followAgain),
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Ic.Nav, 24, p.onAccent)
            Txt("Recentre", 20, 24, p.onAccent, weight = FontWeight.SemiBold)
        }
    }
    if (route) {
        MapBtn(x - 2 * (BTN + 12), if (camera.whole) Ic.Nav else Ic.Route, if (camera.whole) "Follow the car" else "Whole route") {
            if (camera.whole) camera.followAgain() else { camera.whole = true; camera.follow = false }
        }
    }
    MapBtn(x - BTN - 12, Ic.Minus, "Zoom out") { camera.zoomBy(-1.0) }
    MapBtn(x, Ic.Plus, "Zoom in") { camera.zoomBy(1.0) }
}

@Composable
private fun MapBtn(x: Int, ic: Ic, label: String, y: Int = BOTTOM_Y, onTap: () -> Unit) {
    val p = LocalPalette.current
    Box(
        Modifier.at(x, y).size(BTN.dp).key(fill = p.s2, border = p.hair).tap(onTap).semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { Icon(ic, 26, p.text) }
}

/** The data's licence asks for this line wherever the map shows. */
@Composable
private fun Attribution(status: MapStatus) {
    val p = LocalPalette.current
    val text = if (status == MapStatus.Offline) "© OpenStreetMap contributors" else "© OpenFreeMap  © OpenMapTiles  © OpenStreetMap contributors"
    Box(Modifier.at(0, H - 32).width(MAP_W.dp), contentAlignment = Alignment.Center) {
        Txt(text, 12, 16, p.dim, Modifier.key(fill = p.bg.copy(alpha = .7f)).padding(horizontal = 10.dp, vertical = 2.dp), maxLines = 1)
    }
}

@Composable
private fun LocationAsk(ask: () -> Unit) {
    val p = LocalPalette.current
    Box(Modifier.at(MAP_W / 2 - 250, H / 2 - 100).size(500.dp, 200.dp).card()) {
        Icon(Ic.Nav, 28, p.cyan, Modifier.at(24, 30))
        Txt("Show where you are", 26, 32, p.text, Modifier.at(64, 28), CockpitFonts.Condensed, FontWeight.SemiBold)
        Txt("The map follows the car and finds the way.", 19, 24, p.dim, Modifier.at(24, 72).width(452.dp), maxLines = 2)
        PillBtn(24, 120, 452, "Allow location", ask, primary = true)
    }
}

@Composable
private fun LocationOff(open: () -> Unit) {
    val p = LocalPalette.current
    Box(Modifier.at(MAP_W / 2 - 250, H / 2 - 100).size(500.dp, 200.dp).card()) {
        Icon(Ic.Nav, 28, p.warn, Modifier.at(24, 30))
        Txt("Location is off", 26, 32, p.text, Modifier.at(64, 28), CockpitFonts.Condensed, FontWeight.SemiBold)
        Txt("Turn it on in Android's settings so the map can find the car.", 19, 24, p.dim, Modifier.at(24, 72).width(452.dp), maxLines = 2)
        PillBtn(24, 120, 452, "Open location settings", open, primary = true)
    }
}

/**
 * The idle top bar: Set destination (Meg asks where to and talks it through: the way to pick a place while driving) and Where to?,
 * the typed search for when the car is parked.
 */
@Composable
private fun WhereTo(askDestination: () -> Unit, onTap: () -> Unit) = Box(Modifier.fillMaxSize()) {
    val p = LocalPalette.current
    Row(
        Modifier.at(16, 16).size(SET_W.dp, WHERE_H.dp).key(fill = p.accent).tap(askDestination).padding(horizontal = 22.dp)
            .semantics { contentDescription = "Set destination with Meg" },
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Ic.Mic, 24, p.onAccent)
        Txt("Set destination", 22, 26, p.onAccent, weight = FontWeight.SemiBold, maxLines = 1)
    }
    Row(
        Modifier.at(16 + SET_W + 12, 16).size(WHERE_W.dp, WHERE_H.dp).key(fill = p.s2, border = p.hair).tap(onTap).padding(horizontal = 22.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Ic.Search, 24, p.cyan)
        Txt("Where to?", 22, 26, p.text, weight = FontWeight.SemiBold, maxLines = 1)
    }
}

/**
 * Small notes under the top card, one at a time, most useful first: a turn coming straight after the next, our drive paused while
 * Google Maps navigates, rerouting or no signal, the map waiting for internet, and the GPS still looking for the car.
 */
@Composable
private fun Notes(m: SplitMap, nav: NavState, google: NavGuide?, fix: GeoFix?, located: Boolean, y: Int) {
    val p = LocalPalette.current
    val g = nav as? NavState.Guiding
    val then = g?.let { thenStep(it.route, it.progress) }
    val wanted by (m.nav.stops?.list ?: NO_STOPS).collectAsStateWithLifecycle()
    // a tunnel: no fix for a while, so the turn's distance is old; said, not shown as if live (drive finding 3)
    val now by rememberElapsed()
    val lost = signalLost(g, fix, now)
    val unspoken = directionsUnspoken(m, g)
    when {
        google != null && nav != NavState.Idle -> Note(y, "Your route is paused while Google Maps guides", p.dim, "End", m.nav::stop)
        lost -> Note(y, "GPS signal lost: the distance shown is old", p.warn, warn = true)
        fix?.rough == true -> Note(y, weakGpsNote(fix), p.warn, warn = true)       // on the idle map too (night review M2)
        g?.rerouting == true -> Note(y, "Finding a new route…", p.cyan)
        g?.offline == true -> Note(y, offlineNote(g, wanted), p.warn, warn = true)
        then != null -> Note(y, "Then", p.text, turn = then.turn)
        unspoken -> Note(y, "Directions can't be spoken now. Follow the turns here.", p.warn, warn = true)
        m.camera.status == MapStatus.Offline -> Note(y, "The map needs internet once to load. Routes still work.", p.dim)
        located && fix == null -> Note(y, "Finding your location…", p.dim)
    }
}

private fun signalLost(g: NavState.Guiding?, fix: GeoFix?, nowMs: Long): Boolean = g != null && fix?.stale(nowMs) == true

/** Guided with the spoken directions on, and the unit cannot say them. */
@Composable
private fun directionsUnspoken(m: SplitMap, g: NavState.Guiding?): Boolean {
    val failed by m.voiceFailed.collectAsStateWithLifecycle()
    val muted by m.voiceMuted.collectAsStateWithLifecycle()
    return g != null && failed && !muted
}

/** A position too rough to steer by, in words with its own size: "Weak GPS: position is only within 800 m". */
internal fun weakGpsNote(f: GeoFix): String = "Weak GPS: position is only within ${RouteWords.distance(f.accuracyM?.toDouble() ?: 0.0)}"

/**
 * No signal while guided. The line drawn is not yet the stops shown (one taken off, or added just before the engine went off): it
 * changes once there is signal (drive findings 49, 50). Else the last route is still right.
 */
internal fun offlineNote(g: NavState.Guiding, wanted: List<Destination>?): String =
    if (wanted != null && !g.route.goesThrough(wanted, g.progress?.alongM ?: 0.0)) "No signal: the route changes for your stops once there is"
    else "No signal: following the last route"

/** The step after the next one, when it comes so soon after it (under 150 m) that the driver should know now. */
private fun thenStep(route: Route, progress: RouteProgress?): Step? {
    val next = progress?.next ?: return null
    val i = route.steps.indexOf(next)
    val after = route.steps.getOrNull(i + 1) ?: return null
    if (after.turn == Turn.Arrive || i < 0) return null
    val gap = route.along.getOrElse(after.pointIndex) { 0.0 } - route.along.getOrElse(next.pointIndex) { 0.0 }
    return after.takeIf { gap in 0.0..THEN_M }
}

@Composable
private fun Note(y: Int, text: String, color: Color, action: String? = null, onAction: () -> Unit = {}, warn: Boolean = false, turn: Turn? = null) {
    val p = LocalPalette.current
    Row(
        Modifier.at(16, y).height(if (action != null) (BTN + 8).dp else NOTE_H.dp)
            .key(fill = if (warn) p.warn.copy(alpha = .16f) else p.s2, border = if (warn) p.warn.copy(alpha = .4f) else p.hair)
            .padding(start = 18.dp, end = if (action != null) 4.dp else 18.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Txt(text, 18, 22, color, weight = FontWeight.SemiBold, maxLines = 1)
        if (turn != null) TurnArrow(turn, p.text, Modifier.size(28.dp))
        if (action != null) {
            Box(Modifier.size(112.dp, BTN.dp).key(fill = p.s3, border = p.hair).tap(onAction), contentAlignment = Alignment.Center) {
                Txt(action, 20, 24, p.text, weight = FontWeight.SemiBold)
            }
        }
    }
}

/** The bottom bar: the trip (time, distance, arrival) and End or Maps while navigating; Google Maps when idle. */
@Composable
private fun BottomBar(m: SplitMap, nav: NavState, fix: GeoFix?, google: NavGuide?) {
    val g = nav as? NavState.Guiding
    val progress = g?.progress ?: g?.route?.let { r -> fix?.let { RouteProgress.of(r, it.at) } }
    when {
        google != null -> TripBar(google.etaLead, "Google Maps", google.etaRest, "Open Maps", m.openMaps)
        g != null && progress != null -> {
            val miles = LocalSettings.current.speedUnit == SpeedUnit.MPH
            // the router's time for an empty road, stretched by the driver's own drives at this hour when there are enough of them
            val left = remember(m, (progress.leftS / SECONDS_PER_MIN).toInt()) { m.shownTime(progress.leftS) }
            // learned: the arrival and where it comes from (the distance gives way: all three were cut on the head unit's bar)
            val distance = RouteWords.distance(progress.leftM, miles).takeIf { !left.learned }
            val sub = listOfNotNull(distance, arrival(left.seconds), DriveTimes.WORDS.takeIf { left.learned })
                .filter { it.isNotEmpty() }.joinToString(" · ")
            TripBar(RouteWords.duration(left.seconds), g.route.to.name, sub, "End", m.nav::stop)
        }
        nav == NavState.Idle -> PillBtn(16, BOTTOM_Y, 210, "Google Maps", m.openMaps, h = BTN, ic = Ic.Nav, size = 19)
    }
}

/** "21:41", or "9:41" on a 12-hour clock: re-read every minute, so the arrival time moves on while the car waits in traffic. */
@Composable
private fun arrival(leftS: Double): String {
    val minute by produceState(nowMinute()) {
        while (true) { delay(MINUTE_MS - System.currentTimeMillis() % MINUTE_MS); value = nowMinute() }
    }
    val at = RouteWords.arrival(minute, leftS) ?: return ""
    return Fmt.clock(at / 60, at % 60, LocalSettings.current.clock)
}

private fun nowMinute() = java.time.LocalTime.now().let { it.hour * 60 + it.minute }

/** The trip: time left big, then where to (the destination) over how far and when, and one button. */
@Composable
private fun TripBar(lead: String?, where: String, sub: String?, action: String, onAction: () -> Unit) {
    val p = LocalPalette.current
    Row(
        Modifier.at(16, BOTTOM_Y - 4).size(TRIP_W.dp, TRIP_H.dp).key(fill = p.s1, border = p.hair).padding(start = 24.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (lead != null) Txt(lead, 30, 34, p.cyan, family = CockpitFonts.Condensed, weight = FontWeight.SemiBold, maxLines = 1)
        androidx.compose.foundation.layout.Column(Modifier.weight(1f)) {
            // distance and arrival are what is read; the destination's name is known already (night review M13)
            Txt(where, TRIP_NAME_SP, TRIP_NAME_SP + 4, p.dim, maxLines = 1)
            if (sub != null) Txt(sub, TRIP_SUB_SP, TRIP_SUB_SP + 4, p.text, family = CockpitFonts.Condensed, weight = FontWeight.SemiBold, maxLines = 1)
        }
        val w = if (action.length > SHORT_LABEL) 136 else 112
        Box(Modifier.size(w.dp, BTN.dp).key(fill = p.s3, border = p.hair).tap(onAction), contentAlignment = Alignment.Center) {
            Txt(action, 20, 24, p.text, weight = FontWeight.SemiBold)
        }
    }
}

/** Google Maps' next turn, big. A tap opens Google Maps itself. */
@Composable
private fun GoogleTurnCard(g: NavGuide, arrow: StateFlow<Bitmap?>, openMaps: () -> Unit) {
    val p = LocalPalette.current
    val bmp by arrow.collectAsStateWithLifecycle()
    val image = remember(bmp) { bmp?.asImageBitmap() }
    Box(Modifier.at(16, 16).size(CARD_W.dp, TURN_H.dp).card().tap(openMaps)) {
        if (image != null) {
            Image(image, "Next turn", Modifier.at(24, 20).size(88.dp), colorFilter = ColorFilter.tint(p.text))
        } else {
            val turn = g.turn
            if (turn != null) TurnArrow(turn, p.text, Modifier.at(24, 20).size(88.dp)) else Icon(Ic.Nav, 64, p.text, Modifier.at(36, 32))
        }
        TurnText(g.distance, g.instruction, p.text)
    }
}

/** The distance and the instruction, laid out the same for Google's turn and ours. */
@Composable
private fun TurnText(distance: String?, instruction: String, color: Color) = Box(Modifier.fillMaxSize()) {
    val textX = 136
    val textW = CARD_W - textX - 24 - BTN - 16
    distance?.let { Txt(it, 46, 50, color, Modifier.at(textX, 10).width(textW.dp), CockpitFonts.Condensed, FontWeight.SemiBold, maxLines = 1) }
    // the words the driver reads at a glance (night review M13): 26 sp, back to 22 only when they would not fit two lines
    val sp = if (instruction.length > TURN_FITS) TURN_SMALL_SP else TURN_SP
    Txt(instruction, sp, sp + 4, color, Modifier.at(textX, if (distance != null) 62 else 38).width(textW.dp), weight = FontWeight.SemiBold, maxLines = 2)
}

/** Our own navigation's card: the next turn while guiding, or what is happening (finding a route, failed, arrived). */
@Composable
private fun NavCard(s: NavState, m: SplitMap) {
    val nav = m.nav
    val h = (s as? NavState.Guiding)?.let(::turnCardH) ?: STATUS_H
    Box(Modifier.at(16, 16).size(CARD_W.dp, h.dp).card()) {
        when (s) {
            is NavState.Guiding -> { GuideTurn(s); VoiceButton(m); lanesNow(s)?.let { LaneRow(it, TURN_H - LANE_LIFT) } }
            is NavState.Planning -> StatusCard(null, if (s.waitingForGps) "Waiting for GPS…" else "Finding a route…", "to ${s.to.name}", "Cancel", nav::stop)
            is NavState.Failed -> StatusCard(Ic.Warn, failText(s.why), "to ${s.to.name}", "Cancel", nav::stop, "Retry", nav::retry)
            is NavState.Arrived -> StatusCard(Ic.Flag, "You have arrived", s.to.name, "Done", nav::stop)
            NavState.Idle -> Unit
        }
    }
}

/** The lanes to show under the turn (item 18): none while a new route is coming, or when the router sent none near enough. */
private fun lanesNow(s: NavState.Guiding): LaneSpot? = if (s.rerouting) null else s.progress?.let { s.route.lanesAhead(it) }

/** The turn card grows by a row of lanes when there are some to show; what is under it (the notes) moves down with it. */
private fun turnCardH(s: NavState.Guiding): Int = if (lanesNow(s) != null) TURN_H + LANES_H - LANE_LIFT else TURN_H

/** Our spoken directions on or off, at the turn card's right edge where the driver's hand finds it. */
@Composable
private fun VoiceButton(m: SplitMap) {
    val p = LocalPalette.current
    val muted by m.voiceMuted.collectAsStateWithLifecycle()
    Box(
        Modifier.at(CARD_W - 24 - BTN, (TURN_H - BTN) / 2).size(BTN.dp).key(fill = p.s2, border = p.hair).tap(m.toggleVoice)
            .semantics { contentDescription = if (muted) "Turn directions voice on" else "Mute directions voice" },
        contentAlignment = Alignment.Center,
    ) { Icon(if (muted) Ic.Mute else Ic.Vol, 26, if (muted) p.warn else p.text) }
}

@Composable
private fun GuideTurn(s: NavState.Guiding) = Box(Modifier.fillMaxSize()) {
    val p = LocalPalette.current
    val miles = LocalSettings.current.speedUnit == SpeedUnit.MPH
    val step = s.progress?.next ?: s.route.steps.getOrNull(1)
    val color = if (s.rerouting) p.dim else p.text                // the old instruction may no longer be right
    TurnArrow(step?.turn ?: Turn.Straight, color, Modifier.at(24, 20).size(88.dp))
    TurnText(s.progress?.let { RouteWords.distance(it.toNextM, miles) }, step?.let { words(it, s.route.arrivalName(it)) } ?: "Follow the route", color)
}

/**
 * What the turn card says for [step]: the last one counts down to the destination by its name ("Toit Brewpub, on the left"), never
 * "You have arrived" for the whole last stretch; that is the Arrived card's, on arrival (drive finding 19).
 */
private fun words(step: Step, to: String): String {
    if (step.turn != Turn.Arrive) return step.instruction
    val side = listOf("left", "right").firstOrNull { step.instruction.endsWith("on the $it") }
    return to.trim().ifEmpty { "Your destination" } + side?.let { ", on the $it" }.orEmpty()
}

private fun failText(why: NetFail) = when (why) {
    NetFail.Offline -> "No internet · retrying…"
    NetFail.Server -> "Server down · retrying…"
    NetFail.NotFound -> "No driving route"
}

/** A status in the top card: an icon (a spinner while [ic] is null), what is happening, and one or two buttons, the main one right. */
@Composable
private fun StatusCard(
    ic: Ic?, title: String, detail: String, action: String, onAction: () -> Unit, primary: String? = null, onPrimary: () -> Unit = {},
) = Box(Modifier.fillMaxSize()) {
    val p = LocalPalette.current
    if (ic != null) Icon(ic, 40, if (ic == Ic.Warn) p.warn else p.cyan, Modifier.at(24, 36)) else Spinner(p.cyan, Modifier.at(26, 38).size(36.dp))
    val buttons = if (primary != null) 2 * STATUS_BTN + 12 else STATUS_BTN
    val textW = CARD_W - 88 - 24 - buttons - 16
    Txt(title, 26, 32, p.text, Modifier.at(88, 22).width(textW.dp), CockpitFonts.Condensed, FontWeight.SemiBold, maxLines = 1)
    Txt(detail, 19, 24, p.dim, Modifier.at(88, 58).width(textW.dp), maxLines = 1)
    var x = CARD_W - 24 - STATUS_BTN
    if (primary != null) {
        PillBtn(x, (STATUS_H - BTN) / 2, STATUS_BTN, primary, onPrimary, h = BTN, primary = true, size = 20)
        x -= STATUS_BTN + 12
    }
    PillBtn(x, (STATUS_H - BTN) / 2, STATUS_BTN, action, onAction, h = BTN, size = 20)
}

private const val TOP = 80
internal const val H = 696
/** How long the whole route stays on screen before the map follows the car again. */
internal const val WHOLE_MS = 12_000L
private const val MAP_X = 24
internal const val MAP_W = 712
private const val TRAFFIC_ROWS = 2                // above the zoom row and the Recentre row
private const val SECONDS_PER_MIN = 60                // after zoom in, zoom out and whole route
private const val MUSIC_X = MAP_X + MAP_W + 24       // the 24 px gutter every other screen has
private const val MUSIC_W = 384
internal const val CARD_W = MAP_W - 32
private const val TURN_H = 128
internal const val TURN_SP = 26
internal const val TURN_SMALL_SP = 22
private const val TURN_FITS = 60                // about two lines of 26 sp in the card's text column
internal const val TRIP_SUB_SP = 22
internal const val TRIP_NAME_SP = 18
private const val LANES_H = 52
private const val LANE_LIFT = 0                 // the lane row starts under the turn card's two lines of 26 sp words
private const val STATUS_H = 112
private const val STATUS_BTN = 136
internal const val BTN = 56
private val NO_STOPS = kotlinx.coroutines.flow.MutableStateFlow(emptyList<Destination>())
private const val BOTTOM_Y = H - 48 - BTN
private const val RECENTRE_W = 176
private const val TRIP_W = 480
private const val TRIP_H = 64
private const val NOTE_H = 40
private const val WHERE_W = 220
private const val SET_W = 260
private const val WHERE_H = 64
private const val THEN_M = 150.0
private const val RECENTRE_MS = 10_000L
private const val MINUTE_MS = 60_000L
private const val SHORT_LABEL = 4
