package dev.kuntal.cockpit.ui.theme

import android.content.Context
import android.graphics.BitmapFactory
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.kuntal.cockpit.R
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.min
import kotlin.math.roundToInt

/*
 * The "Night Post" look (docs/DESIGN.md, Night Post): a hand-inked page by lamplight. It is a skin, not only a palette: with
 * [Palette.ink] on, the shared components draw panels, keys, bars, the dial, icons and titles in this hand, and the screens show its
 * own cast. All of it is original work made for Cockpit; the drawings' sources are in art/nightpost.
 */

/** The drawings, decoded once off the main thread and kept: a screen shows without its picture for a frame rather than wait for it. */
internal object InkArt {
    private val kept = ConcurrentHashMap<Int, ImageBitmap>()
    fun of(@DrawableRes id: Int): ImageBitmap? = kept[id]
    fun load(ctx: Context, @DrawableRes id: Int): ImageBitmap? =
        kept[id] ?: BitmapFactory.decodeResource(ctx.resources, id)?.asImageBitmap()?.also { kept[id] = it }

    /** Every icon of the hand-drawn set by [name], filled shapes on a 24 grid (res/raw/ink_icons.txt); null for one it does not have. */
    fun icon(ctx: Context, name: String): Path? = icons(ctx)[name]
    private var parsed: Map<String, Path>? = null
    private fun icons(ctx: Context): Map<String, Path> = parsed ?: ctx.resources.openRawResource(R.raw.ink_icons).bufferedReader().useLines { lines ->
        lines.filter { '\t' in it }.associate { l ->
            l.substringBefore('\t') to PathParser().parsePathString(l.substringAfter('\t')).toPath().apply { fillType = PathFillType.EvenOdd }
        }
    }.also { parsed = it }
}

/** One of the look's drawings, fitted whole into the box. [alpha] is read while drawing. Decorative: nothing is announced for it. */
@Composable
fun Drawing(@DrawableRes id: Int, modifier: Modifier = Modifier, alpha: () -> Float = { 1f }) {
    val img = rememberDrawing(id)
    Canvas(modifier) { img?.let { fitted(it, alpha()) } }
}

@Composable
fun rememberDrawing(@DrawableRes id: Int, io: CoroutineDispatcher = Dispatchers.IO): ImageBitmap? {
    val ctx = LocalContext.current
    var img by remember(id) { mutableStateOf(InkArt.of(id)) }
    LaunchedEffect(id) { if (img == null) img = withContext(io) { InkArt.load(ctx, id) } }
    return img
}

fun DrawScope.fitted(img: ImageBitmap, alpha: Float = 1f) {
    if (alpha <= 0f) return
    val k = min(size.width / img.width, size.height / img.height)
    val w = (img.width * k).roundToInt(); val h = (img.height * k).roundToInt()
    drawImage(img, dstOffset = IntOffset(((size.width - w) / 2).roundToInt(), ((size.height - h) / 2).roundToInt()), dstSize = IntSize(w, h),
        alpha = alpha.coerceAtMost(1f), filterQuality = FilterQuality.Medium)
}

/** A four-sided shape cut by hand: each corner is [slack] px or less inside the box, always the same for the same size. */
private fun CacheDrawScope.cut(slack: Float, salt: Int, inset: Float = 0f): Path {
    val seed = size.width.roundToInt() * PRIME_W + size.height.roundToInt() * PRIME_H + salt
    fun j(i: Int) = inset + slack * (((seed * (i + PRIME_I)) xor (seed shr (i + 2))) and 0xFF) / BYTE
    val w = size.width; val h = size.height
    return Path().apply { moveTo(j(0), j(1)); lineTo(w - j(2), j(3)); lineTo(w - j(4), h - j(5)); lineTo(j(6), h - j(7)); close() }
}

/** A comic panel's two shapes: its frame and, inside it, the page. They are cut apart, so the line swells and thins like a brush's. */
internal fun CacheDrawScope.panel(): Pair<Path, Path> {
    val small = min(size.width, size.height) < SMALL_PANEL.dp.toPx()
    val slack = (if (small) 2 else 4).dp.toPx()
    return cut(slack, 0) to cut(slack * .7f, 1, inset = slack * .7f)
}

/** A key: leaning a little to the right, as lettering in a panel does. */
internal fun CacheDrawScope.leaning(): Path {
    val lean = min(size.height * LEAN, LEAN_MAX.dp.toPx())
    val w = size.width; val h = size.height
    return Path().apply { moveTo(lean, 0f); lineTo(w, h * .04f); lineTo(w - lean, h); lineTo(0f, h * .96f); close() }
}

/** The lit part of a bar as one brush stroke from [a] to [b]: a leaning end with two dry streaks in it. */
internal fun DrawScope.stroke(path: Path, color: androidx.compose.ui.graphics.Color, a: Float, b: Float, dry: Boolean) {
    val h = size.height
    val lean = min(h * .8f, (b - a) * .5f)
    path.rewind()
    path.moveTo(a, h * .1f); path.lineTo(b, 0f); path.lineTo(b - lean, h); path.lineTo(a, h * .94f); path.close()
    drawPath(path, color)
    val long = min((b - a) * .4f, h * STREAK)
    if (dry && long > h) {
        val gap = androidx.compose.ui.graphics.Color.Black.copy(alpha = .45f)
        drawRect(gap, Offset(b - long - lean, h * .3f), Size(long, h * .09f))
        drawRect(gap, Offset(b - long * .7f - lean, h * .62f), Size(long * .7f, h * .09f))
    }
}

private const val PRIME_W = 31
private const val PRIME_H = 17
private const val PRIME_I = 7
private const val BYTE = 255f
private const val SMALL_PANEL = 90
private const val LEAN = .16f
private const val LEAN_MAX = 12
private const val STREAK = 9f
