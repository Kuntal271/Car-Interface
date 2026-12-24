package dev.kuntal.cockpit.ui.theme

import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** Night Post: comic panels, leaning keys, brush strokes. */
internal object InkShape : SkinShape {
    override fun CacheDrawScope.card(fill: Color, p: Palette): DrawScope.() -> Unit {
        val (frame, page) = panel()
        return { drawPath(frame, p.hair); drawPath(page, fill) }
    }

    override fun CacheDrawScope.key(fill: Color, line: Color, p: Palette): DrawScope.() -> Unit = outlined(leaning(), fill, line, 2.dp.toPx())
    override fun DrawScope.bar(path: Path, color: Color, a: Float, b: Float, lit: Boolean) = stroke(path, color, a, b, dry = lit)
    override fun CacheDrawScope.page(): Path = panel().second
}

/** Highway: enamel, brushed on. Panels with scooped corners and a thin line inside; keys are one press of a flat brush; bars strings of petals. */
internal object EnamelShape : SkinShape {
    override fun CacheDrawScope.card(fill: Color, p: Palette): DrawScope.() -> Unit {
        val r = min(14.dp.toPx(), size.minDimension * .14f)
        val panel = scooped(0f, r); val liner = scooped(5.dp.toPx(), r * .86f)
        val thin = Stroke(1.4.dp.toPx()); val small = size.minDimension < SMALL.dp.toPx()
        return { drawPath(panel, fill); if (!small) drawPath(liner, p.hair, style = thin) }
    }

    override fun CacheDrawScope.key(fill: Color, line: Color, p: Palette): DrawScope.() -> Unit {
        val w = size.width; val h = size.height; val e = min(h * .36f, w * .3f); val c = min(h, w)
        val press = Path().apply {
            moveTo(e, h * .02f); cubicTo(w * .35f, -h * .02f, w * .7f, h * .01f, w - e, h * .04f)
            cubicTo(w - c * .08f, h * .06f, w, h * .25f, w, h * .5f); cubicTo(w, h * .79f, w - c * .1f, h * .96f, w - e, h * .98f)
            cubicTo(w * .65f, h * 1.02f, w * .3f, h, e * .9f, h * .97f); cubicTo(c * .08f, h * .94f, 0f, h * .76f, 0f, h * .5f)
            cubicTo(0f, h * .2f, c * .12f, h * .03f, e, h * .02f); close()
        }
        val gloss = Path().apply {
            moveTo(c * .13f, h * .52f); cubicTo(c * .12f, h * .24f, c * .24f, h * .13f, min(c * .5f, w * .4f), h * .12f)
            cubicTo(w * .35f, h * .08f, w * .5f, h * .09f, w * .62f, h * .12f)
            cubicTo(w * .45f, h * .14f, w * .3f, h * .15f, min(c * .55f, w * .42f), h * .19f)
            cubicTo(c * .3f, h * .21f, c * .2f, h * .32f, c * .13f, h * .52f); close()
        }
        val second = lerp(fill.copy(alpha = 1f), Color.White, if (fill == p.accent) .6f else .28f).copy(alpha = if (fill.alpha > .9f) .85f else .16f)
        val ring = Stroke(1.5.dp.toPx())
        return {
            drawPath(press, fill)
            if (fill.alpha > 0f) drawPath(gloss, second)
            if (line != Color.Transparent) drawPath(press, line, style = ring)
        }
    }

    /** One-stroke petals, all pointing the way the value grows. */
    override fun DrawScope.bar(path: Path, color: Color, a: Float, b: Float, lit: Boolean) {
        val h = size.height
        val n = (size.width / (h * 1.1f)).roundToInt().coerceIn(1, PETALS); val step = size.width / n
        path.rewind()
        var i = (a / step).toInt()
        while (i * step < b - 1f) {
            val x = maxOf(a, i * step - if (i == 0) 0f else step * .3f)
            petal(path, x, min(b, (i + 1) * step) - x, h, ((b - i * step) / step).coerceIn(.45f, 1f)); i++
        }
        drawPath(path, color)
        if (lit && b - a > h) drawRect(Color.White.copy(alpha = .32f), Offset(a + h * .4f, h * .2f), Size(b - a - h * .9f, h * .1f))
    }

    private fun petal(path: Path, x: Float, l: Float, tall: Float, k: Float) {
        val y = tall / 2; val h = tall * k
        path.moveTo(x, y); path.cubicTo(x + l * .25f, y - h * .1f, x + l * .4f, y - h * .5f, x + l * .7f, y - h * .5f)
        path.cubicTo(x + l * .9f, y - h * .5f, x + l, y - h * .28f, x + l, y)
        path.cubicTo(x + l, y + h * .28f, x + l * .9f, y + h * .5f, x + l * .7f, y + h * .5f)
        path.cubicTo(x + l * .4f, y + h * .5f, x + l * .25f, y + h * .1f, x, y); path.close()
    }

    override fun CacheDrawScope.page(): Path = scooped(0f, 14.dp.toPx())
    private const val PETALS = 60
}

/** Monsoon: cut paper. Snipped corners, no two alike; a backing sheet shows at the right and bottom; the top and left edges catch the light. */
internal object PaperShape : SkinShape {
    override fun CacheDrawScope.card(fill: Color, p: Palette): DrawScope.() -> Unit {
        val sheet = snipped(1f); val backing = snipped(1f, grow = 3.dp.toPx())
        val lit = rim(sheet); val shade = Color.Black.copy(alpha = .4f); val under = lerp(p.bg, p.s1, .35f); val edge = p.blue.copy(alpha = .6f)
        val dx = 4.dp.toPx(); val dy = 6.dp.toPx(); val small = size.minDimension < SMALL.dp.toPx()
        return {
            if (!small) { translate(dx, dy) { drawPath(sheet, shade) }; drawPath(backing, under) }
            drawPath(sheet, fill); drawPath(lit, edge)
        }
    }

    /** One end on a slant and one notch in the foot: the notch every icon of the set has too. */
    override fun CacheDrawScope.key(fill: Color, line: Color, p: Palette): DrawScope.() -> Unit {
        val w = size.width; val h = size.height; val c = h * .1f; val slant = min(h * .11f, 8.dp.toPx())
        val n = min(5.dp.toPx(), h * .09f); val at = w * .82f
        val sheet = Path().apply {
            moveTo(c, 0f); lineTo(w - slant * .6f, h * .02f); lineTo(w, c); lineTo(w - slant, h)
            lineTo(at + n * .6f, h); lineTo(at, h - n); lineTo(at - n * .6f, h)
            lineTo(c * .8f, h * .98f); lineTo(0f, h - c); lineTo(h * .02f, c); close()
        }
        if (fill.alpha == 0f && line == Color.Transparent) return {}       // a row in a list, not a key
        val lit = rim(sheet); val solid = fill.alpha > .9f; val main = fill == p.accent
        val under = if (main) lerp(p.accent, Color.Black, .3f) else Color.Black.copy(alpha = .4f)
        val edge = if (main) lerp(p.accent, Color.White, .6f) else p.sky.copy(alpha = .5f)
        val dy = 4.dp.toPx(); val ring = Stroke(1.5.dp.toPx())
        return {
            if (solid) translate(dy * .5f, dy) { drawPath(sheet, under) }
            drawPath(sheet, fill); drawPath(lit, edge)
            if (line != Color.Transparent) drawPath(sheet, line, style = ring)
        }
    }

    /** A slot cut through the card, and a strip of bright paper laid in it. */
    override fun DrawScope.bar(path: Path, color: Color, a: Float, b: Float, lit: Boolean) {
        val h = size.height; val slant = if (lit) min(h * .4f, (b - a) * .5f) else 1.dp.toPx(); val c = min(h * .2f, (b - a) * .2f)
        path.rewind()
        path.moveTo(a + c, 0f); path.lineTo(b, h * .03f); path.lineTo(b - slant, h * .98f); path.lineTo(a + c, h * .96f)
        path.lineTo(a, h * .78f); path.lineTo(a + c * .3f, h * .2f); path.close()
        drawPath(path, color)
        if (lit && b - a > h) drawRect(Color.White.copy(alpha = .55f), Offset(a + c, 0f), Size(b - a - c - 1.dp.toPx(), 1.4.dp.toPx()))
    }

    override fun CacheDrawScope.page(): Path = snipped(1f)

    /** The sheet: each corner one straight snip of its own size, each long edge a pixel off true somewhere along it. */
    private fun CacheDrawScope.snipped(k: Float, grow: Float = 0f): Path {
        val w = size.width + grow; val h = size.height + grow; val u = min(1.dp.toPx(), size.minDimension / 60f) * k; val o = -grow * .2f
        return Path().apply {
            moveTo(o + 9 * u, o); lineTo(w * .37f, 1.2f * u); lineTo(w - 8 * u, o); lineTo(w, 8 * u); lineTo(w - 1.2f * u, h * .46f)
            lineTo(w, h - 10 * u)
            lineTo(w - 11 * u, h); lineTo(w * .57f, h - 1.2f * u); lineTo(7 * u, h); lineTo(o, h - 8 * u); lineTo(1.2f * u, h * .59f)
            lineTo(o, 10 * u); close()
        }
    }

    /** The sliver of a sheet's top and left edges that the light behind catches. */
    private fun CacheDrawScope.rim(sheet: Path): Path = Path().apply {
        op(sheet, Path().apply { addPath(sheet, Offset(1.2.dp.toPx(), 1.5.dp.toPx())) }, PathOperation.Difference)
    }
}

/** Jantar: engraved brass and enamel. Corners step in by a quarter circle; keys carry one cut groove; bars are divided scales with an index. */
internal object EngravedShape : SkinShape {
    override fun CacheDrawScope.card(fill: Color, p: Palette): DrawScope.() -> Unit {
        val r = min((if (size.minDimension < ORNATE.dp.toPx()) 11 else 19).dp.toPx(), size.minDimension * .16f)
        return outlined(scooped(0f, r, bow = 0f), fill, p.hair, 1.6.dp.toPx())
    }

    override fun CacheDrawScope.key(fill: Color, line: Color, p: Palette): DrawScope.() -> Unit {
        val w = size.width; val h = size.height; val c = min(12.dp.toPx(), h * .21f); val i = min(5.5.dp.toPx(), h * .1f)
        val plate = chamfered(0f, c)
        val groove = Path().apply { moveTo(c * 1.3f, h - i); lineTo(w - c - i * .4f, h - i); lineTo(w - i, h - c - i * .4f); lineTo(w - i, c * 1.3f) }
        val cut = Stroke(1.8.dp.toPx()); val ring = Stroke(1.6.dp.toPx())
        val main = fill == p.accent
        val edge = if (line != Color.Transparent) line else if (main) Color.Transparent else p.hair.copy(alpha = p.hair.alpha * .7f)
        if (fill.alpha == 0f && line == Color.Transparent) return {}       // a row in a list, not a key
        val engraved = if (main) p.onAccent.copy(alpha = .5f) else p.hair.copy(alpha = p.hair.alpha * .8f)
        return {
            drawPath(plate, fill)
            if (edge != Color.Transparent) drawPath(plate, edge, style = ring)
            drawPath(groove, engraved, style = cut)
        }
    }

    override fun DrawScope.bar(path: Path, color: Color, a: Float, b: Float, lit: Boolean) {
        val h = size.height; val u = 1.dp.toPx()
        if (!lit) {
            drawRect(color, Offset(a, h - 2 * u), Size(b - a, 2 * u))
            val gap = DIVISION * u
            var i = 0
            while (a + i * gap < b) { val t = h * if (i % FIFTH == 0) .8f else .42f; drawRect(color, Offset(a + i * gap, h - t), Size(1.8f * u, t)); i++ }
            return
        }
        drawRect(color, Offset(a, h * .2f), Size(b - a, h * .8f))
        if (b - a < h) return
        drawRect(Color.Black.copy(alpha = .5f), Offset(a + 3 * u, h * .72f), Size((b - a) * .7f, 1.6f * u))
        // the index: a roof-topped slip of the same colour, cut free of the fill
        drawRect(Color.Black.copy(alpha = .6f), Offset(b - 9 * u, 0f), Size(2 * u, h))
        path.rewind(); path.moveTo(b - 7 * u, h * .16f); path.lineTo(b - 3.5f * u, 0f); path.lineTo(b, h * .16f); path.lineTo(b, h)
        path.lineTo(b - 7 * u, h); path.close()
        drawPath(path, color)
    }

    override fun CacheDrawScope.page(): Path = scooped(0f, 19.dp.toPx(), bow = 0f)
    private const val DIVISION = 10
    private const val FIFTH = 5
    private const val ORNATE = 160
}

/** Konkan: a screen print. Every surface is a block cut with a knife, over a second ink pulled a little out of register. */
internal object PrintShape : SkinShape {
    override fun CacheDrawScope.card(fill: Color, p: Palette): DrawScope.() -> Unit = printed(block(), fill, p.blue.copy(alpha = .55f), 3.dp.toPx())

    override fun CacheDrawScope.key(fill: Color, line: Color, p: Palette): DrawScope.() -> Unit {
        val b = block()
        if (fill.alpha == 0f && line == Color.Transparent) return {}       // a row in a list, not a key
        if (fill.alpha > .9f) return printed(b, fill, p.blue.copy(alpha = .6f), 2.5.dp.toPx())
        return outlined(b, fill, if (line != Color.Transparent) line else p.hair, 1.5.dp.toPx())
    }

    private fun printed(b: Path, fill: Color, second: Color, off: Float): DrawScope.() -> Unit =
        { translate(off, off * 1.15f) { drawPath(b, second) }; drawPath(b, fill) }

    /** Kerb stones: the lit ones full height and a little askew, the rest low. */
    override fun DrawScope.bar(path: Path, color: Color, a: Float, b: Float, lit: Boolean) {
        val h = size.height; val pitch = STONE.dp.toPx(); val gap = 3.dp.toPx()
        val top = if (lit) 0f else h * .33f; val foot = if (lit) h else h * .67f
        path.rewind()
        var i = (a / pitch).toInt()
        while (i * pitch < b) {
            val l = maxOf(a, i * pitch); val r = min(b, (i + 1) * pitch - gap); val s = drift(i, 3) * 1.2.dp.toPx()
            if (r - l > gap) {
                path.moveTo(l, top); path.lineTo(r, top + abs(s) * .5f)
                path.lineTo((r + s).coerceAtMost(b), foot); path.lineTo((l + s).coerceAtLeast(a), foot); path.close()
            }
            i++
        }
        drawPath(path, color)
    }

    override fun CacheDrawScope.page(): Path = block()

    /** Four corners nicked at 45 degrees, and one point in each long edge that drifts. */
    private fun CacheDrawScope.block(): Path {
        val w = size.width; val h = size.height; val seed = w.roundToInt() * 7 + h.roundToInt(); val u = 1.dp.toPx(); val m = min(h * .12f, 8 * u)
        fun nick(i: Int) = m * (.75f + .25f * drift(i, seed))
        fun d(i: Int) = 1.4f * u * drift(i + 8, seed)
        return Path().apply {
            moveTo(nick(0), 0f); lineTo(w * .5f, d(0)); lineTo(w - nick(1), 0f); lineTo(w, nick(2)); lineTo(w + d(1), h * .5f); lineTo(w, h - nick(3))
            lineTo(w - nick(4), h); lineTo(w * .52f, h + d(2)); lineTo(nick(5), h); lineTo(0f, h - nick(6)); lineTo(d(3), h * .4f); lineTo(0f, nick(7)); close()
        }
    }

    /** -1..1, always the same for the same [i] and [seed]. */
    private fun drift(i: Int, seed: Int): Float { val x = sin(seed * 12.9898 + i * 78.233) * 43_758.5453; return ((x - floor(x)) * 2 - 1).toFloat() }
    private const val STONE = 20
}

/** A surface of [fill] with an outline when it has one. */
internal fun CacheDrawScope.outlined(shape: Path, fill: Color, line: Color, width: Float): DrawScope.() -> Unit {
    val w = Stroke(width)
    return { drawPath(shape, fill); if (line != Color.Transparent) drawPath(shape, line, style = w) }
}

/** A plate whose corners are scooped out by a quarter circle of [r]; each edge bows out by [bow] px, as a hand-cut one does. */
private fun CacheDrawScope.scooped(inset: Float, r: Float, bow: Float = 1.2f): Path {
    val a = inset; val b = inset; val c = size.width - inset; val d = size.height - inset; val mx = size.width / 2; val my = size.height / 2
    fun Path.scoop(cx: Float, cy: Float, from: Float) = arcTo(Rect(Offset(cx, cy), r), from, -90f, false)
    return Path().apply {
        moveTo(a + r, b); quadraticTo(mx, b - bow, c - r, b); scoop(c, b, 180f); quadraticTo(c + bow, my, c, d - r); scoop(c, d, 270f)
        quadraticTo(mx, d + bow, a + r, d); scoop(a, d, 0f); quadraticTo(a - bow, my, a, b + r); scoop(a, b, 90f); close()
    }
}

/** A plate with its corners cut off by [c]. */
private fun CacheDrawScope.chamfered(inset: Float, c: Float): Path {
    val l = inset; val t = inset; val r = size.width - inset; val b = size.height - inset; val k = (c - inset * .4f).coerceAtLeast(0f)
    return Path().apply {
        moveTo(l + k, t); lineTo(r - k, t); lineTo(r, t + k); lineTo(r, b - k); lineTo(r - k, b); lineTo(l + k, b); lineTo(l, b - k); lineTo(l, t + k); close()
    }
}

/** A rounded plate's outline, for a picture in a look with no shape of its own. */
internal fun CacheDrawScope.rounded(radius: Float): Path =
    Path().apply { addRoundRect(RoundRect(Rect(Offset.Zero, size), CornerRadius(radius))) }

private const val SMALL = 90
