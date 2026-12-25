package dev.kuntal.cockpit.ui.screens

import androidx.compose.runtime.Immutable
import dev.kuntal.cockpit.data.LatLon
import dev.kuntal.cockpit.data.MapMath

/**
 * The road still ahead, read as one line but kept in two pieces that share the point where they meet: [near], from the car to a point
 * a little further on, new at every fix, and [far], from there to the end, the same list until the car passes that point. The map
 * sends each to the GPU on its own, so a fix costs a few points and not the whole route.
 */
@Immutable
class RoadAhead(val near: List<LatLon>, val far: List<LatLon>) : AbstractList<LatLon>() {
    private val shared = if (near.isEmpty() || far.isEmpty()) 0 else 1

    override val size: Int get() = near.size + far.size - shared

    override fun get(index: Int): LatLon = if (index < near.size) near[index] else far[index - near.size + shared]

    /** The same line as a list is; two that share their far piece need not walk it. */
    override fun equals(other: Any?): Boolean = (other is RoadAhead && far === other.far && near == other.near) || super.equals(other)

    override fun hashCode(): Int = super.hashCode()

    companion object {
        /** [line] in its pieces; one that was never cut is all far. */
        fun of(line: List<LatLon>): RoadAhead = line as? RoadAhead ?: RoadAhead(emptyList(), line)
    }
}

/** Cuts one route's line ([points]) at the car. Keeps its last far piece, so that stays the same object between two cuts. */
class RoadCutter(private val points: List<LatLon>) {
    /** The whole line: nothing driven yet, or the car is off it. Empty when there is no line to draw. */
    val whole = RoadAhead(emptyList(), if (points.size < 2) emptyList() else points)
    private var meets = -1
    private var far: List<LatLon> = emptyList()

    /** What is left with [car] on the piece of the line that starts at point [segment]. */
    fun at(segment: Int, car: LatLon): RoadAhead {
        if (points.size < 2) return whole
        val i = segment.coerceIn(0, points.size - 2)
        val a = points[i]
        val b = points[i + 1]
        val (t, _) = MapMath.onSegment(car, a, b)
        val snap = LatLon(a.lat + (b.lat - a.lat) * t, a.lon + (b.lon - a.lon) * t)
        val end = ((i / PIECE + 1) * PIECE).coerceAtMost(points.size - 1)
        if (end != meets) {
            meets = end
            far = if (end == points.size - 1) emptyList() else points.subList(end, points.size)
        }
        return RoadAhead(listOf(snap) + points.subList(i + 1, end + 1), far)
    }

    companion object {
        /** Points in the near piece at most: few enough to send at every fix, enough that the far piece is rarely sent. */
        const val PIECE = 50
    }
}
