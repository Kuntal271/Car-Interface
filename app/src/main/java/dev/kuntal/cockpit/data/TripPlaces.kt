package dev.kuntal.cockpit.data

/**
 * Where a trip began and ended, as the driver's saved places: "Home to Work" in the Trips list instead of only a date.
 *
 * Only the saved place's kind is kept with the trip ([TripEnds]), never a position: the history holds no new coordinates. Matched on
 * the unit from a GPS fix near the trip's start or end; no lookup on the network, and never a guess: a trip with no fix close to
 * its start (a cold start in a basement, the first fix only after the car had gone far) has no "from", and one whose end was not
 * seen has no "to".
 *
 * If Home (or Work) is moved later, old trips keep their names: they were from and to Home as it was then, and the kind is all
 * that is kept, so nothing is matched again.
 */
data class TripEnds(val from: SavedKind?, val to: SavedKind?) {
    val none: Boolean get() = from == null && to == null

    /** "Home to Work", "From Home", "To Work", "Home and back"; null with neither end named. */
    fun label(): String? = when {
        from != null && to != null && from == to -> "${from.label} and back"
        from != null && to != null -> "${from.label} to ${to.label}"
        from != null -> "From ${from.label}"
        to != null -> "To ${to.label}"
        else -> null
    }

    /** Its cell in the trips file: "Home>Work", "Home>-", "->Work". */
    fun encode(): String = "${from?.name ?: "-"}>${to?.name ?: "-"}"

    companion object {
        /** Null for an older line (no field), "-", or a damaged or unknown one: such a trip simply has no names. */
        fun decode(s: String?): TripEnds? {
            val parts = s?.split('>')?.takeIf { it.size == 2 } ?: return null
            fun kind(p: String) = SavedKind.entries.firstOrNull { it.name == p }
            return TripEnds(kind(parts[0]), kind(parts[1])).takeUnless { it.none }
        }
    }
}

/** A position and when it was seen, on the wall clock (the trip's own times are wall-clock times). */
data class TimedFix(val at: LatLon, val wallMs: Long)

object TripPlaces {
    /** A fix within this of a saved place, with the car having gone at most this far between the fix and the trip's end, names it. */
    const val NEAR_M = 250.0
    /** A fix this much older than the trip's start, or later than its end, says nothing about where it began or ended. */
    const val FIX_SLACK_MS = 2 * 60_000L

    /** The saved place [at] is at: the nearer of Home and Work within [NEAR_M], or null. */
    fun near(at: LatLon, places: SavedPlaces): SavedKind? = SavedKind.entries
        .mapNotNull { k -> places[k]?.at?.takeIf { it.valid }?.let { k to MapMath.distanceM(at, it) } }
        .filter { it.second <= NEAR_M }
        .minByOrNull { it.second }?.first

    /**
     * [t] with its ends named from [start] (the first fix seen once it began) and [end] (the last one seen while it was open). Each fix
     * counts only if the car had driven at most [NEAR_M] between it and that end of the trip (worked out from the trip's own speeds),
     * so a fix that came late (a basement start) or early (the GPS lost in a parking garage) names nothing.
     *
     * The end fix may come after the trip's end: a trip that closes after three minutes standing is dated back to when the car
     * stopped, and its speeds go on to the moment it closed, so a fix in those minutes is measured on them like any other. A record
     * whose speeds cover less time than its dates ([gapped]: two parts joined over a restart) cannot place a fix by the clock and
     * gets no end from one; the hub names each part before joining them ([TripJoin] keeps the first's start and the last's end).
     */
    fun name(t: TripRecord, start: TimedFix?, end: TimedFix?, places: SavedPlaces): TripRecord {
        val from = t.ends?.from ?: start?.takeIf { it.at.valid && it.wallMs in t.startMs - FIX_SLACK_MS..t.endMs }
            ?.takeIf { metres(t, t.startMs, it.wallMs) <= NEAR_M }?.let { near(it.at, places) }
        val to = t.ends?.to ?: end?.takeIf { it.at.valid && !gapped(t) && it.wallMs in t.startMs..seenUntil(t) }
            ?.takeIf { metres(t, minOf(it.wallMs, t.endMs), maxOf(it.wallMs, t.endMs)) <= NEAR_M }?.let { near(it.at, places) }
        val ends = TripEnds(from, to)
        return if (ends.none) t else t.copy(ends = ends)
    }

    /** The trip's speeds cover less time than its dates by more than a GPS gap: parts joined over a restart, the time between unknown. */
    fun gapped(t: TripRecord): Boolean = t.endMs - t.startMs - t.points.size * STEP_MS > GAP_MS

    /**
     * The points of the driving itself, for the chart: a trip closed after three minutes standing keeps the parked minutes' points
     * (the naming above measures on them), but its time ends at the stop, so a chart of all of them put every peak under a later
     * minute (night C28). Older stored trips have them too.
     */
    fun drivenPoints(t: TripRecord): List<TripPoint> = t.points.take(t.durationSec / TripRecord.STEP_SEC + 1)

    /** Until when the trip's speeds say what the car did: its last point, or its end. */
    private fun seenUntil(t: TripRecord): Long = maxOf(t.endMs, t.startMs + (t.points.size + 1) * STEP_MS)

    /** Metres driven between [fromMs] and [toMs] (wall clock), from the trip's speed points (one every [TripRecord.STEP_SEC]). */
    fun metres(t: TripRecord, fromMs: Long, toMs: Long): Double {
        val a = ((fromMs - t.startMs).coerceAtLeast(0) / MS_PER_S).toDouble()
        val b = ((toMs - t.startMs).coerceAtLeast(0) / MS_PER_S).toDouble()
        if (b <= a) return 0.0
        if (t.points.isEmpty()) return Double.MAX_VALUE                // no speeds to tell how far: nothing is named
        val step = TripRecord.STEP_SEC
        return t.points.withIndex().sumOf { (i, p) ->
            val s0 = (i * step).toDouble(); val s1 = s0 + step
            val overlap = (minOf(b, s1) - maxOf(a, s0)).coerceAtLeast(0.0)
            p.speedKmh / KMH_PER_MPS * overlap
        }
    }

    private const val MS_PER_S = 1_000L
    private const val KMH_PER_MPS = 3.6
    private const val STEP_MS = TripRecord.STEP_SEC * MS_PER_S
    /** Speeds this much shorter than the dates are a join, not the GPS lost for a moment (which the recorder catches up on). */
    private const val GAP_MS = 30_000L
}

/**
 * The fixes a trip is named from, as they come (from the map, Lite's GPS, the fix asked for when the car starts or stops): the
 * first one once the trip began, else the last one just before it (the car standing in the drive at Home), and the last one while
 * it was open. Read as often as the trip is checkpointed; forgotten at the first fix once no trip is open. One kept from an earlier
 * trip (the GPS lost between the two) is older than the new trip's start, and [TripPlaces.name] does not take it. Thread-safe.
 */
class TripFixes {
    private var before: TimedFix? = null
    private var first: TimedFix? = null
    private var last: TimedFix? = null

    @Synchronized fun fix(f: TimedFix, tripOpen: Boolean) {
        if (!f.at.valid) return
        if (!tripOpen) { before = f; first = null; last = null; return }
        if (first == null) first = f
        last = f
    }

    /**
     * (start, end) for the trip open now, or just saved. [ahead]: added to their times. The app stamps them with the time since the
     * unit started and adds the trip's own lead ([TripRecorder.aheadMs]) when they are read: a clock set or moved during the drive
     * then never parts them from the trip.
     */
    @Synchronized fun take(ahead: Long = 0L): Pair<TimedFix?, TimedFix?> = (first ?: before)?.later(ahead) to last?.later(ahead)

    private fun TimedFix.later(ms: Long) = copy(wallMs = wallMs + ms)
}
