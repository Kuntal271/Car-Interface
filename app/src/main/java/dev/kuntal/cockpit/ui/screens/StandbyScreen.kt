package dev.kuntal.cockpit.ui.screens

import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.kuntal.cockpit.DebugHooks
import dev.kuntal.cockpit.data.BootAnim
import dev.kuntal.cockpit.ui.theme.displayFont
import dev.kuntal.cockpit.ui.theme.SkinArt
import dev.kuntal.cockpit.ui.theme.SkinArtCache
import dev.kuntal.cockpit.data.WallClock
import dev.kuntal.cockpit.data.Greetings
import dev.kuntal.cockpit.data.CanboxState
import dev.kuntal.cockpit.data.Fmt
import dev.kuntal.cockpit.data.Moon
import dev.kuntal.cockpit.data.MotionMode
import dev.kuntal.cockpit.data.Standby
import dev.kuntal.cockpit.data.Units
import dev.kuntal.cockpit.data.VehicleUiState
import dev.kuntal.cockpit.ui.components.DemoMark
import dev.kuntal.cockpit.ui.components.FordMark
import dev.kuntal.cockpit.ui.components.FordOvalBlue
import dev.kuntal.cockpit.ui.components.FordPaths
import dev.kuntal.cockpit.ui.components.Txt
import dev.kuntal.cockpit.ui.components.TxtR
import dev.kuntal.cockpit.ui.components.at
import dev.kuntal.cockpit.ui.shell.DATE_FORMAT
import dev.kuntal.cockpit.ui.theme.CockpitFonts
import dev.kuntal.cockpit.R
import dev.kuntal.cockpit.ui.theme.Drawing
import dev.kuntal.cockpit.ui.theme.rememberDrawing
import dev.kuntal.cockpit.ui.components.PictureFrame
import dev.kuntal.cockpit.ui.theme.PictureSlot
import dev.kuntal.cockpit.ui.theme.homeScene
import dev.kuntal.cockpit.ui.theme.ownPicture
import dev.kuntal.cockpit.ui.theme.LocalPalette
import dev.kuntal.cockpit.ui.theme.LocalSettings
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Standby: a big clock, the date and four quiet facts, after the idle timeout. Any touch wakes it. The clock drifts a few pixels
 * every minute so a still image never burns into the panel. Outside temperature and doors come from the Canbox (mock while Demo
 * data is on), the battery from OBD, the last trip from the trip history; anything unknown shows a dash.
 * [onPlain]: whether the look's full-screen picture is away, for the canvas round it.
 */
@Composable
fun StandbyScreen(state: State<VehicleUiState>, canbox: State<CanboxState?>, lastTripKm: Double?, onPlain: (Boolean) -> Unit = {}, onWake: () -> Unit) {
    val p = LocalPalette.current
    val st = LocalSettings.current
    val cond = CockpitFonts.Condensed
    var now by remember { mutableStateOf(if (DebugHooks.snapshot) LocalDateTime.of(2026, 10, 30, 21, 47) else LocalDateTime.now()) }
    LaunchedEffect(Unit) { while (!DebugHooks.snapshot) { now = LocalDateTime.now(); delay(60_000L - (System.currentTimeMillis() % 60_000L) + 50) } }
    val own = ownPicture(PictureSlot.Standby)
    val night = !DebugHooks.snapshot && Standby.isNight(now.hour)
    val art = p.skin?.art
    // by day the look's world goes on behind the clock; at night it is the quiet picture of the same world asleep, under tonight's moon
    val scene = homeScene().takeIf { own == null && !(night && art != null) }
    val alone = scene == null
    DisposableEffect(alone) { onPlain(alone); onDispose { onPlain(false) } }
    val beside = scene == null && (art != null || own != null)      // a picture keeps the right half, the time stands beside it
    val (dx, dy) = if (DebugHooks.snapshot) 0 to 0 else Standby.driftPx(now.hour * 60 + now.minute)

    Box(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null, onClick = onWake)) {
        // blink of the colon: toggled once a second by a state, never a per-frame animation
        var colon by remember { mutableStateOf(true) }
        LaunchedEffect(Unit) { while (!DebugHooks.snapshot) { delay(1_000); colon = !colon } }

        if (scene != null) SceneClock(scene, now, night, colon, Modifier.at(dx, dy))
        else Box(Modifier.at(dx, dy).size(1280.dp, 800.dp)) {
            if (own != null) PictureFrame(own, Modifier.at(760, 130).size(430.dp, 430.dp).graphicsLayer { alpha = ART_ALPHA })
            else if (p.fordMark) Box(Modifier.at(534, 120)) { FordMark(76) }
            else if (art != null) QuietPicture(art.figures, Modifier.at(if (art.figures.framed) 740 else 810, 40).size(470.dp, 546.dp))
            else Canvas(Modifier.at(604, 124).size(72.dp)) { rotate(45f) { drawRect(p.cyan, Offset(size.width * .18f, size.height * .18f), Size(size.width * .64f, size.height * .64f)) } }
            val across = if (beside) 720 else 1280
            Txt(DATE_FORMAT.format(now), 19, 21, p.dim, Modifier.at(0, if (beside) 212 else 256).width(across.dp), align = TextAlign.Center)
            val size = when { !beside -> 340; p.skin?.wide == true -> 205; else -> 270 }
            val hh = Fmt.clock(now.hour, now.minute, st.clock)
            val (h, m) = hh.substringBefore(':') to hh.substringAfter(':')
            // 340 sp of full white is a lamp in a dark cabin: the dim text colour from 20:00 to 06:00, 85 % white by day. (The quick
            // panel's Night switch dims every screen, this one included, on top of that.)
            val face = if (night) p.dim else p.text.copy(alpha = .85f)
            val colonFace = face.copy(alpha = face.alpha * if (colon) 1f else .25f)
            Row(Modifier.at(0, 238).width(across.dp), horizontalArrangement = Arrangement.Center) {
                Txt(h, size, 279, face, family = cond, weight = FontWeight.Bold, letterSpacing = 4.08.sp)
                Txt(":", size, 279, colonFace, Modifier.padding(horizontal = 6.dp).offset(y = (-37).dp), cond, FontWeight.Bold, letterSpacing = 4.08.sp)
                Txt(m, size, 279, face, family = cond, weight = FontWeight.Bold, letterSpacing = 4.08.sp)
            }
        }
        // beside a picture the hint stands under the time: on the picture it could not be read
        if (beside) Txt("Tap to wake", 22, 26, p.dim, Modifier.at(0, 530).width(720.dp), align = TextAlign.Center)
        else TxtR("Tap to wake", 22, 26, p.text.copy(alpha = .9f), 1190, 68, 300)
        val hasCanbox by remember { derivedStateOf { canbox.value != null } }
        if (hasCanbox) DemoMark(90, 66)          // outside temperature and doors come from the mock Canbox

        // the strip of four facts
        Box(Modifier.at(90, 600).size(1100.dp, 1.dp).background(p.hair))
        if (!st.carData) {
            // Cockpit Lite: no temperature, battery or doors to show, so the two figures it has, at the two ends
            val tripA by remember(state, st.speedUnit) { derivedStateOf { Fmt.distance(state.value.trip.distanceKm, st.speedUnit) } }
            Fact(90, "Trip A", tripA, Fmt.distUnit(st.speedUnit))
            LastTrip(lastTripKm)
            return@Box
        }
        for (x in listOf(351, 640, 928)) Box(Modifier.at(x, 601).size(1.dp, 109.dp).background(p.hairSoft))
        // Read through derived states: the readings arrive at 20 Hz and the clock screen recomposed whole for each one; now only when
        // a shown figure changes.
        val outside by remember(st.tempUnit) {
            derivedStateOf { (canbox.value?.outsideC ?: state.value.sample?.ambientC)?.let { Fmt.temp(it, st.tempUnit) } }
        }
        Fact(90, "Outside", outside ?: Fmt.DASH, Units.label(st.tempUnit).takeIf { outside != null })
        val volts by remember { derivedStateOf { state.value.sample?.batteryV?.let { Fmt.dec(it, 1) } } }
        Fact(379, "12 V battery", volts ?: Fmt.DASH, "V".takeIf { volts != null })
        // open doors as a count ("2 open"): "Front right door open" at 48 sp ran across the Last trip column
        val doors by remember { derivedStateOf { canbox.value?.let(::doorFact) } }
        Fact(668, "Doors", doors?.first ?: Fmt.DASH, doors?.second)
        LastTrip(lastTripKm)
    }
}

@Composable
private fun LastTrip(km: Double?) {
    val u = LocalSettings.current.speedUnit
    Fact(1190, "Last trip", km?.let { Fmt.distance(it, u) } ?: Fmt.DASH, Fmt.distUnit(u).takeIf { km != null }, alignEnd = true)
}

/** The Doors fact: "2" with "open", or "Locked" / "Unlocked" / "Closed" with no unit. */
private fun doorFact(c: CanboxState): Pair<String, String?> {
    val open = c.doorsOpen.size
    return if (open > 0) open.toString() to "open" else (if (c.locked == true) "Locked" else if (c.locked == false) "Unlocked" else "Closed") to null
}

@Composable
private fun Fact(x: Int, label: String, value: String, unit: String?, alignEnd: Boolean = false) {
    val p = LocalPalette.current
    val cond = CockpitFonts.Condensed
    if (alignEnd) {
        TxtR(label, 19, 21, p.dim, x, 620, 232)
        dev.kuntal.cockpit.ui.components.BaselineRow(x, 687, gap = 6, alignEnd = true) {
            Txt(value, 48, 43, p.text, family = cond, weight = FontWeight.Bold, tnum = true)
            if (unit != null) Txt(unit, 23, 28, p.dim, family = cond)
        }
    } else {
        Txt(label, 19, 21, p.dim, Modifier.at(x, 620))
        dev.kuntal.cockpit.ui.components.ValueUnit(x, 687, value = { Txt(value, 48, 43, p.text, family = cond, weight = FontWeight.Bold, tnum = true) }, unit = { if (unit != null) Txt(unit, 23, 28, p.dim, family = cond) })
    }
}

/**
 * Boot splash (design: boot.html, 3.6 s): the oval scales in, the ring sweeps round, the script wipes in, a sheen crosses, "Welcome"
 * rises and a bar fills. Transform and alpha only. Any touch skips it; Reduced motion shows the finished frame briefly instead.
 */
@Composable
fun BootScreen(io: CoroutineDispatcher = Dispatchers.IO, onDone: () -> Unit) {
    val p = LocalPalette.current
    val st = LocalSettings.current
    val cond = CockpitFonts.Condensed
    val frozen = DebugHooks.snapshot
    val reduced = st.motion == MotionMode.Reduced
    val t = remember { mutableLongStateOf(if (frozen || reduced) BootAnim.TOTAL_MS else 0L) }
    LaunchedEffect(Unit) {
        if (frozen) return@LaunchedEffect
        if (reduced) { delay(900); onDone(); return@LaunchedEffect }
        // A look's start-up pictures are decoded first (at most half a second, so a bad file never holds the start): the closed
        // one is only seen for its first 1.9 s, and the clock used to run while it was still loading (night review L17).
        p.skin?.art?.boot?.let { boot ->
            kotlinx.coroutines.withTimeoutOrNull(ART_WAIT_MS) {
                while (SkinArtCache.of(boot.before) == null || SkinArtCache.of(boot.after) == null) withFrameNanos { }
            }
        }
        val t0 = withFrameNanos { it }
        while (true) {
            val ms = (withFrameNanos { it } - t0) / 1_000_000
            t.longValue = ms
            if (BootAnim.done(ms)) { delay(250); onDone(); break }
        }
    }
    // Home's first pictures are read while the splash plays; they used to pop in one by one after it (night review L16).
    val ctx = LocalContext.current.applicationContext
    LaunchedEffect(p.skin) { withContext(io) { SkinArtCache.warm(ctx, p.skin) } }
    Box(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null, onClick = { if (!frozen) onDone() })) {
        BootMark { t.longValue }
        // a look with drawings: its closed thing arrives, then opens
        p.skin?.art?.boot?.let { boot ->
            BootPicture(boot.before, alpha = { BootAnim.closed(t.longValue) }, scale = { 1f })
            // the open one eases in from 94 % of its size
            BootPicture(boot.after, alpha = { BootAnim.opened(t.longValue) }, scale = { OPEN_FROM + (1f - OPEN_FROM) * BootAnim.opened(t.longValue) })
        }
        BootWords { t.longValue }
        Canvas(Modifier.at(430, 578).size(420.dp, 6.dp)) {
            drawRect(p.unlit)
            drawRect(p.cyan, size = Size(size.width * BootAnim.loadBar(t.longValue), size.height))
        }
        // Cockpit Lite reads nothing from the car: its splash promised vehicle services all the same
        val starting = if (LocalSettings.current.carData) "Starting vehicle services" else "Starting up"
        Txt(starting, 20, 24, p.dim, Modifier.at(0, 598).width(1280.dp), align = TextAlign.Center)
    }
}

/** The words under the start-up picture, rising in at [t]. */
@Composable
private fun BootWords(t: () -> Long) {
    val p = LocalPalette.current
    Box(Modifier.at(0, 421).width(1280.dp).graphicsLayer { val w = BootAnim.welcome(t()); alpha = w; translationY = (1f - w) * 14.dp.toPx() }) {
        // the day's greeting (Christmas, New Year...) or Welcome, in the look's own lettering; the model only in the Ford look
        val hello = remember { Greetings.of(if (WallClock.plausible(System.currentTimeMillis())) java.time.LocalDate.now() else null) } ?: "Welcome"
        val big = if (p.skin?.wide == true) WELCOME_WIDE else WELCOME
        Txt(hello, big, big, p.text, Modifier.width(1280.dp), displayFont(big), FontWeight.SemiBold, TextAlign.Center)
        val under = if (p.fordMark) "EcoSport \u00B7 1.0 EcoBoost" else p.skin?.name ?: "Cockpit"
        Txt(under, 24, 29, p.text.copy(alpha = .8f), Modifier.at(0, 80).width(1280.dp), align = TextAlign.Center)
    }
}

/** The plain looks' mark at [t]: Ford's oval, ring and script drawn in, or the Cockpit diamond. A look with drawings shows none. */
@Composable
private fun BootMark(t: () -> Long) {
    val p = LocalPalette.current
    val paths = remember { listOf(FordPaths.OVAL, FordPaths.RING, FordPaths.SCRIPT).map { PathParser().parsePathString(it).toPath() } }
    // the mark: 560 x 201.6 at (360, 177.7)
    Canvas(Modifier.at(360, 177).size(560.dp, 202.dp)) {
        val k = size.width / FordPaths.VB_W
        val tt = t()
        if (p.skin?.art != null) return@Canvas
        if (!p.fordMark) {
            val c = Offset(size.width / 2, size.height / 2); val a = BootAnim.oval(tt)
            rotate(45f, c) { drawRect(p.cyan.copy(alpha = a), Offset(c.x - 70 * a, c.y - 70 * a), Size(140 * a, 140 * a)) }
            return@Canvas
        }
        scale(k, k, Offset.Zero) {
            val o = BootAnim.oval(tt)
            scale(.86f + .14f * o, .86f + .14f * o, Offset(FordPaths.VB_W / 2, FordPaths.VB_H / 2)) {
                drawPath(paths[0], FordOvalBlue.copy(alpha = o))
                // ring: revealed clockwise from 12 o'clock by a growing pie-shaped clip
                val r = BootAnim.ring(tt)
                if (r >= 1f) drawPath(paths[1], Color.White)
                else if (r > 0f) {
                    val cx = FordPaths.VB_W / 2; val cy = FordPaths.VB_H / 2; val rad = FordPaths.VB_W
                    val pie = Path().apply {
                        moveTo(cx, cy)
                        arcTo(androidx.compose.ui.geometry.Rect(cx - rad, cy - rad, cx + rad, cy + rad), -90f, 360f * r, false)
                        close()
                    }
                    clipPath(pie) { drawPath(paths[1], Color.White) }
                }
                val sc = BootAnim.script(tt)
                if (sc > 0f) clipRect(0f, 0f, FordPaths.VB_W * sc, FordPaths.VB_H) { drawPath(paths[2], Color.White) }
            }
        }
    }
}

/**
 * One of a look's start-up pictures, [BOOT_W] wide with its bottom edge on [BOOT_BOTTOM] and its own height from the picture's ratio:
 * the closed and the open ones then stand on one line whatever their shapes (Night Post's letter and its open envelope differ).
 * It grows from its bottom edge, as a thing that opens upwards.
 */
@Composable
private fun BootPicture(id: Int, alpha: () -> Float, scale: () -> Float) {
    val img = rememberDrawing(id) ?: return
    val h = (BOOT_W * img.height / img.width.toFloat()).toInt().coerceIn(1, BOOT_BOTTOM)
    Drawing(
        id,
        Modifier.at(BOOT_X, BOOT_BOTTOM - h).size(BOOT_W.dp, h.dp).graphicsLayer {
            val k = scale(); scaleX = k; scaleY = k; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(.5f, 1f)
        },
        alpha = alpha,
    )
}

/** A look's standby picture, its moon in the phase it has tonight where the drawing has a free one ([SkinArt.Figures.moon]). */
@Composable
private fun QuietPicture(f: SkinArt.Figures, modifier: Modifier = Modifier) {
    val moon = f.moon?.takeIf { !DebugHooks.snapshot && Moon.known(System.currentTimeMillis()) }
    val phase = remember(f) { Moon.phase(System.currentTimeMillis()) }          // once per showing: it hardly moves in a night
    Box(modifier.graphicsLayer { alpha = ART_ALPHA; compositingStrategy = CompositingStrategy.Offscreen }) {
        Drawing(f.standby, Modifier.fillMaxSize())
        if (moon != null) Canvas(Modifier.fillMaxSize()) {
            val k = size.width / DRAWN_W
            drawPath(darkSide(phase, Offset(moon.x * k, moon.y * k), moon.r * k), moon.night, blendMode = BlendMode.Multiply)
        }
    }
}

/**
 * The unlit part of a moon at [phase] (data/Moon.kt): half a circle on the dark side, closed by the line between light and dark,
 * which is half an ellipse. Seen from the northern half of the world: a growing moon is lit on its right.
 */
internal fun darkSide(phase: Float, at: Offset, r: Float): Path {
    val growing = phase < .5f
    val bulge = r * cos(phase * 2 * PI).toFloat() * if (growing) 1 else -1          // how far the line stands to the right of the middle
    return Path().apply {
        arcTo(Rect(at, r), if (growing) 90f else -90f, 180f, forceMoveTo = true)
        val end = if (growing) 1 else -1
        for (i in 0..EDGE) {
            val a = PI * i / EDGE                                                  // from where the arc ended, along the line, back to its start
            lineTo(at.x + bulge * sin(a).toFloat(), at.y - end * r * cos(a).toFloat())
        }
        close()
    }
}

private const val EDGE = 32
private const val DRAWN_W = 620f
private const val BOOT_W = 370
private const val BOOT_X = (1280 - BOOT_W) / 2
private const val BOOT_BOTTOM = 410
private const val OPEN_FROM = .94f
private const val ART_WAIT_MS = 500L
private const val WELCOME = 68
private const val WELCOME_WIDE = 56

private const val ART_ALPHA = .8f
