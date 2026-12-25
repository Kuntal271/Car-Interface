package dev.kuntal.cockpit.source

import dev.kuntal.cockpit.data.Destination
import dev.kuntal.cockpit.data.Fetched
import dev.kuntal.cockpit.data.LatLon
import dev.kuntal.cockpit.data.NavState
import dev.kuntal.cockpit.data.PlaceQuery
import dev.kuntal.cockpit.data.Route
import dev.kuntal.cockpit.data.goesThrough
import dev.kuntal.cockpit.data.RouteProgress
import dev.kuntal.cockpit.data.StopBook
import dev.kuntal.cockpit.data.StopNote
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * The stops of a drive on our own map (item 14): up to [StopBook.MAX], in the order said, all in the one route request ([OpenNav]
 * passes [list] as the route's via points). A kind of place ("petrol pump") is the one ahead on the route that takes the car least off
 * it, never one already behind. Adding one asks for a new route; while it comes the old one is guided, and if none comes it stays.
 * Main thread, like OpenNav.
 */
class TripStops(
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher,
    private val state: () -> NavState,
    /** Asks for a new route through [list] from where the car is (OpenNav's reroute). */
    private val reroute: () -> Unit,
    private val search: (String, LatLon?) -> Fetched<List<Destination>>,
    private val near: () -> LatLon?,
) : StopBook {
    private val _list = MutableStateFlow<List<Destination>>(emptyList())
    override val list: StateFlow<List<Destination>> = _list
    private val _note = MutableStateFlow<StopNote?>(null)
    override val note: StateFlow<StopNote?> = _note

    /** A stop found, the time left before it was put on the route, and who waits for the answer. */
    private data class Ask(val place: Destination, val done: (StopNote) -> Unit, val before: Double = 0.0)

    /** The stop whose route is on its way: told once it comes, or does not, or the stop is taken off first (drive finding 43). */
    private var pending: Ask? = null
    /** Stops found while another's route was still coming: put on one at a time, so each is answered with its own minutes (finding 42). */
    private val waiting = ArrayDeque<Ask>()
    /** Searches on their way: they count towards [StopBook.MAX]. */
    private var asking = 0
    /** The drive the stops belong to: a search that comes back after End or a new destination is not added to the next one. */
    private var trip = 0

    override fun add(query: String, done: (StopNote) -> Unit) {
        if (state() !is NavState.Guiding) return tell(StopNote.NoTrip, done)
        if (full) return tell(StopNote.TooMany, done)
        val kind = PlaceQuery.of(query).kind
        val around = near()
        val mine = trip
        asking++
        scope.launch {
            val got = try { withContext(io) { search(query, around) } } finally { if (mine == trip) asking-- }
            val now = (state() as? NavState.Guiding)?.takeIf { mine == trip }
                ?: run { tell(StopNote.NoTrip, done); return@launch }                      // the drive ended meanwhile
            // no signal, or the server failed: not the same as nothing there
            val found = (got as? Fetched.Ok)?.value ?: run { tell(StopNote.NotSearched(query), done); return@launch }
            val place = if (kind) leastDetour(found, now) else found.firstOrNull()
            if (place == null) { tell(StopNote.NotFound(query), done); return@launch }
            queue(Ask(place, done), now)
        }
    }

    override fun add(place: Destination, done: (StopNote) -> Unit) {
        val now = state() as? NavState.Guiding ?: return tell(StopNote.NoTrip, done)
        if (full) return tell(StopNote.TooMany, done)
        queue(Ask(place, done), now)
    }

    private val full: Boolean get() = _list.value.size + waiting.size + asking >= StopBook.MAX

    /** One at a time: a stop found while another's route is coming waits for that one. */
    private val queue = { a: Ask, now: NavState.Guiding -> if (pending != null) waiting.addLast(a) else start(a, now) }

    /** Puts [a] on the route and asks for the route through it. */
    private fun start(a: Ask, now: NavState.Guiding) {
        pending = a.copy(before = now.progress?.leftS ?: now.route.durationS)
        _list.value = inOrder(_list.value, a.place, now.route)
        reroute()
    }

    /** The next stop found while one was waiting for its route, if any; the drive gone, it is told so. */
    private fun next() {
        val a = waiting.removeFirstOrNull() ?: return
        (state() as? NavState.Guiding)?.let { start(a, it) } ?: tell(StopNote.NoTrip, a.done)
    }

    override fun remove(index: Int) {
        val place = _list.value.getOrNull(index) ?: return
        _list.value = _list.value.filterIndexed { i, _ -> i != index }
        pending?.takeIf { it.place == place }?.let { pending = null; tell(StopNote.Removed(place), it.done) }
        if (state() is NavState.Guiding) reroute()
    }

    /** A new route came (through the stops left): a stop waiting for it is added, with the minutes it adds. */
    fun routed(r: Route) {
        val a = pending ?: return next()
        pending = null
        val added = ((r.durationS - a.before) / SECONDS_PER_MIN).roundToInt().coerceAtLeast(0)
        tell(StopNote.Added(a.place, added), a.done)
        next()
    }

    /** No route came: a stop waiting for it comes off again, and the old route goes on. */
    fun failed() {
        val a = pending ?: return next()         // the one it was for was taken off meanwhile: the stops behind it still get their turn
        pending = null
        _list.value = _list.value - a.place
        tell(StopNote.NoRoute(a.place), a.done)
        next()
    }

    /**
     * The car at [p] on [r]: the next stop reached is done, and the drive carries on to the one after or the destination. True when
     * [r] still goes through a stop ahead that is off the list (taken off with no signal, or before a restart on the kept route): it
     * is out of date, and a new route is due even on it. Facing [against] the line nothing is reached: the car may be on the other side
     * of the road, short of a U-turn, with the stop still to come.
     */
    fun passing(r: Route, p: RouteProgress, against: Boolean): Boolean {
        if (against) return false
        fun reached(stop: Destination): Boolean {
            val at = r.stops.firstOrNull { it.place == stop }?.pointIndex ?: return false
            return p.offM <= RouteProgress.OFF_ROUTE_M && r.along[at.coerceIn(0, r.along.size - 1)] - p.alongM <= REACHED_M
        }
        // two stops at one place (a pump and its cafe) are reached together
        val done = _list.value.takeWhile(::reached)
        if (done.isNotEmpty()) {
            _list.value = _list.value.drop(done.size)
            _note.value = StopNote.Reached(done.last(), _list.value.firstOrNull()?.name ?: r.to.name)
        }
        // judged by the stops left: the one just reached is no reason for a new route. A stop being added is not a stale route yet.
        return pending == null && !r.goesThrough(_list.value, p.alongM)
    }

    /** A new destination, or the drive ended: no stops. */
    fun clear() {
        trip++
        asking = 0
        val left = listOfNotNull(pending) + waiting
        pending = null
        waiting.clear()
        _list.value = emptyList()
        _note.value = null
        left.forEach { it.done(StopNote.NoTrip) }       // whoever waits is answered: there is no drive to add it to now
    }

    /** Keeps the stops left as they were (a restart), without asking for anything. */
    fun restore(stops: List<Destination>) { _list.value = stops.filter { it.at.valid }.take(StopBook.MAX) }

    private val tell = { n: StopNote, done: (StopNote) -> Unit -> _note.value = n; done(n) }

    private companion object {
        /**
         * [list] with [place] put where the road reaches it (night review M7): before the first stop that lies further along [r]. A pump
         * 2 km ahead goes before a stop 15 km ahead, not after it. Where either is not known on the line, it goes last, as before.
         */
        fun inOrder(list: List<Destination>, place: Destination, r: Route): List<Destination> {
            val at = RouteProgress.of(r, place.at)?.alongM ?: return list + place
            val along = r.stops.associate { it.place to r.along[it.pointIndex.coerceIn(0, r.along.size - 1)] }
            val i = list.indexOfFirst { (along[it] ?: return list + place) > at }
            return if (i < 0) list + place else list.take(i) + place + list.drop(i)
        }

        const val SECONDS_PER_MIN = 60.0
        const val REACHED_M = dev.kuntal.cockpit.data.STOP_REACHED_M
        /** A place this far behind the car along the route is behind it: never a stop to turn back for. */
        const val BEHIND_M = 50.0

        /** Of the places found, the one ahead on the route that takes the car least off it; none ahead: null. */
        fun leastDetour(found: List<Destination>, s: NavState.Guiding): Destination? {
            val car = s.progress?.alongM ?: 0.0
            return found.mapNotNull { d -> RouteProgress.of(s.route, d.at)?.let { d to it } }
                .filter { (_, p) -> p.alongM > car - BEHIND_M }
                .minByOrNull { (_, p) -> p.offM }?.first
        }
    }
}
