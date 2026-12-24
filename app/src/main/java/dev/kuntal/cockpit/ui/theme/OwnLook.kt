package dev.kuntal.cockpit.ui.theme

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.abs

/**
 * "My picture": a look made from one picture of the driver's own (Settings > Display > Themes). The picture fills Home, and the colours are
 * taken from it: its dark, its strongest colour, and that colour's neighbour for data. Every role is then lifted until it can be read.
 */
object OwnLook {
    const val ID = "Own"
    internal val skin = Skin("My picture", dev.kuntal.cockpit.ui.theme.worlds.Plate)
    private val made = MutableStateFlow(palette(DEFAULT_HUE, SECOND_HUE))

    /** The colours of the picture in use; a calm blue until there is one. */
    val colours: StateFlow<Palette> = made

    /** The picture in use as Home's scene, or null while there is none. */
    internal val scene = MutableStateFlow<HomeScene?>(null)

    internal fun from(picture: Bitmap?) {
        scene.value = picture?.let(::staged)
        made.value = if (picture == null) palette(DEFAULT_HUE, SECOND_HUE) else hues(picture).let { (a, b) -> palette(a, b) }
    }

    /** A wide picture fills Home; an upright one (a poster, a phone's wallpaper) stands whole in the middle, before its own blur. */
    private fun staged(b: Bitmap): HomeScene {
        if (b.width >= b.height * WIDE) return HomeScene(SceneLayout.Vista, b.asImageBitmap(), null)
        return HomeScene(SceneLayout.Leap, blurred(b).asImageBitmap(), poster(b).asImageBitmap())
    }

    private fun blurred(b: Bitmap): Bitmap {
        val tiny = Bitmap.createScaledBitmap(b, BLUR_W, (BLUR_W * b.height / b.width).coerceAtLeast(1), true)
        val soft = Bitmap.createScaledBitmap(tiny, BLUR_W * 4, tiny.height * 4, true)
        return Bitmap.createScaledBitmap(soft, POSTER_H, (POSTER_H.toLong() * b.height / b.width).toInt().coerceIn(1, 2 * POSTER_H), true)
    }

    /** [b] on the 1280 x 800 of Home, between the readings, its sides melting away. Faces are high in an upright picture, so it keeps the top. */
    private fun poster(b: Bitmap): Bitmap {
        val out = Bitmap.createBitmap(HOME_W, POSTER_H, Bitmap.Config.ARGB_8888)
        val k = maxOf(POSTER_W.toFloat() / b.width, POSTER_H.toFloat() / b.height)
        val to = RectF(0f, 0f, b.width * k, b.height * k).apply { offset(POSTER_X + (POSTER_W - width()) / 2, (POSTER_H - height()) * HIGH) }
        val c = Canvas(out)
        c.clipRect(POSTER_X, 0, POSTER_X + POSTER_W, POSTER_H)
        c.drawBitmap(b, null, to, Paint(Paint.FILTER_BITMAP_FLAG))
        val sides = LinearGradient(
            POSTER_X.toFloat(), 0f, (POSTER_X + POSTER_W).toFloat(), 0f, intArrayOf(0, -1, -1, 0), floatArrayOf(0f, MELT, 1 - MELT, 1f), Shader.TileMode.CLAMP,
        )
        c.drawPaint(Paint().apply { shader = sides; xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) })
        return out
    }

    /**
     * The two hues (degrees) that matter most in [picture]: each pixel votes for its hue by how colourful it is, the second must stand at
     * least [APART] from the first. A grey picture gives the default pair.
     */
    internal fun hues(picture: Bitmap): Pair<Float, Float> {
        val small = Bitmap.createScaledBitmap(picture, SIDE, SIDE, true)
        val px = IntArray(SIDE * SIDE); small.getPixels(px, 0, SIDE, 0, 0, SIDE, SIDE)
        val votes = FloatArray(BINS); val hsv = FloatArray(3)
        for (c in px) {
            android.graphics.Color.colorToHSV(c, hsv)
            val weight = hsv[1] * hsv[1] * hsv[2]
            if (weight > FAINT) votes[(hsv[0] / DEG * BINS).toInt() % BINS] += weight
        }
        val smooth = FloatArray(BINS) { i -> votes[i] * 2 + votes[(i + 1) % BINS] + votes[(i + BINS - 1) % BINS] }
        val first = smooth.indices.maxBy { smooth[it] }
        if (smooth[first] < ENOUGH) return DEFAULT_HUE to SECOND_HUE
        val far = smooth.indices.filter { apart(it * STEP, first * STEP) >= APART }
        val second = far.maxBy { smooth[it] }.takeIf { smooth[it] >= smooth[first] * ECHO }
        return (first + .5f) * STEP to (second?.let { (it + .5f) * STEP } ?: ((first + .5f) * STEP + ACROSS) % DEG)
    }

    private fun apart(a: Float, b: Float) = abs(a - b).let { minOf(it, DEG - it) }

    /** Dark ground in the main hue, that hue to press, the second for data. Amber warns, unless the picture itself is amber: then red does. */
    internal fun palette(main: Float, data: Float): Palette {
        val bg = Color.hsv(main, .45f, .09f); val s1 = Color.hsv(main, .42f, .14f); val s2 = Color.hsv(main, .40f, .19f); val s3 = Color.hsv(main, .42f, .30f)
        val warnHue = if (minOf(apart(main, AMBER), apart(data, AMBER)) < CLOSE) RED else AMBER
        val text = Color.hsv(40f, .04f, .97f)
        return Palette(
            bg = bg, s1 = s1, s2 = s2, s3 = s3,
            text = text, dim = lifted(Color.hsv(main, .10f, .74f), s3, READ),
            blue = lifted(Color.hsv(main, .45f, .62f), s3, SHOW),
            sky = lifted(Color.hsv(data, .25f, .92f), s3, READ), cyan = lifted(Color.hsv(data, .55f, .88f), s3, READ),
            accent = lifted(Color.hsv(main, .68f, .95f), s3, READ), onAccent = Color.hsv(main, .6f, .06f),
            warn = lifted(Color.hsv(warnHue, .72f, 1f), s3, READ), onWarn = Color.hsv(warnHue, .7f, .08f),
            hair = text.copy(alpha = .22f), hairSoft = text.copy(alpha = .11f),
            fordMark = false, skin = skin,
        )
    }

    /** [c], mixed with white until it stands [ratio]:1 from [on]. */
    private fun lifted(c: Color, on: Color, ratio: Float): Color {
        var k = 0f
        while (k < 1f && contrast(androidx.compose.ui.graphics.lerp(c, Color.White, k), on) < ratio) k += LIFT
        return androidx.compose.ui.graphics.lerp(c, Color.White, minOf(k, 1f))
    }

    private const val WIDE = 1.15f
    private const val HOME_W = 1280
    private const val POSTER_X = 290
    private const val POSTER_W = 590
    private const val POSTER_H = 800
    private const val HIGH = .25f
    private const val MELT = .12f
    private const val BLUR_W = 14
    private const val SIDE = 48
    private const val BINS = 36
    private const val DEG = 360f
    private const val STEP = DEG / BINS
    private const val FAINT = .06f
    private const val ENOUGH = 20f
    private const val APART = 50f
    private const val ECHO = .12f
    private const val ACROSS = 160f
    private const val AMBER = 42f
    private const val RED = 4f
    private const val CLOSE = 28f
    private const val DEFAULT_HUE = 215f
    private const val SECOND_HUE = 175f
    private const val READ = 4.8f
    private const val SHOW = 3.2f
    private const val LIFT = .04f
}
