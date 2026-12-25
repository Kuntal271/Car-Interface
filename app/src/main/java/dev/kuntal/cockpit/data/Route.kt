package dev.kuntal.cockpit.data

import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** A place to drive to: what it is called, a second line saying where it is, and the point itself. */
data class Destination(val name: String, val detail: String, val at: LatLon)

/** The arrow the turn card draws. */
enum class Turn { Straight, SlightLeft, Left, SharpLeft, SlightRight, Right, SharpRight, UTurn, Roundabout, Arrive, Depart }

/** One manoeuvre of a route: where it is ([pointIndex] into the route's points), which arrow, and what to say. */
data class Step(val pointIndex: Int, val turn: Turn, val instruction: String, val exit: Int? = null, val road: String = "")

/**
 * A driving route from the open router: its line, its manoeuvres in order (the first is the departure, the last the arrival), and
 * the router's own distance and time for the whole of it.
 */
class Route(
    val points: List<LatLon>,
    val steps: List<Step>,
    val distanceM: Double,
    val durationS: Double,
    val to: Destination,
    /** The stops on the way, in order, each pinned to the point of the line where it is reached (item 14). */
    val stops: List<Stop> = emptyList(),
    /** The junctions where the router knows the lanes, in order along the line (item 18); most roads have none. */
    val lanes: List<LaneSpot> = emptyList(),
) {
    /** Metres from the start to each point along the line. */
    val along: DoubleArray = DoubleArray(points.size).also { a ->
        for (i in 1 until points.size) a[i] = a[i - 1] + MapMath.distanceM(points[i - 1], points[i])
    }
    val lengthM: Double get() = along.lastOrNull() ?: 0.0

    /** How fast the router expects the car to go, on average: turns metres left into seconds left. */
    val secondsPerMetre: Double get() = if (lengthM > 1.0 && durationS.isFinite() && durationS > 0) durationS / lengthM else DEFAULT_S_PER_M

    private companion object {
        const val DEFAULT_S_PER_M = 0.12                    // ~30 km/h, a city average
    }
}

/** What came of a stop asked for on the way (item 14): added with the minutes it adds, or why not (the old route goes on). */
sealed interface StopNote {
    data class Added(val place: Destination, val addedMin: Int) : StopNote
    /** Reached on the way: the drive carries on to the next stop or the destination. */
    data class Reached(val place: Destination, val next: String) : StopNote
    data class NotFound(val query: String) : StopNote
    /** The search did not come back (no signal, or the server failed): nothing is known about what is there. */
    data class NotSearched(val query: String) : StopNote
    /** No route through it came back (no signal): the old route goes on. */
    data class NoRoute(val place: Destination) : StopNote
    data object TooMany : StopNote
    /** Taken off again (by touch or voice) before its route came: not on the route. */
    data class Removed(val place: Destination) : StopNote
    /** No route is being guided on our map to add it to. */
    data object NoTrip : StopNote
}

/** The stops of the drive on our own map: the ones left, in order, and adding or removing one (item 14). */
interface StopBook {
    val list: kotlinx.coroutines.flow.StateFlow<List<Destination>>
    /** The last thing that happened to a stop, for Meg and the screen. */
    val note: kotlinx.coroutines.flow.StateFlow<StopNote?>
    /** Adds the place [query] names on the way; [done] says once what came of it. */
    fun add(query: String, done: (StopNote) -> Unit = {})
    /** Adds [place] itself on the way, with no search (a place a friend sent); [done] as above. */
    fun add(place: Destination, done: (StopNote) -> Unit) = done(StopNote.NoTrip)
    /** Takes the [index]th stop left off the route. */
    fun remove(index: Int)

    companion object {
        const val MAX = 3
    }
}

/** A stop on the way ([place]) and the point of the route's line where it is reached ([pointIndex]). */
data class Stop(val place: Destination, val pointIndex: Int)

/**
 * Where routes come from: the open router (OSRM) today, and a live-traffic provider put in front of it later. From [from] (driving
 * towards [heading] when known), through [vias] in order, to [to]: a route, or why there is none. Blocking: call it off the main thread.
 */
fun interface RouteSource {
    fun route(from: LatLon, vias: List<Destination>, to: Destination, heading: Float?): Fetched<Route>
}

/** Where the car is on a route: how far along it, how far off it, the next manoeuvre and the distance and time to the end. */
data class RouteProgress(
    val segment: Int,
    val alongM: Double,
    val offM: Double,
    val next: Step?,
    val toNextM: Double,
    val leftM: Double,
    val leftS: Double,
) {
    val arrived: Boolean get() = leftM < ARRIVED_M

    companion object {
        const val ARRIVED_M = 30.0
        const val OFF_ROUTE_M = 60.0
        private const val FAR_OFF_M = 2 * OFF_ROUTE_M
        private const val SAME_OFF_M = 0.5            // a later segment must be clearly nearer to win: a road doubling back keeps its pass
        private const val BEHIND_M = 40.0          // a fix may lag a little behind the last one without the car going backwards
        private const val AHEAD_M = 250.0          // further than a car gets between two fixes; a bigger jump is found by the whole-route look

        /**
         * Snaps [fix] onto [route]. [hint] is the segment the car was last on: the search looks from just behind it to a little ahead
         * first, so a road that doubles back past itself (a flyover, a U-turn loop, a round trip home) does not throw the car onto the
         * wrong pass, whichever pass the GPS wobble lands nearer. Null for a route with fewer than two points or a fix that is not a
         * real place.
         */
        fun of(route: Route, fix: LatLon, hint: Int = 0, heading: Float? = null): RouteProgress? {
            val pts = route.points
            if (pts.size < 2 || !fix.valid) return null
            val n = pts.size - 1
            val start = hint.coerceIn(0, n - 1)
            val floor = route.along[start] - BEHIND_M
            val reach = route.along[start + 1] + AHEAD_M
            // Behind where the car already was, or a later pass of the same road: not where the car is now.
            val window = { i: Int -> route.along[i + 1] >= floor && route.along[i] <= reach }
            // With the car's heading, a segment pointing the other way is not where it drives (night review M3): before a U-turn on a
            // divided road the opposite carriageway is a few metres off, and GPS noise would put the car past the U-turn. None left
            // near: the plain search, so a driver who really turned back is still caught as driving the wrong way.
            val near = heading?.let { h -> nearest(route, fix, SAME_OFF_M) { i -> window(i) && headingFits(route, i, h) } }?.takeIf { it.second <= FAR_OFF_M }
                ?: nearest(route, fix, SAME_OFF_M, window)
            // Not near the road ahead (a tunnel, a detour, a restart on the kept route): look at the whole route, first where it goes the
            // car's way, or of two carriageways the nearer by chance would win and put the car past a U-turn still to come.
            val (best, bestOff, bestT) = near?.takeIf { it.second <= FAR_OFF_M }
                ?: heading?.let { h -> nearest(route, fix, SAME_OFF_M) { i -> headingFits(route, i, h) } }?.takeIf { it.second <= OFF_ROUTE_M }
                ?: nearest(route, fix, 0.0) { true } ?: return null
            val along = route.along[best] + bestT * (route.along[best + 1] - route.along[best])
            val next = route.steps.firstOrNull { it.pointIndex > best } ?: route.steps.lastOrNull()
            val nextAt = next?.let { route.along[it.pointIndex.coerceIn(0, n)] } ?: route.lengthM
            val left = (route.lengthM - along).coerceAtLeast(0.0)
            return RouteProgress(best, along, bestOff, next, (nextAt - along).coerceAtLeast(0.0), left, left * route.secondsPerMetre)
        }
    }
}

/** Whether segment [i] of [route] points within [HEADING_FIT_DEG] of [heading], or is too short for its direction to mean anything. */
private fun headingFits(route: Route, i: Int, heading: Float): Boolean {
    if (route.along[i + 1] - route.along[i] < HEADING_SEGMENT_M) return true
    val d = Math.floorMod((MapMath.bearingDeg(route.points[i], route.points[i + 1]) - heading).toInt(), FULL_TURN_DEG)
    return d <= HEADING_FIT_DEG || d >= FULL_TURN_DEG - HEADING_FIT_DEG
}

private const val HEADING_SEGMENT_M = 5.0
private const val HEADING_FIT_DEG = 100
private const val FULL_TURN_DEG = 360

/**
 * The segment of [route] nearest to [fix] among those [allowed]: its index, the distance off it and the fraction along it. A later
 * segment must be nearer by [margin] to win, so of two passes of the same road the earlier one is kept.
 */
private fun nearest(route: Route, fix: LatLon, margin: Double, allowed: (Int) -> Boolean): Triple<Int, Double, Double>? {
    var best: Triple<Int, Double, Double>? = null
    for (i in 0 until route.points.size - 1) {
        if (!allowed(i)) continue
        val (t, off) = MapMath.onSegment(fix, route.points[i], route.points[i + 1])
        if (best == null || off < best.second - margin) best = Triple(i, off, t)
    }
    return best
}

/**
 * Words for the turn card and the trip line: distances rounded the way a driver reads them, and the router's manoeuvre types turned
 * into instructions (OSRM's "turn"/"left"/"MG Road" becomes "Turn left onto MG Road").
 */
object RouteWords {
    private const val KM = 1000.0
    private const val MILE = 1609.344
    private const val FOOT = 0.3048
    private const val NEAR_FT = 1000.0
    private const val SECONDS_PER_MIN = 60.0
    private const val MINUTES_PER_HOUR = 60
    private const val MINUTES_PER_DAY = 24 * 60
    private const val FINE_STEP = 10
    private const val COARSE_STEP = 50
    private const val COARSE_FROM = 300

    /** "80 m", "350 m", "1.2 km", "12 km"; in miles: "400 ft", "0.3 mi", "12 mi". */
    fun distance(m: Double, miles: Boolean = false): String {
        val ft = m / FOOT
        return when {
            !m.isFinite() || m < 0 -> ""
            miles && ft < NEAR_FT -> "${near(ft)} ft"
            miles -> tenths(m / MILE) + " mi"
            m < KM - COARSE_STEP / 2 -> "${near(m)} m"
            else -> tenths(m / KM) + " km"
        }
    }

    /** Short distances in tens, longer ones in fifties: "80", "350". */
    private fun near(v: Double) = roundTo(v, if (v < COARSE_FROM) FINE_STEP else COARSE_STEP)

    /** "45 min", "1 h 5 min"; under a minute is "1 min" so the line never says "0 min" while the car is still driving. */
    fun duration(s: Double): String {
        if (!s.isFinite() || s < 0) return ""
        val min = (s / SECONDS_PER_MIN).roundToLong().coerceAtLeast(1)
        val h = min / MINUTES_PER_HOUR
        val m = min % MINUTES_PER_HOUR
        return when {
            h == 0L -> "$m min"
            m == 0L -> "$h h"
            else -> "$h h $m min"
        }
    }

    /** The arrival time: [nowMinute] minutes after midnight plus [s] seconds, as minutes after midnight (wraps); null for nonsense. */
    fun arrival(nowMinute: Int, s: Double): Int? {
        if (!s.isFinite() || s < 0) return null
        return Math.floorMod(nowMinute + (s / SECONDS_PER_MIN).roundToInt(), MINUTES_PER_DAY)
    }

    private fun roundTo(v: Double, step: Int) = ((v / step).roundToInt() * step).coerceAtLeast(step)

    /** One decimal under ten ("1.2"), whole numbers above ("12"). */
    private fun tenths(v: Double): String {
        val r = (v * TENTHS).roundToLong()
        return if (r >= TENTHS * TENTHS) "${v.roundToLong()}" else "${r / TENTHS}.${r % TENTHS}"
    }

    private const val TENTHS = 10
}

/** One lane at a junction: the arrows painted on it ("straight", "slight right"...), and whether the route can take it. */
data class RoadLane(val arrows: List<String>, val take: Boolean)

/** The lanes at the junction at [pointIndex] of the line, left to right, as the router sends them (item 18). */
data class LaneSpot(val pointIndex: Int, val lanes: List<RoadLane>)

/**
 * The lanes to show at [p] (item 18): those of the next junction ahead that has any, when it is within [LANES_AHEAD_M] and not past
 * the next turn, the car is on the route, there are no more than [MAX_LANES], and at least one lane is NOT for the route: "every lane
 * goes your way" is something to look at that says nothing. Otherwise none: never a guess. This shows seldom in Bengaluru: the router
 * knows the lanes of few junctions there, and in our eight recorded routes none has a lane the route cannot take.
 */
fun Route.lanesAhead(p: RouteProgress): LaneSpot? {
    if (p.offM > RouteProgress.OFF_ROUTE_M) return null
    val turnAt = p.next?.pointIndex ?: return null
    val spot = lanes.firstOrNull { along[it.pointIndex.coerceIn(0, along.size - 1)] > p.alongM } ?: return null
    val ahead = along[spot.pointIndex.coerceIn(0, along.size - 1)] - p.alongM
    return spot.takeIf { it.pointIndex <= turnAt && ahead <= LANES_AHEAD_M && it.lanes.size in 1..MAX_LANES && it.lanes.any { l -> !l.take } }
}

/** Lanes further ahead than this are not shown yet. */
const val LANES_AHEAD_M = 1_000.0

/** As many lanes as the turn card has room for; a wider road shows none rather than some. */
const val MAX_LANES = 6

/** Who an arrival [step] of this route arrives at: the stop pinned there (item 14), else the destination (drive finding 51). */
fun Route.arrivalName(step: Step): String = (stops.firstOrNull { it.pointIndex == step.pointIndex }?.place ?: to).name.trim()

/**
 * Whether this route goes through exactly [wanted], in order, from [alongM] on (a stop within [STOP_REACHED_M] counts as reached).
 * False when they differ (drive findings 49, 50): a stop taken off with no signal is still on the line, or the engine went off while
 * the route through a new one was on its way. Then the route is asked for again.
 */
fun Route.goesThrough(wanted: List<Destination>, alongM: Double): Boolean =
    stops.filter { along[it.pointIndex.coerceIn(0, along.size - 1)] - alongM > STOP_REACHED_M }.map { it.place } == wanted

/** A stop this close ahead along the route is reached. */
const val STOP_REACHED_M = 40.0

/** The router's manoeuvres in words and arrows: OSRM's "turn"/"left"/"MG Road" becomes "Turn left onto MG Road". */
object Manoeuvres {
    /** OSRM's modifier ("left", "slight right", "uturn", ...) as an arrow. */
    fun turnOf(type: String, modifier: String?): Turn = when {
        type == "arrive" -> Turn.Arrive
        type == "depart" -> Turn.Depart
        type in ROUNDABOUTS -> Turn.Roundabout
        else -> when (modifier) {
            "uturn" -> Turn.UTurn
            "sharp left" -> Turn.SharpLeft
            "left" -> Turn.Left
            "slight left" -> Turn.SlightLeft
            "sharp right" -> Turn.SharpRight
            "right" -> Turn.Right
            "slight right" -> Turn.SlightRight
            else -> Turn.Straight
        }
    }

    /**
     * One instruction from OSRM's manoeuvre [type], [modifier], the road's [road] name (empty when unnamed) and, at a roundabout,
     * the [exit] number. Unknown types read as "Continue", which is never wrong for long.
     */
    fun instruction(type: String, modifier: String?, road: String, exit: Int? = null): String {
        val onto = if (road.isBlank()) "" else " onto ${road.trim()}"
        val side = modifier?.substringAfterLast(' ')?.takeIf { it == "left" || it == "right" }
        return when (type) {
            "depart" -> if (road.isBlank()) "Head off along the route" else "Head along ${road.trim()}"
            // "You have arrived" is for the arrival itself, not the whole last stretch before it (drive finding 19)
            "arrive" -> if (side == null) "Your destination is ahead" else "Your destination is on the $side"
            in ROUNDABOUTS -> roundabout(exit, onto)
            "exit roundabout", "exit rotary" -> "Exit the roundabout$onto"
            "fork", "merge", "on ramp", "off ramp" -> joining(type, side, onto)
            "new name", "continue" -> continuing(modifier, onto, road.takeIf { type == "new name" })
            else -> turning(modifier, onto)
        }
    }

    /** A road the driver must take on purpose, though it goes straight on: a flyover, an underpass, a tunnel or a bridge. */
    fun structure(road: String): Boolean = STRUCTURES.containsMatchIn(road)

    private val STRUCTURES = Regex("\\b(flyover|underpass|tunnel|bridge|skyway|elevated)\\b", RegexOption.IGNORE_CASE)

    private fun roundabout(exit: Int?, onto: String) =
        if (exit != null && exit > 0) "At the roundabout, take the ${ordinal(exit)} exit$onto" else "Enter the roundabout$onto"

    /** Forks, merges and ramps: where the road splits or joins, said with the side when the router knows it. */
    private fun joining(type: String, side: String?, onto: String): String {
        val on = side?.let { " on the $it" }.orEmpty()
        return when (type) {
            "fork" -> if (side != null) "Keep $side at the fork$onto" else "Continue at the fork$onto"
            "merge" -> if (onto.isEmpty() && side != null) "Merge $side" else "Merge$onto"
            "on ramp" -> "Take the ramp$on$onto"
            else -> "Take the exit$on$onto"
        }
    }

    /** The road going on: kept to a side, a U-turn, or straight on; a [renamed] flyover straight on is one to take ("Take the Domlur Flyover"). */
    private fun continuing(modifier: String?, onto: String, renamed: String? = null) = when {
        renamed != null && structure(renamed) && (modifier == null || modifier == "straight") -> "Take the ${renamed.trim()}"
        else -> keeping(modifier, onto)
    }

    private fun keeping(modifier: String?, onto: String) = when (modifier) {
        "slight left", "left" -> "Keep left$onto"
        "slight right", "right" -> "Keep right$onto"
        "uturn" -> "Make a U-turn$onto"
        else -> "Continue$onto"
    }

    private fun turning(modifier: String?, onto: String) = when (modifier) {
        null, "straight" -> "Continue straight$onto"
        "uturn" -> "Make a U-turn$onto"
        else -> "Turn ${modifier.trim()}$onto".replaceFirstChar { it.uppercase() }
    }

    /** "1st", "2nd", "3rd", "4th", ... "11th", "12th", "13th", "21st". */
    fun ordinal(n: Int): String {
        val teen = abs(n) % HUNDRED in TEENS
        val suffix = if (teen) "th" else SUFFIX.getOrNull(abs(n) % TEN) ?: "th"
        return "$n$suffix"
    }

    private const val HUNDRED = 100
    private const val TEN = 10
    private val TEENS = 11..13
    private val SUFFIX = listOf("th", "st", "nd", "rd")

    private val ROUNDABOUTS = setOf("roundabout", "rotary", "roundabout turn")
}

/** Google's encoded polyline (OSRM's "polyline6" at [precision] 6). Stops at the first malformed character instead of throwing. */
object Polyline {
    private const val CHUNK = 0x1f
    private const val MORE = 0x20
    private const val OFFSET = 63
    private const val CHUNK_BITS = 5
    private const val DECIMAL = 10.0

    fun decode(s: String, precision: Int = 6): List<LatLon> {
        val f = Math.pow(DECIMAL, precision.toDouble())
        val out = ArrayList<LatLon>()
        var i = 0
        var lat = 0L
        var lon = 0L
        while (i < s.length) {
            val (dLat, dLon) = next(s, i)?.let { a -> next(s, a.second)?.let { b -> a to b } } ?: break
            i = dLon.second
            lat += dLat.first
            lon += dLon.first
            val p = LatLon(lat / f, lon / f)
            if (p.valid) out += p
        }
        return out
    }

    /** One zig-zag varint, and where the next starts; null on a truncated or foreign character. */
    private fun next(s: String, from: Int): Pair<Long, Int>? {
        var i = from
        var shift = 0
        var result = 0L
        while (true) {
            if (i >= s.length || shift > MAX_SHIFT) return null
            val b = s[i++].code - OFFSET
            if (b < 0 || b > OFFSET) return null
            result = result or ((b and CHUNK).toLong() shl shift)
            shift += CHUNK_BITS
            if (b < MORE) break
        }
        val v = if (result and 1L != 0L) (result shr 1).inv() else result shr 1
        return v to i
    }

    private const val MAX_SHIFT = 60
}

/** Why a search or a route came back empty: the driver is told which, because the fix differs (wait for signal, or try again). */
enum class NetFail(
    /** Worth asking again by itself, at a growing gap: a server down or a login page passes, as a lost signal does; no road does not. */
    val retries: Boolean,
) { Offline(true), Server(true), NotFound(false) }

/** A result or the reason there is none. */
sealed interface Fetched<out T> {
    data class Ok<T>(val value: T) : Fetched<T>
    data class Failed(val why: NetFail) : Fetched<Nothing>
}

/** The split screen's own navigation, from "no destination" through finding a route and guiding to arriving. */
sealed interface NavState {
    /** No destination. */
    data object Idle : NavState

    /** A destination, and the route to it on its way ([waitingForGps] when there is no fix to route from yet). */
    data class Planning(val to: Destination, val waitingForGps: Boolean = false) : NavState

    /** Driving a route. [rerouting] while a new one is asked for (off the route); [offline] when that failed for want of signal. */
    data class Guiding(
        val route: Route,
        val progress: RouteProgress?,
        val rerouting: Boolean = false,
        val offline: Boolean = false,
    ) : NavState

    /** No route came back; [why] says what to tell the driver. Retried on its own when that can pass ([NetFail.retries]). */
    data class Failed(val to: Destination, val why: NetFail) : NavState

    data class Arrived(val to: Destination) : NavState
}

/** Finding a place by name: what was asked, the places found, and whether the answer is still on its way or failed. */
data class PlaceSearch(val query: String = "", val busy: Boolean = false, val results: List<Destination> = emptyList(), val failed: NetFail? = null)

/** The split screen's navigation as the screen sees it (OpenNav on the unit, a fake in tests). */
interface Navigator : PlaceBook {
    val state: kotlinx.coroutines.flow.StateFlow<NavState>
    val search: kotlinx.coroutines.flow.StateFlow<PlaceSearch>
    val recents: kotlinx.coroutines.flow.StateFlow<List<Destination>>
    fun find(query: String)

    /**
     * Navigates to a place said or typed as words ("Toit Indiranagar", "the airport"): it is looked up near the car and driven to at
     * once, the place named exactly so when there is one, else the best match (a spoken destination must not wait for a tap while
     * driving). [outcome] gets the place driven to, or null when nothing was found or the search failed; not called when a newer
     * search or Stop overtook it. [routed] says once whether there is a route to drive (true only when one came back): Meg says
     * "Starting navigation" on that, never on the place alone.
     */
    fun navigateTo(query: String, routed: (Boolean) -> Unit = {}, outcome: (Destination?) -> Unit = {})

    /** The stops on the way, where this navigator keeps them; null where it does not. */
    val stops: StopBook? get() = null

    /** What every shown or spoken arrival time goes through ([ArrivalTime]); the router's own seconds unless the app sets another. */
    val arrival: ArrivalTime get() = ArrivalTime.ROUTER

    /** When the trip under way began (wall clock): the hour its arrival times are learned and shown by ([DriveTimes.shown]). Null: none. */
    val startedMs: Long? get() = null

    /** Each guided trip that reaches its destination, once ([GuidedDrive]); a drive ended by End or by itself sends nothing. */
    val finished: kotlinx.coroutines.flow.Flow<GuidedDrive> get() = kotlinx.coroutines.flow.emptyFlow()
    fun clearSearch()
    fun go(place: Destination)
    fun stop()
    fun retry()
}

/** The driver's saved Home and Work ([SavedWords]: "take me home" drives to Home, with no search). */
interface PlaceBook {
    val saved: kotlinx.coroutines.flow.StateFlow<SavedPlaces> get() = NO_SAVED

    /** Saves [place] as [kind], replacing the one there; null removes it. Kept across restarts. */
    fun save(kind: SavedKind, place: Destination?) = Unit

    /**
     * Saves where the car stands as [kind], from a fresh and close enough GPS fix only; else says why not ([SaveHere]). With a place
     * there already it changes nothing and answers [SaveHere.Taken] unless [replace]. With no fresh fix it wakes the GPS and waits up
     * to about 10 s ([SaveWait.waiting]). [done] gets one answer on the main thread, before this returns when it is known at once,
     * never after [SaveWait.cancel]. Nothing leaves the unit: no lookup names the place.
     */
    fun saveHere(kind: SavedKind, replace: Boolean = false, done: (SaveHere) -> Unit): SaveWait {
        done(SaveHere.NotHere)
        return SaveWait.DONE
    }
}

/** No saved places: the default of a [Navigator] that keeps none. */
private val NO_SAVED: kotlinx.coroutines.flow.StateFlow<SavedPlaces> = kotlinx.coroutines.flow.MutableStateFlow(SavedPlaces())
