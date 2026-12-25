package dev.kuntal.cockpit.ui.theme

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/** What lies behind the readings never makes a label hard to read: every look with pictures, by day and by night, measured on the pictures themselves. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SceneryContrastTest {
    private val res = ApplicationProvider.getApplicationContext<android.app.Application>().resources
    private fun read(id: Int) = BitmapFactory.decodeResource(res, id, BitmapFactory.Options().apply { inSampleSize = 2 })

    /** The backdrop as SkinBackdrop paints it, at half size. */
    private fun backdrop(p: Palette): Bitmap? {
        val skin = p.skin ?: return null
        val out = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val c = Canvas(out).apply { drawColor(p.bg.toArgb()) }
        fun paint(a: Float) = Paint(Paint.FILTER_BITMAP_FLAG).apply { alpha = (a * 255).toInt() }
        val scene = skin.scene
        val art = skin.art
        when {
            scene != null -> c.drawBitmap(read(scene.back), null, Rect(0, 0, W, H), paint(p.scenery))
            art != null -> {
                read(art.scenery.scene).let { c.drawBitmap(it, null, Rect(0, H - W * it.height / it.width, W, H), paint(p.scenery)) }
                read(art.scenery.tone).let { val w = W * 2 / 5; c.drawBitmap(it, null, Rect(W - w, 0, W, w * it.height / it.width), paint(TONE_ALPHA)) }
            }
            else -> return null
        }
        return out
    }

    /** Share of the pixels in [r] (design px) on which [ink] is under 4.5:1. */
    private fun unread(b: Bitmap, ink: Color, r: Rect): Float {
        var n = 0; var bad = 0
        for (y in r.top / 2 until r.bottom / 2 step 3) for (x in r.left / 2 until r.right / 2 step 3) {
            n++
            if (contrast(ink, Color(b.getPixel(x, y))) < 4.5f) bad++
        }
        return bad / n.toFloat()
    }

    @Test fun labelsStayReadableOverTheScenery() {
        val short = buildList {
            for (t in Themes.all) for ((time, p) in listOf("day" to t.palette, "night" to t.palette.night())) {
                val b = backdrop(p) ?: continue
                for ((place, r) in ZONES) unread(b, p.dim, r).let { if (it > .02f) add("${t.name} $time, $place: ${(it * 100).toInt()} % of it") }
                b.recycle()
            }
        }
        assertTrue("labels under 4.5:1 (lower Skin.scenery for these):\n" + short.joinToString("\n"), short.isEmpty())
    }

    private companion object {
        const val W = 640
        const val H = 400
        val ZONES = listOf(
            "Drive's foot" to Rect(48, 696, 1120, 776), "Home's readings" to Rect(752, 520, 1120, 776),
            "Drive's readings" to Rect(660, 100, 1120, 680), "the dock" to Rect(1180, 70, 1270, 790),
        )
    }
}
