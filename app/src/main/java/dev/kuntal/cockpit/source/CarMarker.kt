package dev.kuntal.cockpit.source

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import kotlin.math.cos
import kotlin.math.sin

/**
 * The car on the real map (night review M1, M4): the sketch map's arrow, pointing up (MapLibre turns it with the bearing), in the car
 * colour with a contrasting edge, on a soft dark ring so it reads on any tile. Drawn here rather than tinted from MapLibre's own
 * marker, whose one tint painted the arrow the colour of its disc.
 */
internal object CarMarker {
    /** The style image name every location layer uses; a world can later supply its own marker under it. */
    const val IMAGE = "cockpit-car"
    /** A transparent image for the layers that must show nothing (the library's background disc and bearing wedge). */
    const val NONE = "cockpit-none"

    fun bitmap(fill: Int, edge: Int, density: Float): Bitmap {
        val size = (SIZE_DP * density).toInt().coerceAtLeast(1)
        val b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val mid = size / 2f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = RING
        c.drawCircle(mid, mid, mid, paint)
        val r = ARROW_DP * density
        fun pt(deg: Double, len: Float) = Math.toRadians(deg).let { a -> (mid + len * sin(a)).toFloat() to (mid - len * cos(a)).toFloat() }
        val path = Path().apply {
            pt(0.0, r).let { (x, y) -> moveTo(x, y) }
            pt(WING_DEG, r).let { (x, y) -> lineTo(x, y) }
            pt(BACK_DEG, r * NOTCH).let { (x, y) -> lineTo(x, y) }
            pt(-WING_DEG, r).let { (x, y) -> lineTo(x, y) }
            close()
        }
        paint.style = Paint.Style.FILL
        paint.color = fill
        c.drawPath(path, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = EDGE_DP * density
        paint.strokeJoin = Paint.Join.ROUND
        paint.color = edge
        c.drawPath(path, paint)
        return b
    }

    fun none(): Bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)

    private const val SIZE_DP = 56f
    private const val ARROW_DP = 22f
    private const val EDGE_DP = 3f
    private const val WING_DEG = 140.0
    private const val BACK_DEG = 180.0
    private const val NOTCH = .45f
    private const val RING = 0x40000000                   // a quarter-black halo: the car reads on light and dark tiles alike
}
