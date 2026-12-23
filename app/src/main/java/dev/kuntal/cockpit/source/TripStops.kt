package dev.kuntal.cockpit.source

import dev.kuntal.cockpit.data.Destination
import dev.kuntal.cockpit.data.Fetched
import dev.kuntal.cockpit.data.LatLon
import dev.kuntal.cockpit.data.NavState
import dev.kuntal.cockpit.data.PlaceQuery
import dev.kuntal.cockpit.data.Route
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

    /** The stop just added, the time left before it, and who waits for the answer: told once the new route comes, or does not. */
    private var pending: Triple<Destination, Double, (StopNote) -> Unit>? = null

    override fun add(query: String, done: (StopNote) -> Unit) {
        if (state() !is NavState.Guiding) return tell(StopNote.NoTrip, done)
        if (_list.value.size >= StopBook.MAX) return tell(StopNote.TooMany, done)
        val kind = PlaceQuery.of(query).kind
        val around = near()
        scope.launch {
            val got = withContext(io) { search(query, around) }
            // no signal, or the server failed: not the same as nothing there
            val found = (got as? Fetched.Ok)?.value ?: run { tell(StopNote.NotSearched(query), done); return@launch }
            val now = state() as? NavState.Guiding ?: run { tell(StopNote.NoTrip, done); return@launch }     // the drive ended meanwhile
            val place = if (kind) leastDetour(found, now) else found.firstOrNull()
            if (place == null) { tell(StopNote.NotFound(query), done); return@launch }
            pending = Triple(place, now.progress?.leftS ?: now.route.durationS, done)
            _list.value = _list.value + place
            reroute()
        }
    }

    override fun remove(index: Int) {
        if (index !in _list.value.indices) return
        _list.value = _list.value.filterIndexed { i, _ -> i != index }
        if (state() is NavState.Guiding) reroute()
    }

    /** A new route came (through the stops left): a stop waiting for it is added, with the minutes it adds. */
    fun routed(r: Route) {
        val (place, before, done) = pending ?: return
        pending = null
        val added = ((r.durationS - before) / SECONDS_PER_MIN).roundToInt().coerceAtLeast(0)
        tell(StopNote.Added(place, added), done)
    }

    /** No route came: a stop waiting for it comes off again, and the old route goes on. */
    fun failed() {
        val (place, _, done) = pending ?: return
        pending = null
        _list.value = _list.value - place
        tell(StopNote.NoRoute(place), done)
    }

    /** The car at [p] on [r]: the next stop reached is done, and the drive carries on to the one after or the destination. */
    fun passing(r: Route, p: RouteProgress) {
        val next = _list.value.firstOrNull() ?: return
        val at = r.stops.firstOrNull { it.place == next }?.pointIndex ?: return
        if (r.along[at.coerceIn(0, r.along.size - 1)] - p.alongM > REACHED_M || p.offM > RouteProgress.OFF_ROUTE_M) return
        _list.value = _list.value.drop(1)
        _note.value = StopNote.Reached(next, _list.value.firstOrNull()?.name ?: r.to.name)
    }

    /** A new destination, or the drive ended: no stops. */
    fun clear() { pending = null; _list.value = emptyList(); _note.value = null }

    /** Keeps the stops left as they were (a restart), without asking for anything. */
    fun restore(stops: List<Destination>) { _list.value = stops.filter { it.at.valid }.take(StopBook.MAX) }

    private fun tell(n: StopNote, done: (StopNote) -> Unit) { _note.value = n; done(n) }

    private companion object {
        const val SECONDS_PER_MIN = 60.0
        const val REACHED_M = 40.0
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
