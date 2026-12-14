package dev.kuntal.cockpit.source

import android.content.SharedPreferences
import android.os.SystemClock
import dev.kuntal.cockpit.data.Fetched
import dev.kuntal.cockpit.data.GeoFix
import dev.kuntal.cockpit.data.LatLon
import dev.kuntal.cockpit.data.MapMath
import dev.kuntal.cockpit.data.NavState
import dev.kuntal.cockpit.data.Navigator
import dev.kuntal.cockpit.data.NetFail
import dev.kuntal.cockpit.data.Destination
import dev.kuntal.cockpit.data.PlaceSearch
import dev.kuntal.cockpit.data.Route
import dev.kuntal.cockpit.data.RouteProgress
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * The split screen's own navigation on open data: find a place ([find]), route to it ([go]), follow the car along the route ([onFix])
 * and route again when it leaves it, until it arrives. Everything runs on the main thread except the HTTP calls ([io]).
 *
 * The destination and the last few places driven to are kept in [prefs], so a restart in the middle of a drive (the head unit losing
 * power at a petrol pump) carries on to the same place once the GPS has a fix. [clock] is the monotonic clock, in milliseconds.
 */
class OpenNav(
    private val client: OpenRoute,
    private val prefs: SharedPreferences?,
    fixes: StateFlow<GeoFix?>,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val clock: () -> Long = SystemClock::elapsedRealtime,
    private val wall: () -> Long = System::currentTimeMillis,
): Navigator {
    private val _state = MutableStateFlow<NavState>(NavState.Idle)
    override val state: StateFlow<NavState> = _state
    private val _search = MutableStateFlow(PlaceSearch())
    override val search: StateFlow<PlaceSearch> = _search
    private val _recents = MutableStateFlow(loadRecents())
    override val recents: StateFlow<List<Destination>> = _recents

    private var fix: GeoFix? = null
    private var routing: Job? = null
    private var searching: Job? = null
    private var segment = 0
    private var offCount = 0
    private var routedAt = Long.MIN_VALUE / 2
    private var arrivedAt = 0L

    init {
        restore()
        scope.launch { fixes.collect { f -> if (f != null) onFix(f) } }
    }

    /** Looks for places called [query] near the car. A newer search replaces one still on its way. */
    override fun find(query: String) {
        val q = query.trim()
        searching?.cancel()
        if (q.isEmpty()) { _search.value = PlaceSearch(); return }
        _search.value = PlaceSearch(q, busy = true)
        val near = fix?.at
        searching = scope.launch {
            val r = withContext(io) { client.search(q, near) }
            _search.value = when (r) {
                is Fetched.Ok -> PlaceSearch(q, results = r.value, failed = if (r.value.isEmpty()) NetFail.NotFound else null)
                is Fetched.Failed -> PlaceSearch(q, failed = r.why)
            }
        }
    }

    override fun clearSearch() { searching?.cancel(); _search.value = PlaceSearch() }

    /** Starts guiding to [place]: routes now from the last fix, or as soon as there is one. */
    override fun go(place: Destination) {
        if (!place.at.valid) return
        clearSearch()
        remember(place)
        save(place)
        segment = 0
        offCount = 0
        route(place, rerouteOf = null)
    }

    /** Ends the drive: no destination, nothing kept for a restart. */
    override fun stop() {
        routing?.cancel()
        routing = null
        save(null)
        _state.value = NavState.Idle
    }

    /** Tries again after a failure (the driver's "Retry"). */
    override fun retry() {
        when (val s = _state.value) {
            is NavState.Failed -> route(s.to, rerouteOf = null)
            is NavState.Guiding -> route(s.route.to, rerouteOf = s.route)
            else -> Unit
        }
    }

    /** Every GPS fix: moves the car along the route, notices arrival and leaving the route, and starts a route that was waiting. */
    fun onFix(f: GeoFix) {
        if (!f.at.valid) return
        fix = f
        when (val s = _state.value) {
            is NavState.Planning -> if (s.waitingForGps) route(s.to, rerouteOf = null)
            is NavState.Failed -> if (s.why == NetFail.Offline && clock() - routedAt > RETRY_MS) route(s.to, rerouteOf = null)
            is NavState.Guiding -> follow(s, f)
            is NavState.Arrived -> if (clock() - arrivedAt > ARRIVED_SHOWN_MS) _state.value = NavState.Idle
            NavState.Idle -> Unit
        }
    }

    private fun follow(s: NavState.Guiding, f: GeoFix) {
        val p = RouteProgress.of(s.route, f.at, segment) ?: return
        segment = p.segment
        if (p.arrived) {
            routing?.cancel()
            save(null)
            arrivedAt = clock()
            _state.value = NavState.Arrived(s.route.to)
            return
        }
        offCount = if (p.offM > RouteProgress.OFF_ROUTE_M || wrongWay(s.route, p.segment, f)) offCount + 1 else 0
        _state.value = s.copy(progress = p)
        val due = clock() - routedAt > if (s.offline) RETRY_MS else REROUTE_GAP_MS
        if (offCount >= OFF_FIXES && routing?.isActive != true && due) route(s.route.to, rerouteOf = s.route)
    }

    /**
     * Driving along the line but against it (the driver turned back): every fix is on the route, so only the heading tells. Counted
     * like a fix off the route, and the new route starts the way the car now points.
     */
    private fun wrongWay(r: Route, seg: Int, f: GeoFix): Boolean {
        val heading = f.bearing ?: return false
        if (!f.moving || r.along[seg + 1] - r.along[seg] < SHORT_SEGMENT_M) return false     // a stub's direction means nothing
        val turn = Math.floorMod((MapMath.bearingDeg(r.points[seg], r.points[seg + 1]) - heading).roundToInt(), FULL_TURN)
        return turn in WRONG_WAY_DEG..FULL_TURN - WRONG_WAY_DEG
    }

    private fun route(to: Destination, rerouteOf: Route?) {
        val from = fix
        if (from == null) { _state.value = NavState.Planning(to, waitingForGps = true); return }
        routing?.cancel()
        routedAt = clock()
        _state.value = if (rerouteOf != null) {
            (_state.value as? NavState.Guiding)?.copy(rerouting = true, offline = false) ?: NavState.Guiding(rerouteOf, null, rerouting = true)
        } else {
            NavState.Planning(to)
        }
        routing = scope.launch {
            val r = withContext(io) { client.route(from.at, to, from.bearing.takeIf { from.moving }) }
            when (r) {
                is Fetched.Ok -> {
                    segment = 0
                    offCount = 0
                    _state.value = NavState.Guiding(r.value, fix?.let { RouteProgress.of(r.value, it.at) })
                }
                is Fetched.Failed -> _state.value = if (rerouteOf != null) {
                    // Keep showing the old route: it is still the best idea of the way there, and the router is asked again later.
                    (_state.value as? NavState.Guiding)?.copy(rerouting = false, offline = true) ?: NavState.Failed(to, r.why)
                } else {
                    NavState.Failed(to, r.why)
                }
            }
        }
    }

    /** A destination left by a restart in the middle of a drive, if it is recent enough to still be wanted. */
    private fun restore() {
        val p = prefs ?: return
        val to = decode(read { p.getString(KEY_TO, null) }) ?: return
        val age = wall() - (read { p.getLong(KEY_TO_AT, 0L) } ?: 0L)
        if (age in 0..RESUME_MS) _state.value = NavState.Planning(to, waitingForGps = true) else save(null)
    }

    private fun save(to: Destination?) {
        val e = prefs?.edit() ?: return
        if (to == null) e.remove(KEY_TO).remove(KEY_TO_AT) else e.putString(KEY_TO, encode(to)).putLong(KEY_TO_AT, wall())
        e.apply()
    }

    private fun remember(place: Destination) {
        val list = (listOf(place) + _recents.value.filterNot { same(it, place) }).take(RECENTS)
        _recents.value = list
        prefs?.edit()?.putString(KEY_RECENTS, list.joinToString("\n") { encode(it) })?.apply()
    }

    private fun loadRecents(): List<Destination> =
        read { prefs?.getString(KEY_RECENTS, null) }.orEmpty().lines().mapNotNull { decode(it) }.take(RECENTS)

    /** A saved value, or null when the key holds another type (left by an older build): that must not stop the app starting. */
    private fun <T> read(get: () -> T?): T? = try { get() } catch (_: ClassCastException) { null }

    private fun same(a: Destination, b: Destination) = a.name == b.name && MapMath.distanceM(a.at, b.at) < SAME_PLACE_M

    private companion object {
        const val KEY_TO = "nav.to"
        const val KEY_TO_AT = "nav.to.at"
        const val KEY_RECENTS = "nav.recents"
        const val RECENTS = 5
        const val SAME_PLACE_M = 100.0
        const val OFF_FIXES = 3                         // three fixes in a row off the route: a real detour, not GPS jitter
        const val REROUTE_GAP_MS = 8_000L
        const val RETRY_MS = 20_000L
        const val ARRIVED_SHOWN_MS = 60_000L
        const val SHORT_SEGMENT_M = 5.0
        const val WRONG_WAY_DEG = 135                   // facing more than this away from the line: going back along it, not turning
        const val FULL_TURN = 360
        const val RESUME_MS = 2 * 60 * 60 * 1000L       // a drive is picked up again within two hours of the last change

        /** One line per place: tabs and newlines in a name are flattened so they can never break the format. */
        fun encode(p: Destination) = listOf(p.name, p.detail, p.at.lat.toString(), p.at.lon.toString())
            .joinToString("\t") { it.replace('\t', ' ').replace('\n', ' ') }

        fun decode(s: String?): Destination? {
            val f = s?.split('\t') ?: return null
            if (f.size != FIELDS) return null
            val at = LatLon(f[2].toDoubleOrNull() ?: return null, f[3].toDoubleOrNull() ?: return null)
            return if (at.valid && f[0].isNotBlank()) Destination(f[0], f[1], at) else null
        }

        const val FIELDS = 4
    }
}
