package dev.kuntal.cockpit.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.kuntal.cockpit.DebugHooks
import dev.kuntal.cockpit.data.CanboxState
import dev.kuntal.cockpit.data.Fmt
import dev.kuntal.cockpit.data.Radar
import dev.kuntal.cockpit.ui.components.BaselineRow
import dev.kuntal.cockpit.ui.components.DemoMark
import dev.kuntal.cockpit.ui.components.OptionChip
import dev.kuntal.cockpit.ui.components.Ic
import dev.kuntal.cockpit.ui.components.Icon
import dev.kuntal.cockpit.ui.components.PillBtn
import dev.kuntal.cockpit.ui.components.StaticLayer
import dev.kuntal.cockpit.ui.components.TabPills
import dev.kuntal.cockpit.ui.components.Txt
import dev.kuntal.cockpit.ui.components.TxtR
import dev.kuntal.cockpit.ui.components.ValueUnit
import dev.kuntal.cockpit.ui.components.WaitingCard
import dev.kuntal.cockpit.ui.components.at
import dev.kuntal.cockpit.ui.components.baselineAt
import dev.kuntal.cockpit.ui.components.card
import dev.kuntal.cockpit.ui.components.drawCarTop
import dev.kuntal.cockpit.ui.components.pill
import dev.kuntal.cockpit.ui.components.rememberCarArt
import dev.kuntal.cockpit.ui.theme.CockpitFonts
import dev.kuntal.cockpit.ui.theme.LocalPalette

private enum class ParkView(val label: String) { Rear("Rear"), Around("360\u00B0"), Front("Front") }

/**
 * Parking: a camera-style view with distance guidelines, an obstacle marker and the sensor readout, from a radar source (a
 * labelled mock until the Canbox radar frames are read). There is no camera stream here: the unit's own camera app owns the
 * camera, so the "feed" is a drawn stand-in and the button opens the real camera app.
 */
@Composable
fun ParkingScreen(radar: State<Radar?>, reverse: State<Boolean>, onExit: () -> Unit, onOpenCamera: () -> Unit) {
    val p = LocalPalette.current
    val cond = CockpitFonts.Condensed
    val have by remember { derivedStateOf { radar.value != null } }
    if (!have) {
        Box(Modifier.fillMaxSize()) {
            WaitingCard(24, 80, 1120, 696, Ic.Park, "Waiting for Canbox", "No parking sensor data yet. The radar and distances appear here once the unit shares them.")
            PillBtn(504, 560, 280, "Open the camera app", onOpenCamera, ic = Ic.Camera, primary = true)
            PillBtn(1000, 712, 156, "Back", onExit)
        }
        return
    }
    var view by rememberSaveable { mutableStateOf(ParkView.Rear) }
    var guides by rememberSaveable { mutableStateOf(true) }
    val art = rememberCarArt()

    Box(Modifier.fillMaxSize()) {
        // camera stand-in: card, drawn stripes, guidelines
        StaticLayer {
            Box(Modifier.at(24, 80).size(850.dp, 696.dp).card())
            Canvas(Modifier.at(25, 81).size(848.dp, 694.dp)) {
                val r = 24.dp.toPx()
                val clip = Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(0f, 0f, size.width, size.height, CornerRadius(r))) }
                clipPath(clip) {
                    drawRect(Brush.verticalGradient(0f to p.bgTop, .6f to p.bg, 1f to p.s1))
                    val d = 1.dp.toPx(); val step = 22f * d * 1.4142f
                    var x = -size.height
                    while (x < size.width) { drawLine(p.blue.copy(alpha = .10f), Offset(x, 0f), Offset(x + size.height, size.height), 2.8f * d); x += step }
                }
            }
            Txt("Parking", 48, 48, p.text, Modifier.at(898, 84), cond, FontWeight.SemiBold)
            Box(Modifier.at(898, 208).size(358.dp, 288.dp).card())
            // every sensor, front and rear (this card held Beep volume and Brightness sliders that changed nothing)
            Box(Modifier.at(898, 508).size(358.dp, 192.dp).card())
            Txt("Front", 21, 25, p.text, Modifier.baselineAt(922, 508 + 40), weight = FontWeight.SemiBold)
            Txt("Rear", 21, 25, p.text, Modifier.baselineAt(922, 604 + 40), weight = FontWeight.SemiBold)
            Box(Modifier.at(922, 604).size(310.dp, 1.dp).background(p.hairSoft))
        }
        Guidelines(guides)
        OptionChip(704, 146, 150, "Guidelines", null, guides, { guides = !guides })
        // live badge (the stand-in says so: this is not a camera image)
        Row(Modifier.at(44, 98).height(32.dp).pill(fill = p.bg.copy(alpha = .62f), border = p.cyan).padding(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Canvas(Modifier.size(10.dp)) { drawCircle(p.cyan) }
            Txt(if (DebugHooks.snapshot) "Rear camera \u00B7 live" else "Camera view", 18, 22, p.cyan, weight = FontWeight.SemiBold)
        }
        DemoMark(280, 98)

        TxtR(if (view == ParkView.Front) "Front view" else "Rear view", 19, 21, p.dim, 854, 102, 160)
        // obstacle marker, on the bumper the view looks at (the Front tab showed the rear obstacle)
        val obj by remember(view) {
            derivedStateOf {
                radar.value?.let { r ->
                    if (frontSide(view, r)) r.frontIndex?.let { i -> i to r.nearestFrontM } else r.rearIndex?.let { i -> i to r.nearestRearM }
                }
            }
        }
        obj?.let { (idx, d) ->
            val cx = 24f + 425f
            val bx = cx + floatArrayOf(-186f, -93f, 93f, 186f)[idx]
            val cy = 80f + (yFor(d ?: 1.8) - 27f)
            Box(Modifier.at((bx - 65).toInt(), (cy - 31).toInt()).size(130.dp, 62.dp)) {
                Canvas(Modifier.fillMaxSize()) {
                    drawRect(p.warn.copy(alpha = .12f)); drawRect(p.warn, style = Stroke(2.5f.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(7.dp.toPx(), 6.dp.toPx()))))
                }
                Row(Modifier.at(15, 14).size(100.dp, 34.dp).pill(fill = p.warn, border = Color.Transparent), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) { Txt("Object", 22, 27, p.onWarn, weight = FontWeight.SemiBold) }
            }
        }

        // right panel
        val rev by remember { derivedStateOf { reverse.value } }
        Box(Modifier.at(1212, 90).size(44.dp, 44.dp).pill(fill = if (rev) p.accent else Color.Transparent, border = if (rev) Color.Transparent else p.hair), contentAlignment = Alignment.Center) {
            Txt("R", 26, 30, if (rev) p.onAccent else p.dim, weight = FontWeight.SemiBold)
        }
        TabPills(898, 148, ParkView.entries, view, { it.label }) { view = it }

        val near by remember { derivedStateOf { val r = radar.value; when (view) { ParkView.Rear -> r?.nearestRearM; ParkView.Front -> r?.nearestFrontM; ParkView.Around -> listOfNotNull(r?.nearestRearM, r?.nearestFrontM).minOrNull() } } }
        Txt(when (view) { ParkView.Rear -> "Rear sensors"; ParkView.Front -> "Front sensors"; ParkView.Around -> "All sensors" }, 19, 21, p.dim, Modifier.at(916, 227))
        if ((near ?: 9.0) < 0.8) Row(Modifier.at(1165, 222).size(73.dp, 32.dp).background(p.warn, androidx.compose.foundation.shape.RoundedCornerShape(50)), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) { Txt("Close", 18, 22, p.onWarn, weight = FontWeight.SemiBold) }
        Canvas(Modifier.at(0, 0).fillMaxSize()) {
            val u = 1.dp.toPx(); val r = radar.value ?: return@Canvas
            withTransform({ scale(u, u, Offset.Zero); translate(916f + 8.8f, 260f); scale(0.3788f, 0.3788f, Offset.Zero); translate(-30f, -32f) }) {
                drawCarTop(art, CanboxState(radar = r), p, front = view != ParkView.Rear, rear = view != ParkView.Front)
            }
        }
        // nothing within range reads "Clear", not "\u2013 m"
        ValueUnit(
            1044, 386,
            value = { Txt(near?.let { Fmt.dec(it, 1) } ?: "Clear", 72, 65, p.text, family = cond, weight = FontWeight.SemiBold) },
            unit = { if (near != null) Txt("m", 23, 28, p.dim, family = cond) },
        )
        val place by remember(view) {
            derivedStateOf { radar.value?.let { r -> Radar.place(if (frontSide(view, r)) r.frontIndex else r.rearIndex) } ?: "Clear" }
        }
        Txt(if (near == null) "No obstacle" else place, 19, 21, p.dim, Modifier.at(1044, 397))

        SensorRow(508, { radar.value?.front })
        SensorRow(604, { radar.value?.rear })

        PillBtn(898, 712, 358, if (rev) "Exit \u00B7 out of reverse" else "Exit", onExit, h = 64, enabled = !rev)
    }
}

/** Whether the readout speaks of the front bumper: the Front view, or 360° when the nearest obstacle is in front. */
private fun frontSide(view: ParkView, r: Radar): Boolean = when (view) {
    ParkView.Front -> true
    ParkView.Rear -> false
    ParkView.Around -> (r.nearestFrontM ?: Double.MAX_VALUE) < (r.nearestRearM ?: Double.MAX_VALUE)
}

/** Four sensors of one bumper, left to right, at design y [top]: dim when clear, brighter and then amber as an obstacle nears. */
@Composable
private fun SensorRow(top: Int, levels: () -> List<Int>?) {
    val p = LocalPalette.current
    Canvas(Modifier.at(922, top + 56).size(310.dp, 24.dp)) {
        val d = 1.dp.toPx(); val w = 70f * d; val gap = 10f * d
        val l = levels()
        for (i in 0 until SENSORS) {
            val c = when (l?.getOrNull(i)) { 3 -> p.warn; 2 -> p.cyan; 1 -> p.sky; else -> p.hairSoft }
            drawRoundRect(c, Offset(i * (w + gap), 0f), androidx.compose.ui.geometry.Size(w, 24 * d), CornerRadius(8 * d))
        }
    }
}

private const val SENSORS = 4

private const val LABEL_MAX_X = 874 - 16 - 64       // camera card's right edge, padding, width of "0.5 m"
private fun half(y: Float) = 70f + (y - 200f) * 0.78f

/** Distance (m) to the y of the design's guideline bars: 0.5 m = 520, 1 m = 390, 2 m = 270 (card coordinates). */
private fun yFor(m: Double): Float = when {
    m <= 0.5 -> 520f
    m <= 1.0 -> (520 + (m - 0.5) / 0.5 * (390 - 520)).toFloat()
    else -> (390 + (m - 1.0) / 1.0 * (270 - 390)).toFloat().coerceAtLeast(270f)
}

@Composable
private fun Guidelines(show: Boolean) {
    if (!show) return
    val p = LocalPalette.current
    val cond = CockpitFonts.Condensed
    val cx = 425f
    // clipped to the card: the guides used to poke out of its rounded corners
    Canvas(Modifier.at(24, 80).size(850.dp, 696.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(24.dp))) {
        val d = 1.dp.toPx()
        fun path(build: Path.() -> Unit) = Path().apply(build)
        // corridor edges (dashed) and the predicted path (solid, mirror symmetric)
        val edge = path { moveTo((cx - half(230f)) * d, 230f * d); lineTo((cx - half(660f)) * d, 660f * d); moveTo((cx + half(230f)) * d, 230f * d); lineTo((cx + half(660f)) * d, 660f * d) }
        drawPath(edge, p.sky, style = Stroke(5 * d, pathEffect = PathEffect.dashPathEffect(floatArrayOf(14 * d, 10 * d))))
        val traj = path {
            moveTo((cx - half(660f) * .72f) * d, 660f * d); quadraticTo((cx - half(450f) * .72f) * d, 430f * d, (cx - half(250f) * .72f) * d, 250f * d)
            moveTo((cx + half(660f) * .72f) * d, 660f * d); quadraticTo((cx + half(450f) * .72f) * d, 430f * d, (cx + half(250f) * .72f) * d, 250f * d)
        }
        drawPath(traj, p.cyan, style = Stroke(5 * d))
        for (y in floatArrayOf(270f, 390f, 520f)) { val h = half(y); drawLine(p.cyan, Offset((cx - h) * d, y * d), Offset((cx + h) * d, y * d), 8 * d) }
    }
    for ((y, label) in listOf(270f to "2.0", 390f to "1.0", 520f to "0.5")) {
        val h = half(y)
        // 44 px right of the bar's end, clear of the dashed corridor edge; the number and "m" share a baseline, 4 px apart.
        // The nearest bar is the widest: its label is held 16 px inside the camera card (it used to run over the card's edge).
        BaselineRow(minOf((24 + cx + h + 44).toInt(), LABEL_MAX_X), (80 + y + 6).toInt(), gap = 4) {
            Txt(label, 32, 38, p.text, family = cond, weight = FontWeight.Bold, tnum = true)
            Txt("m", 22, 26, p.dim)
        }
    }
}
