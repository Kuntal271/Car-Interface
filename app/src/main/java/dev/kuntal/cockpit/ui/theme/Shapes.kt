package dev.kuntal.cockpit.ui.theme

import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.floor
import kotlin.math.sin

/** A surface of [fill] with an outline when it has one. */
internal fun CacheDrawScope.outlined(shape: Path, fill: Color, line: Color, width: Float): DrawScope.() -> Unit {
    val w = Stroke(width)
    return { drawPath(shape, fill); if (line != Color.Transparent) drawPath(shape, line, style = w) }
}

/** A plate whose corners are scooped out by a quarter circle of [r]; each edge bows out by [bow] px, as a hand-cut one does. */
internal fun CacheDrawScope.scooped(inset: Float, r: Float, bow: Float = 1.2f): Path {
    val a = inset; val b = inset; val c = size.width - inset; val d = size.height - inset; val mx = size.width / 2; val my = size.height / 2
    fun Path.scoop(cx: Float, cy: Float, from: Float) = arcTo(Rect(Offset(cx, cy), r), from, -90f, false)
    return Path().apply {
        moveTo(a + r, b); quadraticTo(mx, b - bow, c - r, b); scoop(c, b, 180f); quadraticTo(c + bow, my, c, d - r); scoop(c, d, 270f)
        quadraticTo(mx, d + bow, a + r, d); scoop(a, d, 0f); quadraticTo(a - bow, my, a, b + r); scoop(a, b, 90f); close()
    }
}

/** A plate with its corners cut off by [c]. */
internal fun CacheDrawScope.chamfered(inset: Float, c: Float): Path {
    val l = inset; val t = inset; val r = size.width - inset; val b = size.height - inset; val k = (c - inset * .4f).coerceAtLeast(0f)
    return Path().apply {
        moveTo(l + k, t); lineTo(r - k, t); lineTo(r, t + k); lineTo(r, b - k); lineTo(r - k, b); lineTo(l + k, b); lineTo(l, b - k); lineTo(l, t + k); close()
    }
}

/** A rounded plate's outline, for a picture in a look with no shape of its own. */
internal fun CacheDrawScope.rounded(radius: Float): Path =
    Path().apply { addRoundRect(RoundRect(Rect(Offset.Zero, size), CornerRadius(radius))) }

/** -1..1, always the same for the same [i] and [seed]: a hand's small error that never flickers. */
internal fun drift(i: Int, seed: Int): Float {
    val x = sin(seed * 12.9898 + i * 78.233) * 43_758.5453
    return ((x - floor(x)) * 2 - 1).toFloat()
}
