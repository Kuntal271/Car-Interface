package dev.kuntal.cockpit.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import dev.kuntal.cockpit.data.LatLon
import dev.kuntal.cockpit.data.MapMath
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/**
 * A map drawn with Compose alone: a street grid that moves with the car, the road ahead and the destination, and the car. It stands
 * in for MapLibre where the GPU map cannot run (Robolectric screenshot tests) and over it while its tiles cannot load (no signal on
 * a first run), so the route and the car still show.
 */
object SketchMap : MapSurface {
    @Composable
    override fun Map(scene: MapScene, camera: MapCamera, modifier: Modifier) {
        val ink = scene.ink
        Canvas(modifier) {
            val f = scene.fix ?: MapMath.FALLBACK
            val z = safeZoom(camera.zoom)
            val car = Offset(size.width / 2, size.height * CAR_Y)
            val heading = if (camera.follow && scene.fix?.moving == true) f.bearing ?: 0f else 0f
            val cx = MapMath.worldX(f.lon, z)
            val cy = MapMath.worldY(f.lat, z)
            fun at(p: LatLon) =
                Offset(car.x + ((MapMath.worldX(p.lon, z) - cx) * density).toFloat(), car.y + ((MapMath.worldY(p.lat, z) - cy) * density).toFloat())
            drawRect(ink.land)
            rotate(-heading, car) {
                grid(cx, cy, car, ink.street)
                if (scene.route.size >= 2) {
                    val path = line(scene.route, MIN_STEP * density, ::at)
                    drawPath(path, ink.casing, style = Stroke(ROUTE_EDGE * density, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    drawPath(path, ink.route, style = Stroke(ROUTE_W * density, cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
                for (v in scene.stops) {                                // a stop: the route's colour, smaller than the end
                    drawCircle(ink.casing, STOP_R * density + 3 * density, at(v))
                    drawCircle(ink.route, STOP_R * density, at(v))
                }
                scene.destination?.let { d ->
                    drawCircle(ink.casing, DEST_R * density + 3 * density, at(d))
                    drawCircle(ink.car, DEST_R * density, at(d))
                }
            }
            if (scene.fix != null) {
                drawCircle(ink.car.copy(alpha = .16f), HALO_R * density, car)
                drawCircle(ink.car.copy(alpha = .35f), HALO_R * density, car, style = Stroke(2 * density))
            }
            if (scene.fix != null) drawCar(car, if (heading != 0f) 0f else f.bearing ?: 0f, ink.car, ink.carEdge)
        }
    }

    /**
     * The camera's own range: far beyond it the world is so big that one street step no longer moves a coordinate (the grid would
     * loop for ever, from about zoom 54), and NaN draws nothing.
     */
    private fun safeZoom(z: Double) = if (z.isFinite()) z.coerceIn(MapMath.MIN_ZOOM, MapMath.MAX_ZOOM) else MapMath.DRIVE_ZOOM

    /**
     * The route as one path. Points closer than [minStep] to the last one drawn add nothing to the line but cost the stroker dearly:
     * a long route zoomed out (tens of thousands of points in a few pixels) took seconds a frame with round joins. The end is kept.
     */
    private fun line(route: List<LatLon>, minStep: Float, at: (LatLon) -> Offset) = Path().apply {
        var last = at(route[0])
        moveTo(last.x, last.y)
        for (i in 1 until route.size) {
            val o = at(route[i])
            if (i < route.size - 1 && (o - last).getDistanceSquared() < minStep * minStep) continue
            lineTo(o.x, o.y)
            last = o
        }
    }

    /** Streets every [GRID] map pixels, fixed to the world so they slide past as the car moves. */
    private fun DrawScope.grid(cx: Double, cy: Double, car: Offset, color: Color) {
        val reach = (size.width + size.height) / density
        val step = GRID.toDouble()
        val x0 = floor((cx - reach) / step) * step
        val y0 = floor((cy - reach) / step) * step
        var x = x0
        while (x < cx + reach) {
            val sx = car.x + ((x - cx) * density).toFloat()
            drawLine(color, Offset(sx, car.y - reach * density), Offset(sx, car.y + reach * density), STREET_W * density)
            x += step
        }
        var y = y0
        while (y < cy + reach) {
            val sy = car.y + ((y - cy) * density).toFloat()
            drawLine(color, Offset(car.x - reach * density, sy), Offset(car.x + reach * density, sy), STREET_W * density)
            y += step
        }
    }

    private fun DrawScope.drawCar(at: Offset, deg: Float, fill: Color, edge: Color) {
        val r = CAR_R * density
        val a = Math.toRadians(deg.toDouble())
        fun pt(angle: Double, len: Float) = Offset(at.x + (len * sin(a + angle)).toFloat(), at.y - (len * cos(a + angle)).toFloat())
        val path = Path().apply {
            val tip = pt(0.0, r); moveTo(tip.x, tip.y)
            val right = pt(Math.toRadians(WING_DEG), r); lineTo(right.x, right.y)
            val back = pt(Math.PI, r * NOTCH); lineTo(back.x, back.y)
            val left = pt(-Math.toRadians(WING_DEG), r); lineTo(left.x, left.y)
            close()
        }
        drawPath(path, fill)
        drawPath(path, edge, style = Stroke(width = 3 * density))
    }

    private const val CAR_Y = 0.64f                 // the car sits low, so more of the road ahead shows
    private const val CAR_R = 24f
    private const val WING_DEG = 140.0
    private const val NOTCH = 0.45f
    private const val GRID = 192
    private const val MIN_STEP = 1.5f
    private const val STREET_W = 3f
    private const val ROUTE_W = 12f
    private const val ROUTE_EDGE = 18f
    private const val DEST_R = 11f
    private const val STOP_R = 8f
    private const val HALO_R = 44f
}

