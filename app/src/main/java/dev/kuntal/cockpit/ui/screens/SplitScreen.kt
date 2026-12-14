package dev.kuntal.cockpit.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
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
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.kuntal.cockpit.data.GeoFix
import dev.kuntal.cockpit.data.MapMath
import dev.kuntal.cockpit.data.MediaFmt
import dev.kuntal.cockpit.data.MediaSource
import dev.kuntal.cockpit.data.MediaState
import dev.kuntal.cockpit.data.NavGuide
import dev.kuntal.cockpit.data.toggle
import dev.kuntal.cockpit.ui.theme.CockpitFonts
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
import dev.kuntal.cockpit.ui.theme.LocalPalette
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/** Map tiles, from wherever the app keeps them: null while one is still on its way ([loaded] ticks when it arrives). */
interface MapTiles {
    val loaded: StateFlow<Int>
    fun tile(z: Int, x: Int, y: Int, dark: Boolean): ImageBitmap?
}

/** The location permission and the GPS, which runs only while the map is on screen. */
class LocationAccess(val allowed: () -> Boolean, val ask: () -> Unit, val start: () -> Boolean, val stop: () -> Unit)

/** What the map side needs: where the car is, Google Maps' next turn (with its arrow image), tiles, the GPS, and full Google Maps. */
class SplitMap(
    val fix: StateFlow<GeoFix?>,
    val guide: StateFlow<NavGuide?>,
    val arrow: StateFlow<Bitmap?>,
    val tiles: MapTiles,
    val location: LocationAccess,
    val openMaps: () -> Unit,
)

/**
 * Maps and music side by side, drawn by this app: a minimal map that follows the car with Google Maps' next turn on top (Maps itself
 * navigates in the background, voice included), and a minimal player for YouTube Music. Nothing is opened in a window.
 */
@Composable
fun SplitScreen(
    map: SplitMap,
    media: MediaSource?,
    modifier: Modifier = Modifier,
    grantAccess: () -> Unit = {},
    openMusic: () -> Unit,
) = Box(modifier.fillMaxSize()) {
    Box(Modifier.at(MAP_X, TOP).size(MAP_W.dp, H.dp).card().clip(RoundedCornerShape(24.dp))) { MapSide(map) }
    Box(Modifier.at(MUSIC_X, TOP).size(MUSIC_W.dp, H.dp).card()) { MusicSide(media, grantAccess, openMusic) }
}

@Composable
private fun MapSide(m: SplitMap) = Box(Modifier.fillMaxSize()) {
    val p = LocalPalette.current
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
    var zoom by rememberSaveable { mutableIntStateOf(MapMath.DRIVE_ZOOM) }
    MapCanvas(m, zoom)
    TurnCard(m)
    PillBtn(16, H - 72, 196, "Google Maps", m.openMaps, h = 56, ic = Ic.Nav, size = 19)
    ZoomBtn(MAP_W - 16 - 56 - 12 - 56, Ic.Minus) { zoom = (zoom - 1).coerceAtLeast(MapMath.MIN_ZOOM) }
    ZoomBtn(MAP_W - 16 - 56, Ic.Plus) { zoom = (zoom + 1).coerceAtMost(MapMath.MAX_ZOOM) }
    Txt("Map: Esri", 13, 16, p.dim, Modifier.at(MAP_W / 2 - 40, H - 22).width(80.dp), align = TextAlign.Center)
    if (!allowed) {
        Box(Modifier.at(MAP_W / 2 - 230, H / 2 - 90).size(460.dp, 180.dp).card()) {
            Txt("Allow location so the map follows the car", 21, 26, p.text, Modifier.at(24, 26).width(412.dp), weight = FontWeight.SemiBold)
            PillBtn(24, 96, 412, "Allow location", m.location.ask, primary = true)
        }
    }
}

@Composable
private fun ZoomBtn(x: Int, ic: Ic, onTap: () -> Unit) {
    val p = LocalPalette.current
    Box(Modifier.at(x, H - 72).size(56.dp).roundBtn().tap(onTap), contentAlignment = Alignment.Center) { Icon(ic, 26, p.text) }
}

/** The map: tiles around the car, turned so the road ahead points up once the car moves, and the car's arrow. */
@Composable
private fun MapCanvas(m: SplitMap, zoom: Int) {
    val p = LocalPalette.current
    val dark = p.bg.luminance() < DARK_LUMINANCE
    val fix = m.fix.collectAsStateWithLifecycle()
    val loaded = m.tiles.loaded.collectAsStateWithLifecycle()
    Canvas(Modifier.fillMaxSize()) {
        loaded.value                                         // a tile arrived: draw again
        val f = fix.value ?: MapMath.FALLBACK
        val scale = density                                  // one tile pixel is one dp
        val car = Offset(size.width / 2, size.height * CAR_Y)
        val heading = f.bearing?.takeIf { (f.speedMps ?: 0f) > MOVING_MPS }
        val reach = hypot(size.width / 2, size.height * CAR_Y).toDouble() / scale * 2   // covers the view however it turns
        drawRect(p.s1)
        rotate(-(heading ?: 0f), car) {
            val px = ceil(MapMath.TILE * scale).toInt()
            for (t in MapMath.visible(f, zoom, reach, reach)) {
                val img = m.tiles.tile(t.z, t.x, t.y, dark) ?: continue
                val at = IntOffset((car.x + t.left * scale).roundToInt(), (car.y + t.top * scale).roundToInt())
                drawImage(img, dstOffset = at, dstSize = IntSize(px, px))
            }
        }
        if (fix.value != null) drawCar(car, if (heading != null) 0f else f.bearing ?: 0f, p.cyan, p.bg)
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

/** Google Maps' next turn, big; or, when Maps is not navigating, how to start. A tap opens Google Maps itself. */
@Composable
private fun TurnCard(m: SplitMap) {
    val p = LocalPalette.current
    val guide by m.guide.collectAsStateWithLifecycle()
    val arrow by m.arrow.collectAsStateWithLifecycle()
    val image = remember(arrow) { arrow?.asImageBitmap() }
    val g = guide
    if (g == null) {
        Row(
            Modifier.at(16, 16).height(52.dp).pill(fill = p.s1, border = p.hair).padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Ic.Nav, 22, p.cyan)
            Txt("Not navigating. Say “Hey Meg, navigate to…”", 19, 23, p.text)
        }
        return
    }
    Box(Modifier.at(16, 16).size((MAP_W - 32).dp, TURN_H.dp).card().tap(m.openMaps)) {
        if (image != null) {
            Image(image, "Next turn", Modifier.at(20, 22).size(96.dp), colorFilter = ColorFilter.tint(p.text))
        } else {
            Icon(Ic.Nav, 72, p.text, Modifier.at(32, 34))
        }
        val textX = 136
        val textW = MAP_W - 32 - textX - 20
        g.distance?.let { Txt(it, 46, 50, p.text, Modifier.at(textX, 12), CockpitFonts.Condensed, FontWeight.SemiBold) }
        Txt(g.instruction, 22, 26, p.text, Modifier.at(textX, if (g.distance != null) 64 else 26).width(textW.dp), maxLines = 2)
        g.eta?.let { Txt(it, 19, 23, p.cyan, Modifier.at(textX, TURN_H - 36).width(textW.dp), weight = FontWeight.SemiBold, maxLines = 1) }
    }
}

/** The player: what plays, where it is, and the three buttons that matter while driving. */
@Composable
private fun MusicSide(media: MediaSource?, grantAccess: () -> Unit, openMusic: () -> Unit) = Box(Modifier.fillMaxSize()) {
    val p = LocalPalette.current
    Row(Modifier.at(28, 26), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Ic.Music, 22, p.dim)
        Txt("YouTube Music", 19, 23, p.dim, weight = FontWeight.SemiBold)
    }
    val none = remember { kotlinx.coroutines.flow.MutableStateFlow<MediaState?>(null) }
    val st = (media?.state ?: none).collectAsStateWithLifecycle()
    val hasTrack by remember { derivedStateOf { st.value?.track != null } }
    if (media?.needsAccess == true) {          // Android shows other apps' players only to an app with notification access
        Txt("Allow music access", 36, 42, p.text, Modifier.at(28, 230).width(328.dp), CockpitFonts.Condensed, FontWeight.SemiBold, maxLines = 2)
        Txt("Turn on notification access for Cockpit once; then YouTube Music shows and plays here.", 19, 24, p.dim,
            Modifier.at(28, 320).width(328.dp), maxLines = 3)
        PillBtn(28, 410, 328, "Allow access", grantAccess, ic = Ic.Key, primary = true)
        return@Box
    }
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

private const val TOP = 80
private const val H = 696
private const val MAP_X = 24
private const val MAP_W = 720
private const val MUSIC_X = MAP_X + MAP_W + 16
private const val MUSIC_W = 384
private const val TURN_H = 160
private const val BTN_Y = 392
private const val BTN_W = 96
private const val BTN_H = 88
private const val CAR_Y = 0.64f                 // the car sits low, so more of the road ahead shows
private const val CAR_R = 18f
private const val WING_DEG = 140.0
private const val NOTCH = 0.45f
private const val MOVING_MPS = 2f               // under ~7 km/h the GPS heading wanders: the map stays north-up
private const val DARK_LUMINANCE = 0.5f
