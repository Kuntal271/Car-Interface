package dev.kuntal.cockpit.ui.theme

import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/*
 * What lies behind the screens of the looks that have no drawings: one idea each, drawn in code in the look's own colours and faint
 * enough to read text over. Worked out once per size; a k of 1 is a 1280 px wide screen.
 */

private val CacheDrawScope.k get() = size.width / DESIGN_W

/** Dial: the graduations of one great instrument whose centre is off the bottom right corner. */
internal val InstrumentArcs = Backdrop { p ->
    val c = Offset(size.width * .98f, size.height * 1.12f)
    val ticks = Path()
    for ((ring, r) in listOf(420f, 560f, 760f, 1010f).withIndex()) for (deg in 180..270 step 2 - ring / 2) {
        val a = deg / HALF_TURN * PI.toFloat()
        val long = (if (deg % 10 == 0) 26f else 11f) * k
        ticks.moveTo(c.x + r * k * cos(a), c.y + r * k * sin(a)); ticks.lineTo(c.x + (r * k + long) * cos(a), c.y + (r * k + long) * sin(a))
    }
    val w = Stroke(2f * k)
    val tone = p.text.copy(alpha = .075f)
    val draw: DrawScope.() -> Unit = { drawPath(ticks, tone, style = w) }
    draw
}

/** Midnight: the contour lines of hills on a walker's map. */
internal val Contours = Backdrop { p ->
    val lines = Path()
    for (n in 1..11) for ((cx, cy, s) in listOf(Triple(1010f, 720f, 1f), Triple(190f, 830f, .8f))) {
        for (i in 0..CONTOUR_STEPS) {
            val a = i / CONTOUR_STEPS.toFloat() * 2 * PI.toFloat()
            val r = s * (22f + n * 34f) * (1f + .16f * sin(2 * a + n * .13f) + .1f * sin(3 * a - n * .21f) + .04f * sin(5 * a + n * .4f))
            val x = (cx + r * 1.5f * cos(a)) * k; val y = (cy + r * sin(a)) * k
            if (i == 0) lines.moveTo(x, y) else lines.lineTo(x, y)
        }
        lines.close()
    }
    val w = Stroke(1.6f * k)
    val tone = p.sky.copy(alpha = .1f)
    val draw: DrawScope.() -> Unit = { drawPath(lines, tone, style = w) }
    draw
}

/** Ford: the bars of a radiator grille, seen at a slant in the lower corner. */
internal val Grille = Backdrop { p ->
    val tone = p.blue.copy(alpha = .16f); val glint = p.sky.copy(alpha = .1f)
    val h = 15f * k
    val draw: DrawScope.() -> Unit = {
        for (i in 0..8) {
            val y = size.height - (24f + i * 34f) * k; val left = size.width * (.42f + i * .062f)
            drawLine(tone, Offset(left, y), Offset(size.width + h, y), h, StrokeCap.Round)
            drawLine(glint, Offset(left, y - h * .3f), Offset(size.width + h, y - h * .3f), 1.5f * k)
        }
    }
    draw
}

/** OLED black: a few stars and one line of them joined, so nearly every pixel stays off. */
internal val Stars = Backdrop { p ->
    val stars = List(STARS) { i ->
        Offset(((i * 733 + 91) % 1280) * k, ((i * 397 + 53) % 800) * k) to (if (i % 9 == 0) 1.9f else 1.1f) * k
    }
    val plough = listOf(760f to 90f, 838f to 128f, 905f to 118f, 980f to 160f, 1000f to 236f, 1090f to 226f, 1106f to 148f)
        .map { (x, y) -> Offset(x * k, y * k) }
    val tone = p.text.copy(alpha = .3f); val join = p.cyan.copy(alpha = .16f)
    val draw: DrawScope.() -> Unit = {
        for ((at, r) in stars) drawCircle(tone, r, at)
        plough.zipWithNext { a, b -> drawLine(join, a, b, 1.2f * k) }
        for (at in plough) drawCircle(p.cyan.copy(alpha = .42f), 2.6f * k, at)
    }
    draw
}

/** Graphite: drafting film, with a cross at every hundred and a ruled edge. */
internal val Drafting = Backdrop { p ->
    val tone = p.text.copy(alpha = .1f); val w = 1.4f * k
    val draw: DrawScope.() -> Unit = {
        val g = 80f * k; val arm = 6f * k
        var y = g / 2
        while (y < size.height) {
            var x = g / 2
            while (x < size.width) {
                drawLine(tone, Offset(x - arm, y), Offset(x + arm, y), w); drawLine(tone, Offset(x, y - arm), Offset(x, y + arm), w)
                x += g
            }
            y += g
        }
        for (i in 0..128) drawRect(tone, Offset(i * 10f * k, size.height - (if (i % 10 == 0) 18f else 9f) * k), Size(w, 18f * k))
    }
    draw
}

/** Aurora: curtains of light, each a row of fine upright strokes whose feet follow a slow wave. */
internal val Curtains = Backdrop { p ->
    val draw: DrawScope.() -> Unit = {
        for ((row, tone) in listOf(p.accent, p.cyan, p.blue).withIndex()) for (i in 0..CURTAIN) {
            val u = i / CURTAIN.toFloat()
            val foot = size.height * (.5f + row * .17f + .09f * sin(u * 7f + row * 2.1f) + .04f * sin(u * 17f + row))
            val tall = size.height * (.2f + .12f * sin(u * 11f + row * 1.7f))
            val glow = .05f + .05f * sin(u * 23f + row).coerceAtLeast(0f)
            drawLine(tone.copy(alpha = glow), Offset(u * size.width, foot), Offset(u * size.width + tall * .08f, foot - tall), 5f * k)
        }
    }
    draw
}

/** Daylight: the sun low on the right, its rays as flat bands of the page's own darker tone. */
internal val Rays = Backdrop { p ->
    val c = Offset(size.width * 1.02f, size.height * .9f)
    val rays = Path()
    for (i in 0..11) {
        val a = (178f + i * 8.4f) / HALF_TURN * PI.toFloat(); val b = a + .062f
        val far = size.width * 1.4f
        rays.moveTo(c.x, c.y); rays.lineTo(c.x + far * cos(a), c.y + far * sin(a)); rays.lineTo(c.x + far * cos(b), c.y + far * sin(b)); rays.close()
    }
    val tone: Color = p.blue.copy(alpha = .055f)
    val draw: DrawScope.() -> Unit = { drawPath(rays, tone); drawCircle(tone, 190f * k, c) }
    draw
}

private const val HALF_TURN = 180f
private const val CONTOUR_STEPS = 90
private const val STARS = 70
private const val CURTAIN = 150
