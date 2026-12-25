package dev.kuntal.cockpit.data

/** What the postcard of a finished drive tells: where it set off, what happened on the way, and that it arrived, in the order it happened. */
object TripStory {
    enum class Kind { SetOff, LongestStop, TopSpeed, Arrived }

    /** [atSec] into the drive; [words] for the driver. */
    data class Stop(val kind: Kind, val atSec: Int, val words: String)

    /** Only what the trip knows: without a recorded stop or top speed there is none on the card. [speed] writes a speed in the driver's unit. */
    fun stops(t: TripRecord, speed: (Double) -> String): List<Stop> {
        fun at(kind: TripEventKind) = t.events.firstOrNull { it.kind == kind && it.atSec in 0..t.durationSec }
        val way = listOfNotNull(
            at(TripEventKind.TopSpeed)?.let { Stop(Kind.TopSpeed, it.atSec, speed(t.topKmh)) },
            at(TripEventKind.LongestStop)?.let { Stop(Kind.LongestStop, it.atSec, it.text) },
        ).sortedBy { it.atSec }
        val from = t.ends?.from?.label
        val to = t.ends?.to?.label
        return listOf(Stop(Kind.SetOff, 0, from?.let { "Left $it" } ?: "Set off")) + way +
            Stop(Kind.Arrived, t.durationSec, to?.let { "Reached $it" } ?: "Arrived")
    }

    /**
     * The drive as a line of hills, [n] heights from 0 to 1: how fast it went, smoothed so that it reads as a road.
     * A drive without readings gives a flat one. Only the driving: the parked minutes a trip keeps are after "Arrived".
     */
    fun road(t: TripRecord, n: Int): List<Float> {
        val v = TripPlaces.drivenPoints(t).map { it.speedKmh.toFloat() }
        if (v.size < 2 || n < 2) return List(n.coerceAtLeast(0)) { 0f }
        val top = v.max().coerceAtLeast(1f)
        val wide = (v.size / WINDOWS).coerceAtLeast(1)
        return List(n) { i ->
            val c = i * (v.size - 1) / (n - 1)
            val near = v.subList((c - wide).coerceAtLeast(0), (c + wide + 1).coerceAtMost(v.size))
            near.sum() / near.size / top
        }
    }

    private const val WINDOWS = 14
}
