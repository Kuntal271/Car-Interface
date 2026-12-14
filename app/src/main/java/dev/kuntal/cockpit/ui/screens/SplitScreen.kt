package dev.kuntal.cockpit.ui.screens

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
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.kuntal.cockpit.data.GeoFix
import dev.kuntal.cockpit.data.LatLon
import dev.kuntal.cockpit.data.MapMath
import dev.kuntal.cockpit.data.MediaFmt
import dev.kuntal.cockpit.data.MediaSource
import dev.kuntal.cockpit.data.MediaState
import dev.kuntal.cockpit.data.NavGuide
import dev.kuntal.cockpit.data.NavState
import dev.kuntal.cockpit.data.Navigator
import dev.kuntal.cockpit.data.Route
import dev.kuntal.cockpit.data.RouteProgress
import dev.kuntal.cockpit.data.SpeedUnit
import dev.kuntal.cockpit.data.toggle
import dev.kuntal.cockpit.ui.components.Ic
import dev.kuntal.cockpit.ui.components.Icon
import dev.kuntal.cockpit.ui.components.LiveTxt
import dev.kuntal.cockpit.ui.components.PillBtn
import dev.kuntal.cockpit.ui.components.SegSlider
import dev.kuntal.cockpit.ui.components.Txt
import dev.kuntal.cockpit.ui.components.at
import dev.kuntal.cockpit.ui.components.card
import dev.kuntal.cockpit.ui.components.pill
import dev.kuntal.cockpit.ui.components.roundBtn
import dev.kuntal.cockpit.ui.components.tap
import dev.kuntal.cockpit.ui.theme.CockpitFonts
import dev.kuntal.cockpit.ui.theme.LocalPalette
import dev.kuntal.cockpit.ui.theme.LocalSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** The location permission and the GPS, which runs only while the map is on screen. */
class LocationAccess(val allowed: () -> Boolean, val ask: () -> Unit, val start: () -> Boolean, val stop: () -> Unit)

/** Whether the map has drawn: [Offline] when its style could not be loaded (no signal on a first run) and the sketch stands in. */
enum class MapStatus { Loading, Ready, Offline }

/**
 * Where the map looks, shared by the screen's buttons and the map's own gestures: the zoom, and whether it follows the car ([follow]
 * goes false when the driver drags the map, and the Recentre button sets it back). Lives as long as the app, so leaving the screen
 * and coming back keeps the zoom.
 */
@Stable
class MapCamera {
    var zoom by mutableDoubleStateOf(MapMath.DRIVE_ZOOM)
    var follow by mutableStateOf(true)
    var status by mutableStateOf(MapStatus.Loading)

    fun zoomBy(d: Double) { zoom = (zoom + d).coerceIn(MapMath.MIN_ZOOM, MapMath.MAX_ZOOM) }
}

/** The map's colours, from the palette: the route, its darker edge, and the car. */
@Immutable
data class MapInk(val route: Color, val casing: Color, val car: Color, val carEdge: Color, val land: Color, val street: Color)

/**
 * What the map draws: the car, day or night, the part of the route still ahead and the destination, and whether to lean the view
 * forward the way a navigating map does ([tilt]).
 */
@Immutable
data class MapScene(
    val fix: GeoFix?,
    val night: Boolean,
    val route: List<LatLon> = emptyList(),
    val destination: LatLon? = null,
    val tilt: Boolean = false,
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
) {
    val camera = MapCamera()
}

/**
 * Maps and music side by side, drawn by this app: an open map (OpenStreetMap data) that follows the car, with turn-by-turn either from
 * Google Maps' notification (when Maps navigates, voice included) or from the open router, and a minimal player for YouTube Music.
 */
@Composable
fun SplitScreen(map: SplitMap, media: MediaSource?, modifier: Modifier = Modifier, night: Boolean = false, openMusic: () -> Unit) =
    Box(modifier.fillMaxSize()) {
        Box(Modifier.at(MAP_X, TOP).size(MAP_W.dp, H.dp).card().clip(RoundedCornerShape(24.dp))) { MapSide(map, night) }
        Box(Modifier.at(MUSIC_X, TOP).size(MUSIC_W.dp, H.dp).card()) { MusicSide(media, openMusic) }
    }

@Composable
private fun MapSide(m: SplitMap, night: Boolean) = Box(Modifier.fillMaxSize()) {
    var allowed by remember { mutableStateOf(m.location.allowed()) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {                    // the permission dialog returns through a resume
        val o = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) allowed = m.location.allowed() }
        lifecycle.addObserver(o)
        onDispose { lifecycle.removeObserver(o) }
    }
    DisposableEffect(allowed) {
        if (allowed) m.location.start()
        onDispose { m.location.stop() }
    }
    val gps by m.fix.collectAsStateWithLifecycle()
    // A fix that is not a place on the earth (a broken GPS, a mock-location app) is no fix: drawn, it would hang the sketch's street
    // grid (a step too small to move a huge number) and throw inside MapLibre.
    val fix = gps?.takeIf { it.at.valid }
    val nav by m.nav.state.collectAsStateWithLifecycle()
    val guide by m.guide.collectAsStateWithLifecycle()
    var searching by remember { mutableStateOf(false) }
    // A drive started elsewhere (Meg, by voice) while the search is open closes it: the panel would hide the turn card and End.
    val goingTo = goingTo(nav)
    LaunchedEffect(goingTo) { if (goingTo != null) searching = false }
    val scene = scene(fix, nav, night)
    m.surface.Map(scene, m.camera, Modifier.fillMaxSize())
    if (m.camera.status == MapStatus.Offline) SketchMap.Map(scene, m.camera, Modifier.fillMaxSize())
    MapButtons(m.camera, fix != null)
    Attribution(m.camera.status)
    when {
        !allowed -> LocationAsk(m.location.ask)
        searching -> SearchPanel(m.nav, fix, onClose = { searching = false })
        guide != null -> GoogleTurnCard(guide!!, m.arrow, m.openMaps)
        nav != NavState.Idle -> NavCard(nav, m.nav)
        else -> WhereTo { searching = true }
    }
    if (!searching && allowed) BottomLeft(m, nav, fix, guide != null)
}

private fun goingTo(s: NavState) = when (s) {
    is NavState.Guiding -> s.route.to
    is NavState.Planning -> s.to
    is NavState.Failed -> s.to
    else -> null
}

/** The scene for this fix and drive: the route is cut at the car, so only the road still ahead is drawn. */
@Composable
private fun scene(fix: GeoFix?, nav: NavState, night: Boolean): MapScene {
    val p = LocalPalette.current
    val ink = remember(p) { MapInk(route = p.blue, casing = p.bg, car = p.cyan, carEdge = p.bg, land = p.s1, street = p.s3) }
    val route = (nav as? NavState.Guiding)?.route
    val progress = (nav as? NavState.Guiding)?.progress
    val ahead = remember(route, progress?.segment, fix?.lat, fix?.lon) { ahead(route, progress, fix) }
    val dest = when (nav) {
        is NavState.Guiding -> nav.route.to.at
        is NavState.Planning -> nav.to.at
        is NavState.Failed -> nav.to.at
        else -> null
    }
    return MapScene(fix, night, ahead, dest, tilt = route != null, ink = ink)
}

private fun ahead(route: Route?, progress: RouteProgress?, fix: GeoFix?): List<LatLon> {
    if (route == null) return emptyList()
    if (progress == null || fix == null || progress.offM > RouteProgress.OFF_ROUTE_M) return route.points
    val i = progress.segment.coerceIn(0, route.points.size - 2)
    val a = route.points[i]
    val b = route.points[i + 1]
    val (t, _) = MapMath.onSegment(fix.at, a, b)
    val snap = LatLon(a.lat + (b.lat - a.lat) * t, a.lon + (b.lon - a.lon) * t)
    return listOf(snap) + route.points.subList(i + 1, route.points.size)
}

/** Zoom out, zoom in, and Recentre once the map was dragged away from the car. */
@Composable
private fun MapButtons(camera: MapCamera, hasFix: Boolean) = Box(Modifier.fillMaxSize()) {
    val p = LocalPalette.current
    val x = MAP_W - 16 - BTN
    if (!camera.follow && hasFix) {
        Row(
            Modifier.at(MAP_W - 16 - RECENTRE_W, BOTTOM_Y - BTN - 12).size(RECENTRE_W.dp, BTN.dp).pill(fill = p.accent).tap { camera.follow = true },
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Ic.Nav, 24, p.onAccent)
            Txt("Recentre", 20, 24, p.onAccent, weight = FontWeight.SemiBold)
        }
    }
    MapBtn(x - BTN - 12, Ic.Minus, "Zoom out") { camera.zoomBy(-1.0) }
    MapBtn(x, Ic.Plus, "Zoom in") { camera.zoomBy(1.0) }
}

@Composable
private fun MapBtn(x: Int, ic: Ic, label: String, onTap: () -> Unit) {
    val p = LocalPalette.current
    Box(
        Modifier.at(x, BOTTOM_Y).size(BTN.dp).pill(fill = p.s2, border = p.hair).tap(onTap).semanticsLabel(label),
        contentAlignment = Alignment.Center,
    ) { Icon(ic, 26, p.text) }
}

/** The data's licence asks for this line wherever the map shows. */
@Composable
private fun Attribution(status: MapStatus) {
    val p = LocalPalette.current
    val text = if (status == MapStatus.Offline) "© OpenStreetMap contributors" else "© OpenFreeMap  © OpenMapTiles  © OpenStreetMap contributors"
    Txt(
        text, 12, 16, p.dim,
        Modifier.at(MAP_W / 2 - ATTR_W / 2, H - 20).width(ATTR_W.dp).pill(fill = p.bg.copy(alpha = .55f)),
        align = TextAlign.Center, maxLines = 1,
    )
}

@Composable
private fun LocationAsk(ask: () -> Unit) {
    val p = LocalPalette.current
    Box(Modifier.at(MAP_W / 2 - 250, H / 2 - 110).size(500.dp, 200.dp).card()) {
        Icon(Ic.Nav, 28, p.cyan, Modifier.at(28, 30))
        Txt("Allow location", 26, 32, p.text, Modifier.at(72, 28), CockpitFonts.Condensed, FontWeight.SemiBold)
        Txt("so the map can follow the car and guide you.", 19, 24, p.dim, Modifier.at(28, 72).width(444.dp), maxLines = 2)
        PillBtn(28, 120, 444, "Allow location", ask, primary = true)
    }
}

/** The idle top bar: one big target that opens the search. */
@Composable
private fun WhereTo(onTap: () -> Unit) {
    val p = LocalPalette.current
    Row(
        Modifier.at(16, 16).size(420.dp, 64.dp).pill(fill = p.s1, border = p.hair).tap(onTap).padding(horizontal = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Ic.Search, 26, p.cyan)
        Txt("Where to?", 23, 28, p.text, weight = FontWeight.SemiBold)
    }
}

/** Bottom left: Google Maps when idle; the trip (time, distance, arrival) and End while driving our own route. */
@Composable
private fun BottomLeft(m: SplitMap, nav: NavState, fix: GeoFix?, google: Boolean) {
    val g = nav as? NavState.Guiding
    val progress = g?.progress ?: g?.route?.let { r -> fix?.let { RouteProgress.of(r, it.at) } }
    if (g != null && progress != null && !google) TripPill(progress, m.nav::stop)
    else if (nav == NavState.Idle || google) PillBtn(16, BOTTOM_Y, 210, "Google Maps", m.openMaps, h = BTN, ic = Ic.Nav, size = 19)
}

@Composable
private fun TripPill(progress: RouteProgress, end: () -> Unit) {
    val p = LocalPalette.current
    val miles = LocalSettings.current.speedUnit == SpeedUnit.MPH
    val now = remember(progress.leftS.toInt() / 30) { java.time.LocalTime.now().let { it.hour * 60 + it.minute } }
    Row(
        Modifier.at(16, BOTTOM_Y).size(TRIP_W.dp, BTN.dp).pill(fill = p.s1, border = p.hair).padding(start = 22.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Txt(dev.kuntal.cockpit.data.RouteWords.duration(progress.leftS), 23, 28, p.cyan, family = CockpitFonts.Condensed, weight = FontWeight.SemiBold)
        Txt(
            dev.kuntal.cockpit.data.RouteWords.distance(progress.leftM, miles) + " · " + dev.kuntal.cockpit.data.RouteWords.arrival(now, progress.leftS),
            19, 24, p.dim, Modifier.width(150.dp), maxLines = 1,
        )
        Box(Modifier.size(96.dp, 48.dp).pill(fill = p.sky.copy(alpha = .14f), border = p.hair).tap(end), contentAlignment = Alignment.Center) {
            Txt("End", 20, 24, p.text, weight = FontWeight.SemiBold)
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
            Image(image, "Next turn", Modifier.at(20, 22).size(96.dp), colorFilter = ColorFilter.tint(p.text))
        } else {
            Icon(Ic.Nav, 72, p.text, Modifier.at(32, 34))
        }
        TurnText(g.distance, g.instruction, g.eta)
    }
}

/** The distance, the instruction and a third line, laid out the same for Google's turn and ours. */
@Composable
private fun TurnText(distance: String?, instruction: String, third: String?, thirdColor: Color = LocalPalette.current.cyan) {
    val p = LocalPalette.current
    val textX = 136
    val textW = CARD_W - textX - 20
    distance?.let { Txt(it, 46, 50, p.text, Modifier.at(textX, 12), CockpitFonts.Condensed, FontWeight.SemiBold) }
    Txt(instruction, 22, 26, p.text, Modifier.at(textX, if (distance != null) 64 else 26).width(textW.dp), maxLines = 2)
    third?.let { Txt(it, 19, 23, thirdColor, Modifier.at(textX, TURN_H - 36).width(textW.dp), weight = FontWeight.SemiBold, maxLines = 1) }
}

/** Our own navigation's card: the next turn while guiding, or what is happening (finding a route, failed, arrived). */
@Composable
private fun NavCard(s: NavState, nav: Navigator) {
    val p = LocalPalette.current
    val miles = LocalSettings.current.speedUnit == SpeedUnit.MPH
    Box(Modifier.at(16, 16).size(CARD_W.dp, TURN_H.dp).card()) {
        when (s) {
            is NavState.Guiding -> {
                val step = s.progress?.next ?: s.route.steps.getOrNull(1)
                TurnArrow(step?.turn ?: dev.kuntal.cockpit.data.Turn.Straight, Modifier.at(20, 22).size(96.dp), p.text)
                val dist = s.progress?.let { dev.kuntal.cockpit.data.RouteWords.distance(it.toNextM, miles) }
                val note = when {
                    s.rerouting -> "Finding a new route…"
                    s.offline -> "No signal: showing the last route"
                    else -> null
                }
                TurnText(dist, step?.instruction ?: "Follow the route", note, if (s.offline) p.warn else p.cyan)
            }
            is NavState.Planning -> StatusCard(
                Ic.Route, if (s.waitingForGps) "Waiting for GPS…" else "Finding a route…", "to ${s.to.name}", "Cancel", nav::stop,
            )
            is NavState.Failed -> StatusCard(Ic.Route, failText(s.why), "to ${s.to.name}", "Cancel", nav::stop, "Retry", nav::retry)
            is NavState.Arrived -> StatusCard(Ic.Flag, "You have arrived", s.to.name, "Done", nav::stop)
            NavState.Idle -> Unit
        }
    }
}

private fun failText(why: dev.kuntal.cockpit.data.NetFail) = when (why) {
    dev.kuntal.cockpit.data.NetFail.Offline -> "No internet: retrying…"
    dev.kuntal.cockpit.data.NetFail.Server -> "The route service didn't answer"
    dev.kuntal.cockpit.data.NetFail.NotFound -> "No driving route found"
}

@Composable
private fun StatusCard(
    ic: Ic, title: String, detail: String, action: String, onAction: () -> Unit, second: String? = null, onSecond: () -> Unit = {},
) {
    val p = LocalPalette.current
    Icon(ic, 44, p.cyan, Modifier.at(36, 32))
    val textW = CARD_W - 112 - 24 - (if (second != null) 2 * 136 + 12 else 136)
    Txt(title, 26, 32, p.text, Modifier.at(112, 32).width(textW.dp), CockpitFonts.Condensed, FontWeight.SemiBold, maxLines = 1)
    Txt(detail, 19, 24, p.dim, Modifier.at(112, 72).width(textW.dp), maxLines = 2)
    var x = CARD_W - 24 - 136
    PillBtn(x, (TURN_H - BTN) / 2, 136, action, onAction, h = BTN, size = 20)
    if (second != null) {
        x -= 136 + 12
        PillBtn(x, (TURN_H - BTN) / 2, 136, second, onSecond, h = BTN, primary = true, size = 20)
    }
}

/** The player: what plays, where it is, and the three buttons that matter while driving. */
@Composable
private fun MusicSide(media: MediaSource?, openMusic: () -> Unit) = Box(Modifier.fillMaxSize()) {
    val p = LocalPalette.current
    Row(Modifier.at(28, 26), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Ic.Music, 22, p.dim)
        Txt("YouTube Music", 19, 23, p.dim, weight = FontWeight.SemiBold)
    }
    val none = remember { MutableStateFlow<MediaState?>(null) }
    val st = (media?.state ?: none).collectAsStateWithLifecycle()
    val hasTrack by remember { derivedStateOf { st.value?.track != null } }
    if (media == null || !hasTrack) {
        Txt("Nothing playing", 40, 46, p.text, Modifier.at(28, 250).width(328.dp), CockpitFonts.Condensed, FontWeight.SemiBold)
        Txt("Start a song in YouTube Music and it shows up here.", 19, 24, p.dim, Modifier.at(28, 306).width(328.dp), maxLines = 2)
        PillBtn(28, 380, 328, "Open YouTube Music", openMusic, ic = Ic.Music, primary = true)
        return@Box
    }
    Track(st)
    Transport(media, st)
    UpNext(st)
}

@Composable
private fun Track(st: State<MediaState?>) = Box(Modifier.fillMaxSize()) {
    val p = LocalPalette.current
    val cond = CockpitFonts.Condensed
    Box(Modifier.at(28, 70).size(328.dp, 160.dp), contentAlignment = Alignment.BottomStart) {
        val title by remember { derivedStateOf { st.value?.track?.title.orEmpty() } }
        Txt(title, 44, 46, p.text, Modifier.width(328.dp), cond, FontWeight.SemiBold, maxLines = 3)
    }
    LiveTxt({ st.value?.track?.artist.orEmpty() }, 24, 28, p.dim, Modifier.at(28, 242).width(328.dp), cond, FontWeight.SemiBold)
    SegSlider(28, 300, 328, 10, 30, frac = { st.value?.progress?.toFloat() ?: 0f })
    LiveTxt({ MediaFmt.clock(st.value?.positionSec ?: 0) }, 19, 23, p.dim, Modifier.at(28, 322), cond, tnum = true)
    LiveTxt(
        { MediaFmt.clock(st.value?.track?.durationSec ?: 0) }, 19, 23, p.dim, Modifier.at(206, 322).width(150.dp), cond,
        align = TextAlign.End, tnum = true,
    )
}

@Composable
private fun Transport(media: MediaSource, st: State<MediaState?>) = Box(Modifier.fillMaxSize()) {
    val p = LocalPalette.current
    val playing by remember { derivedStateOf { st.value?.playing == true } }
    Box(Modifier.at(28, BTN_Y).size(BTN_W.dp, BTN_H.dp).roundBtn().tap { media.prev() }) { Icon(Ic.Prev, 32, p.text, Modifier.at(32, 28)) }
    Box(Modifier.at(144, BTN_Y).size(BTN_W.dp, BTN_H.dp).roundBtn(primary = true).tap { media.toggle() }) {
        Icon(if (playing) Ic.Pause else Ic.Play, 42, p.onAccent, Modifier.at(27, 23))
    }
    Box(Modifier.at(260, BTN_Y).size(BTN_W.dp, BTN_H.dp).roundBtn().tap { media.next() }) { Icon(Ic.Next, 32, p.text, Modifier.at(32, 28)) }
}

@Composable
private fun UpNext(st: State<MediaState?>) = Box(Modifier.fillMaxSize()) {
    val p = LocalPalette.current
    val next by remember { derivedStateOf { st.value?.let { s -> s.queue.getOrNull(s.index + 1) } } }
    val n = next ?: return@Box
    Txt("Up next", 18, 22, p.dim, Modifier.at(28, 520), weight = FontWeight.SemiBold)
    Txt(n.title, 22, 27, p.text, Modifier.at(28, 548).width(328.dp), weight = FontWeight.SemiBold, maxLines = 1)
    Txt(n.artist, 19, 23, p.dim, Modifier.at(28, 578).width(328.dp), maxLines = 1)
}

private fun Modifier.semanticsLabel(label: String) = semantics { contentDescription = label }

private const val TOP = 80
internal const val H = 696
private const val MAP_X = 24
internal const val MAP_W = 720
private const val MUSIC_X = MAP_X + MAP_W + 16
private const val MUSIC_W = 384
internal const val CARD_W = MAP_W - 32
private const val TURN_H = 160
private const val BTN = 56
private const val BOTTOM_Y = H - 32 - BTN
private const val RECENTRE_W = 176
private const val TRIP_W = 420
private const val ATTR_W = 420
private const val BTN_Y = 392
private const val BTN_W = 96
private const val BTN_H = 88
