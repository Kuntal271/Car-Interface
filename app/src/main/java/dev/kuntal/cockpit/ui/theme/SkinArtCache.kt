package dev.kuntal.cockpit.ui.theme

import android.content.Context
import android.graphics.BitmapFactory
import androidx.annotation.DrawableRes
import androidx.annotation.RawRes
import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.min
import kotlin.math.roundToInt

/*
 * The looks' drawings and the hand they are made in. A look with a [Skin] is more than a palette: the shared components draw its cards,
 * keys, bars, dial, icons and titles, and the screens show its pictures. All of it is original work made for Cockpit; the sources are in art/.
 */

/** The drawings, decoded once off the main thread and kept: a screen shows without its picture for a frame rather than wait for it. */
internal object SkinArtCache {
    private val kept = ConcurrentHashMap<Int, ImageBitmap>()
    fun of(@DrawableRes id: Int): ImageBitmap? = kept[id]
    fun load(ctx: Context, @DrawableRes id: Int): ImageBitmap? =
        kept[id] ?: BitmapFactory.decodeResource(ctx.resources, id)?.asImageBitmap()?.also { kept[id] = it }

    /** A look was put on: the drawings of the one before are let go. A head unit has little memory, and one look's take about 40 MB. */
    fun entered(skin: Skin?) { if (skin !== worn) { worn = skin; kept.keys.retainAll(skin?.first.orEmpty().toSet()) } }
    @Volatile private var worn: Skin? = null

    /** [id] at half its size, for the page of all looks; only the last few are kept. */
    fun small(ctx: Context, @DrawableRes id: Int): ImageBitmap? = few[id]
        ?: BitmapFactory.decodeResource(ctx.resources, id, BitmapFactory.Options().apply { inSampleSize = SMALL_SAMPLE })
            ?.asImageBitmap()?.also { few.put(id, it) }
    private val few = android.util.LruCache<Int, ImageBitmap>(FEW)

    /** The icon called [name] in the hand-drawn family [set] (res/raw), a filled shape on a 24 grid; null for one it does not have. */
    fun icon(ctx: Context, @RawRes set: Int, name: String): Path? = parsed.getOrPut(set) { icons(ctx, set) }[name]
    private val parsed = ConcurrentHashMap<Int, Map<String, Path>>()
    private fun icons(ctx: Context, set: Int): Map<String, Path> = ctx.resources.openRawResource(set).bufferedReader().useLines { lines ->
        lines.filter { '\t' in it }.associate { l ->
            l.substringBefore('\t') to PathParser().parsePathString(l.substringAfter('\t')).toPath().apply { fillType = PathFillType.EvenOdd }
        }
    }
}

/**
 * [palette], once its first drawings are decoded. A pick showed the new colours at once and the pictures one by one after them. The wait
 * ends after [READY_MS] whatever is still missing: a slow disk never keeps a look from being put on.
 */
@Composable
internal fun ready(palette: Palette, io: CoroutineDispatcher = Dispatchers.IO): Palette {
    val ctx = LocalContext.current.applicationContext
    var shown by remember { mutableStateOf(palette) }
    val at = shown.skin === palette.skin
    LaunchedEffect(palette) {
        val need = palette.skin?.takeIf { it !== shown.skin }?.first.orEmpty()
        withTimeoutOrNull(READY_MS) { withContext(io) { for (id in need) { ensureActive(); SkinArtCache.load(ctx, id) } } }
        shown = palette
    }
    return if (at) palette else shown               // only a change of drawings waits: day, night and dimming never do
}

private const val READY_MS = 600L

/** One of the look's drawings, fitted whole into the box. [alpha] is read while drawing. Decorative: nothing is announced for it. */
@Composable
fun Drawing(@DrawableRes id: Int, modifier: Modifier = Modifier, alpha: () -> Float = { 1f }) {
    val img = rememberDrawing(id)
    Canvas(modifier) { img?.let { fitted(it, alpha()) } }
}

@Composable
fun rememberDrawing(@DrawableRes id: Int, io: CoroutineDispatcher = Dispatchers.IO): ImageBitmap? {
    val ctx = LocalContext.current
    var img by remember(id) { mutableStateOf(SkinArtCache.of(id)) }
    LaunchedEffect(id) { if (img == null) img = withContext(io) { SkinArtCache.load(ctx, id) } }
    return img
}

/** [rememberDrawing], small: for a page that shows many looks at once. */
@Composable
internal fun rememberSmallDrawing(@DrawableRes id: Int, io: CoroutineDispatcher = Dispatchers.IO): ImageBitmap? {
    val ctx = LocalContext.current
    var img by remember(id) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(id) { if (img == null) img = withContext(io) { SkinArtCache.small(ctx, id) } }
    return img
}

fun DrawScope.fitted(img: ImageBitmap, alpha: Float = 1f) {
    if (alpha <= 0f) return
    val k = min(size.width / img.width, size.height / img.height)
    val w = (img.width * k).roundToInt(); val h = (img.height * k).roundToInt()
    drawImage(img, dstOffset = IntOffset(((size.width - w) / 2).roundToInt(), ((size.height - h) / 2).roundToInt()), dstSize = IntSize(w, h),
        alpha = alpha.coerceAtMost(1f), filterQuality = FilterQuality.Medium)
}

/** [img], a card's top left ornament, on a card big enough to carry it; mirrored into the corners of [at]. */
internal fun DrawScope.corners(img: ImageBitmap, at: SkinArt.Corners) {
    val side = CORNER.dp.toPx()
    if (size.width < CORNER_W.dp.toPx() || size.height < CORNER_H.dp.toPx()) return
    val to = IntSize(side.roundToInt(), side.roundToInt())
    for ((sx, sy) in at.sides) scale(sx, sy) { drawImage(img, dstSize = to, filterQuality = FilterQuality.Medium) }
}

/** The look's strip, repeated along [modifier]'s width at its height. */
@Composable
fun BorderStrip(@DrawableRes id: Int, modifier: Modifier = Modifier) {
    val img = rememberDrawing(id)
    Canvas(modifier) {
        val b = img ?: return@Canvas
        val w = (size.height * b.width / b.height).roundToInt().coerceAtLeast(1)
        val to = IntSize(w, size.height.roundToInt())
        var x = 0
        while (x < size.width) { drawImage(b, dstOffset = IntOffset(x, 0), dstSize = to, filterQuality = FilterQuality.Medium); x += w }
    }
}

/** The strip beside the bar on a display wider than the canvas: the same row of pictures, going on from both its ends. */
@Composable
internal fun BorderWings(@DrawableRes id: Int, scale: Float) {
    val img = rememberDrawing(id)
    Canvas(Modifier.fillMaxSize()) {
        val b = img ?: return@Canvas
        val side = (size.width - DESIGN_W * scale) / 2
        if (side < 1f) return@Canvas
        val h = (STRIP_H * scale).roundToInt().coerceAtLeast(1); val w = (h * b.width / b.height).coerceAtLeast(1); val y = (STRIP_Y * scale).roundToInt()
        val last = side.roundToInt() + ((DESIGN_W * scale).roundToInt() + w - 1) / w * w           // where the bar's own row would go on
        clipRect(right = side) { var x = side.roundToInt() - w; while (x > -w) { strip(b, x, y, IntSize(w, h)); x -= w } }
        clipRect(left = size.width - side) { var x = last - w; while (x < size.width) { strip(b, x, y, IntSize(w, h)); x += w } }
    }
}

private fun DrawScope.strip(b: ImageBitmap, x: Int, y: Int, to: IntSize) =
    drawImage(b, dstOffset = IntOffset(x, y), dstSize = to, filterQuality = FilterQuality.Medium)

private const val STRIP_Y = 48
private const val STRIP_H = 8

/** A four-sided shape cut by hand: each corner is [slack] px or less inside the box, always the same for the same size. */
internal fun CacheDrawScope.cut(slack: Float, salt: Int, inset: Float = 0f): Path {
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

private const val SMALL_SAMPLE = 2
private const val FEW = 12
private const val PRIME_W = 31
private const val PRIME_H = 17
private const val PRIME_I = 7
private const val BYTE = 255f
private const val SMALL_PANEL = 90
private const val LEAN = .16f
private const val LEAN_MAX = 12
private const val STREAK = 9f
private const val CORNER = 64
private const val CORNER_W = 420
private const val CORNER_H = 240
