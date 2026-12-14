package dev.kuntal.cockpit.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.kuntal.cockpit.data.Destination
import dev.kuntal.cockpit.data.GeoFix
import dev.kuntal.cockpit.data.LatLon
import dev.kuntal.cockpit.data.MapMath
import dev.kuntal.cockpit.data.Navigator
import dev.kuntal.cockpit.data.NetFail
import dev.kuntal.cockpit.data.RouteWords
import dev.kuntal.cockpit.data.SpeedUnit
import dev.kuntal.cockpit.data.Turn
import dev.kuntal.cockpit.ui.components.Ic
import dev.kuntal.cockpit.ui.components.Icon
import dev.kuntal.cockpit.ui.components.Txt
import dev.kuntal.cockpit.ui.components.at
import dev.kuntal.cockpit.ui.components.card
import dev.kuntal.cockpit.ui.components.pill
import dev.kuntal.cockpit.ui.components.tap
import dev.kuntal.cockpit.ui.theme.CockpitFonts
import dev.kuntal.cockpit.ui.theme.LocalPalette
import dev.kuntal.cockpit.ui.theme.LocalSettings
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/**
 * A map drawn with Compose alone: a street grid that moves with the car, the road ahead and the destination, and the car. It stands
 * in for MapLibre where the GPU map cannot run (Robolectric screenshot tests) and over it while its tiles cannot load (no signal on
 * a first run), so the route and the car still show.
 */
object SketchMap : MapSurface {
    @Composable
    override fun Map(scene: MapScene, camera: MapCamera, modifier: Modifier) {
        val ink = scene.ink
        Canvas(modifier) {
            val f = scene.fix ?: MapMath.FALLBACK
            val z = camera.zoom
            val car = Offset(size.width / 2, size.height * CAR_Y)
            val heading = if (camera.follow && scene.fix?.moving == true) f.bearing ?: 0f else 0f
            val cx = MapMath.worldX(f.lon, z)
            val cy = MapMath.worldY(f.lat, z)
            fun at(p: LatLon) = Offset(car.x + ((MapMath.worldX(p.lon, z) - cx) * density).toFloat(), car.y + ((MapMath.worldY(p.lat, z) - cy) * density).toFloat())
            drawRect(ink.land)
            rotate(-heading, car) {
                grid(cx, cy, car, ink.street)
                if (scene.route.size >= 2) {
                    val path = Path().apply {
                        val first = at(scene.route[0]); moveTo(first.x, first.y)
                        for (i in 1 until scene.route.size) { val o = at(scene.route[i]); lineTo(o.x, o.y) }
                    }
                    drawPath(path, ink.casing, style = Stroke(ROUTE_EDGE * density, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    drawPath(path, ink.route, style = Stroke(ROUTE_W * density, cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
                scene.destination?.let { d ->
                    drawCircle(ink.casing, DEST_R * density + 3 * density, at(d))
                    drawCircle(ink.car, DEST_R * density, at(d))
                }
            }
            if (scene.fix != null) drawCar(car, if (heading != 0f) 0f else f.bearing ?: 0f, ink.car, ink.carEdge)
        }
    }

    /** Streets every [GRID] map pixels, fixed to the world so they slide past as the car moves. */
    private fun DrawScope.grid(cx: Double, cy: Double, car: Offset, color: Color) {
        val reach = (size.width + size.height) / density
        val step = GRID.toDouble()
        val x0 = floor((cx - reach) / step) * step
        val y0 = floor((cy - reach) / step) * step
        var x = x0
        while (x < cx + reach) {
            val sx = car.x + ((x - cx) * density).toFloat()
            drawLine(color, Offset(sx, car.y - reach * density), Offset(sx, car.y + reach * density), STREET_W * density)
            x += step
        }
        var y = y0
        while (y < cy + reach) {
            val sy = car.y + ((y - cy) * density).toFloat()
            drawLine(color, Offset(car.x - reach * density, sy), Offset(car.x + reach * density, sy), STREET_W * density)
            y += step
        }
    }

    private fun DrawScope.drawCar(at: Offset, deg: Float, fill: Color, edge: Color) {
        val r = CAR_R * density
        val a = Math.toRadians(deg.toDouble())
        fun pt(angle: Double, len: Float) = Offset(at.x + (len * sin(a + angle)).toFloat(), at.y - (len * cos(a + angle)).toFloat())
        val path = Path().apply {
            val tip = pt(0.0, r); moveTo(tip.x, tip.y)
            val right = pt(Math.toRadians(WING_DEG), r); lineTo(right.x, right.y)
            val back = pt(Math.PI, r * NOTCH); lineTo(back.x, back.y)
            val left = pt(-Math.toRadians(WING_DEG), r); lineTo(left.x, left.y)
            close()
        }
        drawPath(path, fill)
        drawPath(path, edge, style = Stroke(width = 3 * density))
    }

    private const val CAR_Y = 0.64f                 // the car sits low, so more of the road ahead shows
    private const val CAR_R = 18f
    private const val WING_DEG = 140.0
    private const val NOTCH = 0.45f
    private const val GRID = 160
    private const val STREET_W = 6f
    private const val ROUTE_W = 8f
    private const val ROUTE_EDGE = 13f
    private const val DEST_R = 9f
}

/** The manoeuvre's arrow, drawn: a stem coming up from below and a head turned by the turn's angle. */
@Composable
fun TurnArrow(turn: Turn, modifier: Modifier, color: Color) {
    if (turn == Turn.Arrive) { Icon(Ic.Flag, 80, color, modifier); return }
    Canvas(modifier) {
        val w = size.minDimension
        val stroke = Stroke(w * ARROW_STROKE, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val base = Offset(w * HALF, w * ARROW_BASE)
        val knee = Offset(w * HALF, w * ARROW_KNEE)
        when (turn) {
            Turn.UTurn -> {
                val p = Path().apply {
                    moveTo(w * U_RIGHT, base.y); lineTo(w * U_RIGHT, w * U_TOP)
                    quadraticTo(w * U_RIGHT, w * U_ARC, w * HALF, w * U_ARC)
                    quadraticTo(w * U_LEFT, w * U_ARC, w * U_LEFT, w * U_TOP); lineTo(w * U_LEFT, w * U_END)
                }
                drawPath(p, color, style = stroke)
                head(Offset(w * U_LEFT, w * U_END), 180.0, w, color, stroke)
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
private const val ARROW_BASE = 0.92f
private const val ARROW_KNEE = 0.52f
private const val LIMB = 0.36f
private const val HEAD_LEN = 0.2f
private const val HEAD_DEG = 40.0
private const val U_RIGHT = 0.66f
private const val U_LEFT = 0.3f
private const val U_TOP = 0.36f
private const val U_ARC = 0.1f
private const val U_END = 0.7f
private const val RING_R = 0.16f
private const val RING_Y = 0.42f

/**
 * Finding a place: a search field, then the places found (or the recent ones while the field is empty). Typing is off while the car
 * moves (a driver must not type), recent places stay one tap away, and Meg can still be asked by voice.
 */
@Composable
fun SearchPanel(nav: Navigator, fix: GeoFix?, onClose: () -> Unit) {
    val p = LocalPalette.current
    val search by nav.search.collectAsStateWithLifecycle()
    val recents by nav.recents.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf(search.query) }
    val driving = (fix?.speedMps ?: 0f) > TYPING_MPS
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = remember { FocusRequester() }
    fun close() { keyboard?.hide(); nav.clearSearch(); onClose() }
    fun pick(d: Destination) { keyboard?.hide(); nav.go(d); onClose() }
    Box(Modifier.at(16, 16).size(CARD_W.dp, (H - 32).dp).card()) {
        Row(
            Modifier.at(20, 20).size((CARD_W - 40 - 56 - 12).dp, 64.dp).pill(fill = p.s2, border = p.hair),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(Modifier.width(6.dp))
            Icon(Ic.Search, 26, p.cyan)
            Box(Modifier.weight(1f)) {
                if (query.isEmpty()) Txt(if (driving) "Typing is off while driving" else "Search a place or address", 22, 28, p.dim, maxLines = 1)
                BasicTextField(
                    value = query, onValueChange = { query = it.take(MAX_QUERY) }, singleLine = true, readOnly = driving,
                    textStyle = TextStyle(color = p.text, fontSize = 22.sp, fontFamily = CockpitFonts.Barlow, fontWeight = FontWeight.Medium),
                    cursorBrush = SolidColor(p.cyan), modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { keyboard?.hide(); nav.find(query) }),
                )
            }
            if (query.isNotEmpty()) Box(Modifier.size(56.dp).tap { query = ""; nav.clearSearch() }, contentAlignment = Alignment.Center) {
                Icon(Ic.Close, 22, p.dim)
            }
        }
        Box(Modifier.at(CARD_W - 20 - 56, 24).size(56.dp).pill(fill = p.sky.copy(alpha = .14f), border = p.hair).tap(::close), contentAlignment = Alignment.Center) {
            Icon(Ic.Close, 24, p.text)
        }
        LaunchedEffect(driving) { if (!driving) runCatching { focus.requestFocus() } }
        SearchBody(search, recents, query, driving, fix, ::pick) { nav.find(query) }
    }
}

@Composable
private fun SearchBody(
    search: dev.kuntal.cockpit.data.PlaceSearch, recents: List<Destination>, query: String, driving: Boolean, fix: GeoFix?,
    pick: (Destination) -> Unit, retry: () -> Unit,
) {
    val p = LocalPalette.current
    val y = 108
    val showResults = search.query.isNotEmpty() && search.query == query.trim()
    when {
        showResults && search.busy -> Txt("Searching…", 21, 26, p.dim, Modifier.at(28, y + 8))
        showResults && search.results.isNotEmpty() -> PlaceList(search.results, fix, y, pick)
        showResults && search.failed != null -> {
            Txt(searchFail(search.failed, search.query), 21, 28, p.text, Modifier.at(28, y + 8).width((CARD_W - 56).dp), maxLines = 2)
            if (search.failed != NetFail.NotFound) dev.kuntal.cockpit.ui.components.PillBtn(28, y + 80, 200, "Try again", retry, primary = true)
        }
        recents.isNotEmpty() -> {
            Txt("Recent", 18, 22, p.dim, Modifier.at(28, y), weight = FontWeight.SemiBold)
            PlaceList(recents, fix, y + 30, pick)
        }
        else -> Txt(
            if (driving) "Say “Hey Meg, navigate to…” or pull over to type." else "Type a place, then press Search on the keyboard.",
            21, 28, p.dim, Modifier.at(28, y + 8).width((CARD_W - 56).dp), maxLines = 2,
        )
    }
    if (driving && recents.isNotEmpty() && !showResults) {
        Txt("Typing is off while the car moves. Pick a recent place or ask Meg.", 18, 22, p.dim, Modifier.at(28, H - 32 - 48).width((CARD_W - 56).dp), maxLines = 1)
    }
}

private fun searchFail(why: NetFail, q: String) = when (why) {
    NetFail.NotFound -> "Nothing found for “$q”. Try a fuller name, or add the city."
    NetFail.Offline -> "No internet connection. Recent places still work."
    NetFail.Server -> "The search service didn't answer."
}

@Composable
private fun PlaceList(places: List<Destination>, fix: GeoFix?, y: Int, pick: (Destination) -> Unit) {
    val p = LocalPalette.current
    val miles = LocalSettings.current.speedUnit == SpeedUnit.MPH
    places.take(MAX_ROWS).forEachIndexed { i, d ->
        Box(Modifier.at(16, y + i * ROW_H).size((CARD_W - 32).dp, (ROW_H - 4).dp).pill(fill = p.s2.copy(alpha = .6f)).tap { pick(d) }) {
            Icon(Ic.Flag, 24, p.cyan, Modifier.at(20, 22))
            val textW = CARD_W - 32 - 64 - 110
            Txt(d.name, 21, 26, p.text, Modifier.at(60, 9).width(textW.dp), weight = FontWeight.SemiBold, maxLines = 1)
            Txt(d.detail, 16, 20, p.dim, Modifier.at(60, 38).width(textW.dp), maxLines = 1)
            fix?.let {
                Txt(
                    RouteWords.distance(MapMath.distanceM(it.at, d.at), miles), 18, 22, p.dim,
                    Modifier.at(CARD_W - 32 - 20 - 100, 24).width(100.dp), align = TextAlign.End, maxLines = 1,
                )
            }
        }
    }
}

private const val TYPING_MPS = 2.8f          // ~10 km/h: a crawl in traffic still allows it, driving does not
private const val MAX_QUERY = 120
private const val MAX_ROWS = 6
private const val ROW_H = 76
