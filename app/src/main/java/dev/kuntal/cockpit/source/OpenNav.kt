package dev.kuntal.cockpit.source

import android.content.SharedPreferences
import android.os.SystemClock
import dev.kuntal.cockpit.data.ArrivalTime
import dev.kuntal.cockpit.data.Fetched
import dev.kuntal.cockpit.data.GeoFix
import dev.kuntal.cockpit.data.GuidedDrive
import dev.kuntal.cockpit.data.LatLon
import dev.kuntal.cockpit.data.MapMath
import dev.kuntal.cockpit.data.NavState
import dev.kuntal.cockpit.data.Navigator
import dev.kuntal.cockpit.data.NetFail
import dev.kuntal.cockpit.data.Destination
import dev.kuntal.cockpit.data.PlaceBook
import dev.kuntal.cockpit.data.PlaceSearch
import dev.kuntal.cockpit.data.Route
import dev.kuntal.cockpit.data.RouteProgress
import dev.kuntal.cockpit.data.RouteSource
import dev.kuntal.cockpit.data.SaveHere
import dev.kuntal.cockpit.data.SavedKind
import dev.kuntal.cockpit.data.SavedPlaces
import dev.kuntal.cockpit.data.SavedWords
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.dropWhile
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.first
import dev.kuntal.cockpit.data.SaveWait
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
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
    prefs: SharedPreferences?,
    fixes: StateFlow<GeoFix?>,
    // An unexpected error in one routing call must not take the whole launcher down: the drive just stays as it was.
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + CoroutineExceptionHandler { _, _ -> }),
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val clock: () -> Long = SystemClock::elapsedRealtime,
    wall: () -> Long = System::currentTimeMillis,
    private val gps: (Boolean) -> Unit = {},
    // The route being guided, kept whole (item 17): a restart with no network guides on. Null: only the destination is kept.
    routeFile: java.io.File? = null,
    // The GPS woken for "set this as home" and let rest again: a hold of its own, apart from the drive's ([gps]).
    hereGps: (Boolean) -> Unit = {},
    // Whether precise location is allowed: with only "approximate", "set this as home" says so rather than wait for a close fix.
    precise: () -> Boolean = { true },
    // Each time Android says a network is there again: a route that waits for one is asked at once, not at the next of the growing
    // retries, which came 150 to 320 s late (the drive tester's finding). Nothing is asked more often while there is none.
    networkBack: kotlinx.coroutines.flow.Flow<Unit> = kotlinx.coroutines.flow.emptyFlow(),
    // The GPS woken for a search whose only known position is old ([FreshFix]): a hold of its own too.
    searchGps: (Boolean) -> Unit = {},
    // Who writes and reads [routeFile]: a thread of its own in the app, never the main one.
    fileIo: java.util.concurrent.Executor = java.util.concurrent.Executor { it.run() },
    // The driver asked for a new trip, by voice or touch; its route may come much later.
    private val asked: () -> Unit = {},
    // The first route of a trip the driver just asked for came back (not a new one on the way, nor one taken up after a restart). Told
    // before [state] says so: what it adds is said with the opening line.
    private val started: () -> Unit = {},
    // Where the car is when the GPS is not running (Meg asked from another screen): searches are still made around it.
    private val lastKnown: () -> LatLon? = { null },
) : Navigator, PlaceBook by SavedBook(
    NavStore(prefs, wall = wall),
    HereFix(fixes, clock, { "Saved here, " + SAVED_DAY.format(java.time.Instant.ofEpochMilli(wall())) }, hereGps, scope, precise),
) {
    private val store = NavStore(prefs, RouteFile(routeFile, fileIo, wall), wall)
    /** Where routes come from: a live-traffic provider put in front of the open router ([RouteSource]); null: the open router itself. */
    var routes: RouteSource? = null
    private val source: RouteSource get() = routes ?: client

    /** The stops on the way (item 14): every route is asked through the ones left. */
    override val stops: TripStops = TripStops(scope, io, { _state.value }, { retry() }, { q, at -> client.search(q, at) }, { near })

    /** Every arrival time shown or said ([ArrivalTime]): the router's own, or the driver's own drives' (set by OpenMaps). */
    override var arrival: ArrivalTime = ArrivalTime.ROUTER

    /** The guided trip just finished at its destination, for learning arrival times ([GuidedDrive]). */
    private val _finished = MutableSharedFlow<GuidedDrive>(extraBufferCapacity = FINISHED_BUFFER)
    override val finished: SharedFlow<GuidedDrive> = _finished.asSharedFlow()
    private val log = TripLog(clock, wall)
    override val startedMs: Long? get() = log.startedMs
    /** How far off the route the car is now: what a new route is asked for from. */
    private val offNowM: Double get() = (_state.value as? NavState.Guiding)?.progress?.offM ?: 0.0
    private val _state = MutableStateFlow<NavState>(NavState.Idle)
    override val state: StateFlow<NavState> = _state
    private val finder = PlaceFinder(client, scope, io, FreshFix(fixes, clock, searchGps))
    override val search: StateFlow<PlaceSearch> get() = finder.results
    private val _recents = MutableStateFlow(store.recents())
    override val recents: StateFlow<List<Destination>> = _recents

    private var fix: GeoFix? = null
    /** When [fix] was taken, not when it came: a feed hands a new listener its last one, which may be from the start of the drive. */
    private var fixAt = Long.MIN_VALUE / 2
    private val freshFix: GeoFix? get() = fix?.takeIf { clock() - fixAt <= FreshFix.MAX_AGE_MS }
    /** Where to search around: a fix younger than [FreshFix.MAX_AGE_MS] (the GPS may have stopped long ago), else the phone's last known. */
    private val near: LatLon? get() = freshFix?.at ?: lastKnown()?.takeIf { it.valid }

    /**
     * Where a route starts. No fix yet (a trip asked for from another screen, the GPS just woken): the phone's last known position,
     * now; if it was stale the first fixes put the car off the route, and the usual reroute corrects it.
     */
    private val startFrom: GeoFix? get() = freshFix ?: lastKnown()?.takeIf { it.valid }?.let { GeoFix(it.lat, it.lon) }

    /**
     * The only position known is an old fix: with an adapter the GPS rests on a long drive, and this is where it began. A last known
     * place that is not that fix is newer, or of unknown age: a route starts from it at once.
     */
    private val onlyOldFix: Boolean get() = freshFix == null && fix.let { it != null && lastKnown() == it.at }
    /** The search for the place to drive to waited for a fresh fix already ([FreshFix]): its route does not wait again. */
    private var waited = false
    /** The GPS a route waits for is there: any position when there was none, a fresh fix when [go] waits for one. */
    private val gpsCame: Boolean
        get() = (_state.value as? NavState.Planning)?.waitingForGps == true && (freshFix != null || routing?.isActive != true)

    /** Told once whether [navigateTo]'s place got a route ([Navigator.navigateTo]'s routed). */
    private var onRouted: ((Boolean) -> Unit)? = null

    /**
     * A drive nobody ends (parked a street short, End never tapped; or no internet, asking the router again and again) ends by itself
     * once the car has not moved for [PARKED_END_MS], and with it the GPS it held (drive finding 4, guard G-13).
     */
    private val parked = Watchdog(scope, PARKED_END_MS, clock) { stop() }
    /** Where the car was when [parked] last started over. */
    private var parkedAt: LatLon? = null
    /** "You have arrived" for a minute, then the drive is over and the GPS rests, whether or not a fix comes (finding 13). */
    private val arrivedEnd = Watchdog(scope, ARRIVED_SHOWN_MS, clock) { if (_state.value is NavState.Arrived) _state.value = NavState.Idle }
    /** Routes asked for in a row that no internet, or the server, failed: the next try waits longer each time ([retryGap]), up to five minutes. */
    private var offlineTries = 0
    private val retryGap: Long get() = RETRY_MS shl (offlineTries.coerceIn(1, MAX_DOUBLINGS + 1) - 1)
    private var routing: Job? = null
    private var segment = 0
    /** The car's heading when it last moved: the snap to the route keeps to the carriageway it drives on ([RouteProgress.of]). */
    private var heading: Float? = null
    private var offCount = 0
    private var routedAt = Long.MIN_VALUE / 2
    private var arrivedAt = 0L
    private var savedAt = 0L

    init {
        retry()                                           // a drive a restart cut short goes on
        // A restart keeps the stops left. Not the list as it starts: with the clock not set nothing resumed, but the drive and its
        // stops are kept for the next start (drive finding 40); only a change is written.
        val atStart = stops.list.value
        scope.launch { stops.list.dropWhile { it == atStart }.collect { store.stops = it } }
        // recents brought in from a copy show at once, and the next route keeps them (it never writes the old list back)
        store.watch(saved = false) { _recents.value = store.recents() }
        scope.launch { fixes.collect { f -> if (f != null) onFix(f) } }
        scope.launch {
            networkBack.collect {
                parked.check()                            // last night's drive: the network may wake before the GPS
                val s = _state.value
                val waiting = (s as? NavState.Failed)?.why?.retries == true || (s as? NavState.Guiding)?.offline == true
                if (waiting && routing?.isActive != true) { offlineTries = 0; retry() }
            }
        }
        // The GPS stays on for as long as a drive is on, whatever screen is showing, so guidance and arrival carry on behind it.
        scope.launch { _state.map { it != NavState.Idle }.distinctUntilChanged().collect(gps) }
        // The two ends nobody has to tap: a minute after arriving, and a drive the car has not moved on for a long while
        scope.launch {
            _state.collect { s ->
                when (s) {
                    is NavState.Arrived -> { parked.cancel(); if (!arrivedEnd.armed) arrivedEnd.arm() }
                    NavState.Idle -> { parked.cancel(); arrivedEnd.cancel() }
                    else -> if (!parked.armed) parked.arm()
                }
            }
        }
    }

    /** Looks for places called [query] near the car. A newer search replaces one still on its way. */
    override fun find(query: String) = finder.find(query, { near }, drive = false) { }

    override fun navigateTo(query: String, routed: (Boolean) -> Unit, outcome: (Destination?) -> Unit) {
        onRouted = null
        // "Take me home": the saved place itself, never a search for the word (any place with "Home" in its name could win). Not saved
        // here: no search and no route either; the trip goes on to Google Maps, which knows the driver's own Home.
        SavedWords.of(query)?.let { kind ->
            val place = saved.value[kind] ?: run { outcome(null); routed(false); return }
            onRouted = routed
            go(place)
            outcome(place)
            return
        }
        // Nowhere to search around and nothing to route from (location off, never had a fix): the whole world's first "airport" could
        // be in another country. The trip goes to Google Maps, which finds the car itself.
        if (near == null) { outcome(null); routed(false); return }
        // The GPS for the lookup and the route's start, though the map may not be on screen (asked for from YouTube Music, say).
        gps(true)
        finder.find(query, { near }, drive = true) { found ->
            if (found != null) {
                onRouted = routed
                waited = true
                go(found)
                waited = false
            } else {
                if (_state.value == NavState.Idle) gps(false)          // nothing to drive to: the GPS rests again
                routed(false)
            }
            outcome(found)
        }
    }

    override fun clearSearch() = finder.clear()

    /**
     * Starts guiding to [place]: routes now from the last fix, or as soon as there is one. From an old one only after a short wait
     * for a fresh one, which the GPS, woken with the drive, mostly has by then ([onFix]).
     */
    override fun go(place: Destination) {
        if (!place.at.valid) return
        asked()
        val wait = !waited && onlyOldFix
        clearSearch()
        stops.clear()                                     // a new destination: the old trip's stops go with it
        log.clear()
        _recents.value = store.remember(place, _recents.value)
        store.save(place)
        savedAt = clock()
        segment = 0
        offCount = 0
        heading = null
        parked.arm()                                      // a new destination: the clock to a forgotten drive starts again
        if (!wait) return route(place, rerouteOf = null)
        routing?.cancel()
        routing = scope.launch { delay(FreshFix.WAIT_MS); route(place, rerouteOf = null) }
        _state.value = NavState.Planning(place, waitingForGps = true)
    }

    /** Ends the drive: no destination, nothing kept for a restart. */
    override fun stop() {
        if (finder.drives) clearSearch()                  // a place said a moment ago must not start the drive just ended
        onRouted = null
        stops.clear()
        heading = null
        log.clear()
        parked.cancel()
        arrivedEnd.cancel()
        routing?.cancel()
        routing = null
        store.save(null)
        if (_state.value == NavState.Idle) gps(false)    // a look-up ended before any drive: the GPS it held for it rests
        _state.value = NavState.Idle
    }

    /**
     * Tries again after a failure (the driver's "Retry"). With no drive on, takes up the one a restart cut short, if it is recent: at the
     * start, and once more when the unit's clock was set only later ([OpenMaps.carryOn]).
     */
    override fun retry() {
        when (val s = _state.value) {
            is NavState.Failed -> route(s.to, rerouteOf = null)
            is NavState.Guiding -> route(s.route.to, rerouteOf = s.route)
            NavState.Idle -> store.resume()?.let { to ->
                _state.value = NavState.Planning(to)
                stops.restore(store.stops)
                log.resumed()
                // the route itself kept: guiding goes on, with or without a network; else the route is asked for again
                routing = scope.launch {
                    val kept = store.route.kept(to)
                    kept?.let { log.routed(it, 0.0) }
                    _state.value = if (kept != null) NavState.Guiding(kept, null) else NavState.Planning(to, waitingForGps = true)
                    if (kept == null && freshFix != null) route(to, rerouteOf = null)           // else the first fix asks
                }
            }
            else -> Unit
        }
    }

    /** Stops everything this navigator runs (a replaced one, in tests), the GPS it may hold for a drive included. */
    fun close() {
        scope.cancel()
        gps(false)
    }

    /** Every GPS fix: moves the car along the route, notices arrival and leaving the route, and starts a route that was waiting. */
    fun onFix(f: GeoFix) {
        if (!f.at.valid) return
        fix = f
        fixAt = f.takenAt(clock())
        parked.check()                                    // the unit slept through the end of the drive: this fix is another day's
        if (parked.armed && hasMoved(f, parkedAt)) { parked.arm(); parkedAt = f.at }    // armed only while a drive is on
        when (val s = _state.value) {
            is NavState.Planning -> if (gpsCame) route(s.to, rerouteOf = null)
            is NavState.Failed -> if (s.why.retries && clock() - routedAt > retryGap) route(s.to, rerouteOf = null)
            // a rough fix (a cell tower's guess) neither moves the car along nor counts it off the route, reaches a stop or arrives
            is NavState.Guiding -> if (!f.rough) follow(s, f)
            is NavState.Arrived -> if (clock() - arrivedAt > ARRIVED_SHOWN_MS) _state.value = NavState.Idle
            NavState.Idle -> Unit
        }
    }

    private fun follow(s: NavState.Guiding, f: GeoFix) {
        heading = f.bearing?.takeIf { f.moving } ?: heading      // standing still, the GPS heading wanders: the last moving one
        val p = RouteProgress.of(s.route, f.at, segment, heading) ?: return
        segment = p.segment
        log.fix(f)
        val against = wrongWay(s.route, p.segment, f)
        val stale = stops.passing(s.route, p, against)    // a stop reached: on to the next one, or the destination
        // near the end of the line but on a parallel road, or across the median facing the other way, is not there yet (night M3)
        val onRoute = p.offM <= RouteProgress.OFF_ROUTE_M && !against
        if (p.arrived && onRoute) {
            routing?.cancel()
            store.save(null)
            arrivedAt = clock()
            log.arrived()?.let { _finished.tryEmit(it) }
            _state.value = NavState.Arrived(s.route.to)
            return
        }
        offCount = if (onRoute) 0 else offCount + 1
        // Back on the route: the old one is right again, so "no signal" no longer matters.
        _state.value = s.copy(progress = p, offline = s.offline && !onRoute)
        if (clock() - savedAt > SAVE_EVERY_MS) { store.save(s.route.to); savedAt = clock() }    // a long drive still resumes
        // with no signal, or a route that is not the stops wanted, the router is asked at the growing gap of the other retries
        val due = clock() - routedAt > gapBefore(s.offline, stale, retryGap, REROUTE_GAP_MS)
        // off the route, or a line through a stop taken off while there was no signal: asked again when due, until one comes
        val wanted = offCount >= OFF_FIXES || stale
        if (wanted && routing?.isActive != true && due) route(s.route.to, rerouteOf = s.route)
    }

    /**
     * Driving along the line but against it (the driver turned back): every fix is on the route, so only the heading tells. Counted
     * like a fix off the route, and the new route starts the way the car now points.
     */

    private fun route(to: Destination, rerouteOf: Route?) {
        routing?.cancel()
        val from = startFrom
        if (from == null) { _state.value = NavState.Planning(to, waitingForGps = true); return }
        // navigateTo's answer goes with this first route (a reroute is no answer); it stays pending while the route waits for the GPS
        val tell = if (rerouteOf == null) onRouted.also { onRouted = null } else null
        routedAt = clock()
        _state.value = if (rerouteOf != null) {
            (_state.value as? NavState.Guiding)?.copy(rerouting = true, offline = false) ?: NavState.Guiding(rerouteOf, null, rerouting = true)
        } else {
            NavState.Planning(to)
        }
        routing = scope.launch {
            val vias = stops.list.value
            val r = withContext(io) { source.route(from.at, vias, to, from.bearing.takeIf { from.moving }) }
            when (r) {
                is Fetched.Ok -> {
                    val first = log.routed(r.value, offNowM)
                    segment = 0
                    offCount = 0
                    offlineTries = 0
                    if (first) started()
                    _state.value = NavState.Guiding(r.value, fix?.let { RouteProgress.of(r.value, it.at) })
                    // Kept once it shows, and only while this request is still the drive's: one that comes back after End or a new
                    // destination (its job cancelled) never gets this far, so the file never outlives the drive.
                    if (isActive) store.route.save(r.value)
                    stops.routed(r.value)
                }
                is Fetched.Failed -> {
                    _state.value = if (rerouteOf != null) {
                        // Keep showing the old route: it is still the best idea of the way there, and the router is asked again later.
                        (_state.value as? NavState.Guiding)?.copy(rerouting = false, offline = true) ?: NavState.Failed(to, r.why)
                    } else {
                        NavState.Failed(to, r.why)
                    }
                    if (r.why.retries) offlineTries++
                    stops.failed()                        // a stop asked for comes off; the old route goes on
                }
            }
            tell?.invoke(r is Fetched.Ok)                 // only once the state says what came of it
        }
    }

    private companion object {
        const val OFF_FIXES = 3                         // three fixes in a row off the route: a real detour, not GPS jitter
        const val REROUTE_GAP_MS = 8_000L
        const val RETRY_MS = 20_000L
        const val ARRIVED_SHOWN_MS = 60_000L
        const val SAVE_EVERY_MS = 5 * 60 * 1000L
        /** Not moving this long with a drive on: it is over (a jam rarely stands still for 40 minutes; a parked car does). */
        const val PARKED_END_MS = 40 * 60_000L
        const val FINISHED_BUFFER = 4
        const val MAX_DOUBLINGS = 4                    // 20 s, 40 s, 80 s, 160 s, then 320 s between tries with no internet
    }
}

/** The wait before the router is asked again: the growing [retry] with no signal or a route that is not the stops, else [normal]. */
private fun gapBefore(offline: Boolean, stale: Boolean, retry: Long, normal: Long) = if (offline || stale) retry else normal

/** "23 Dec", in the unit's own time zone: the day a place was saved, while the network has not named it. */
private val SAVED_DAY = java.time.format.DateTimeFormatter.ofPattern("d MMM", java.util.Locale.ENGLISH).withZone(java.time.ZoneId.systemDefault())

/** How far a fix without a speed must be from where the parked clock last started, to be a car that drives. */
private const val MOVED_M = 200.0

/**
 * The car drives: by its speed, or, as the network's fixes and some units' GPS carry none, by being somewhere else than before. Far
 * enough that a parked car's wandering fixes are not it.
 */
private fun hasMoved(f: GeoFix, parkedAt: LatLon?): Boolean = (f.speedMps ?: 0f) > MapMath.MOVING_MPS ||
    (f.speedMps == null && (parkedAt == null || MapMath.distanceM(parkedAt, f.at) > MOVED_M))

/** Driving against the line: a moving car facing more than [WRONG_WAY_DEG] away from the segment it is on. */
private fun wrongWay(r: Route, seg: Int, f: GeoFix): Boolean {
    val heading = f.bearing ?: return false
    if (!f.moving || r.along[seg + 1] - r.along[seg] < SHORT_SEGMENT_M) return false     // a stub's direction means nothing
    val turn = Math.floorMod((MapMath.bearingDeg(r.points[seg], r.points[seg + 1]) - heading).roundToInt(), FULL_TURN)
    return turn in WRONG_WAY_DEG..FULL_TURN - WRONG_WAY_DEG
}

private const val SHORT_SEGMENT_M = 5.0
private const val WRONG_WAY_DEG = 135                   // facing more than this away from the line: going back along it, not turning
private const val FULL_TURN = 360

/**
 * Finding places by name for the navigation: one search at a time (a newer one replaces one still on its way), and, for a place
 * said in words, a hand-over of the clear answer ([find]'s `clear`).
 */
private class PlaceFinder(
    private val client: OpenRoute, private val scope: CoroutineScope, private val io: CoroutineDispatcher, private val fresh: FreshFix,
) {
    private val _results = MutableStateFlow(PlaceSearch())
    val results: StateFlow<PlaceSearch> = _results
    private var job: Job? = null

    /** The search on its way starts a drive on a clear answer (navigateTo). */
    var drives = false
        private set

    /**
     * Looks [query] up near [near], a fresh fix waited for when that is known to be old ([FreshFix]). A [drive] search (a spoken
     * destination) then hands [done] the place to drive to: the one named exactly so, else the best match; or null when nothing was
     * found or the search failed. Not called for an empty query, nor when a newer search or [clear] overtook this one.
     */
    fun find(query: String, near: () -> LatLon?, drive: Boolean, done: (Destination?) -> Unit) {
        val q = query.trim()
        job?.cancel()
        drives = drive
        if (q.isEmpty()) { _results.value = PlaceSearch(); return }
        _results.value = PlaceSearch(q, busy = true)
        job = scope.launch {
            val around = fresh.near(near)
            val r = withContext(io) { client.search(q, around) }
            _results.value = when (r) {
                is Fetched.Ok -> PlaceSearch(q, results = r.value, failed = if (r.value.isEmpty()) NetFail.NotFound else null)
                is Fetched.Failed -> PlaceSearch(q, failed = r.why)
            }
            if (!drive) return@launch
            // Never before the call that asked has returned: a search that failed at once handed the trip to Google Maps, and then our
            // own map was shown over it.
            yield()
            done((r as? Fetched.Ok)?.value?.let { clearAnswer(q, it) ?: it.firstOrNull() })
        }
    }

    fun clear() { job?.cancel(); _results.value = PlaceSearch() }

    /**
     * The one place meant by [q], when the answer leaves no doubt: a single result, or the first one named exactly as asked. Otherwise
     * a spoken destination goes to the first result, the search's own best match around the car.
     */
    private fun clearAnswer(q: String, found: List<Destination>): Destination? =
        found.singleOrNull() ?: found.firstOrNull()?.takeIf { it.name.equals(q, ignoreCase = true) }
}

/**
 * Where the car stands, for "set this as home": the fixes and the clock they are timed by, the plain name of a place saved there
 * ("Saved here, 23 Dec"), and the GPS woken while it waits for a fresh fix ([hold], let rest again however the wait ends).
 */
internal class HereFix(
    val fixes: StateFlow<GeoFix?>? = null,
    val clock: () -> Long = { 0L },
    val plainName: () -> String = { "Saved here" },
    private val hold: (Boolean) -> Unit = {},
    private val scope: CoroutineScope? = null,
    val precise: () -> Boolean = { true },
) {
    /** Waits under way: the GPS is held while any is. Main thread. */
    private var holding = 0

    /** Why [f] is no place to save, or null when it is fresh, close enough, and the car stands (or crawls). */
    fun whyNot(f: GeoFix?): SaveHere? = when {
        f == null || !f.at.valid -> SaveHere.NoFix
        f.stale(clock()) -> SaveHere.Stale
        (f.accuracyM ?: 0f) > ROUGH_M -> SaveHere.Rough(f.accuracyM ?: 0f)
        (f.speedMps ?: 0f) > PARKED_MPS -> SaveHere.Moving
        else -> null
    }

    /**
     * Wakes the GPS and waits up to [WAIT_MS] for a fresh, close enough fix: [answer] gets where it is, or why there is none (still
     * rough at the end, else no fix). Cancelled, it answers nothing. The GPS rests again either way.
     */
    fun find(answer: (LatLon?, SaveHere) -> Unit): SaveWait {
        val flow = fixes ?: return SaveWait.DONE.also { answer(null, SaveHere.NotHere) }
        val s = scope ?: return SaveWait.DONE.also { answer(null, SaveHere.NotHere) }
        if (holding++ == 0) hold(true)                     // waits overlap (the banner and Meg): the GPS goes on with the first
        var last: GeoFix? = null
        val job = s.launch {
            // a fresh fix of a moving car ends the wait at once: waiting would not park it
            val good = withTimeoutOrNull(WAIT_MS) { flow.first { f -> last = f ?: last; whyNot(f).let { it == null || it == SaveHere.Moving } } }
            val best = good ?: last
            val why = whyNot(best)
            if (why == null) answer(best?.at, SaveHere.NoFix)
            else answer(null, why.takeIf { it is SaveHere.Rough || it == SaveHere.Moving } ?: SaveHere.NoFix)
        }
        job.invokeOnCompletion { if (--holding == 0) hold(false) }       // and rests with the last (monkey finding 31)
        return object : SaveWait {
            override val waiting = true
            override fun cancel() = job.cancel()
        }
    }

    companion object {
        /** A fix rougher than this saves the neighbour's house: the driver is told to wait for a better one. */
        const val ROUGH_M = 50f
        /** A recent destination this close is the place being saved, and lends it its name. */
        const val SAME_PLACE_M = 50.0
        /** About 10 km/h: faster than this the car is driving, not parked where Home or Work is. */
        const val PARKED_MPS = 2.8f
        /** How long a resting GPS gets to find where the car is. */
        const val WAIT_MS = 10_000L
    }
}

/** Home and Work, saved in the map's preferences ([NavStore]); a place off the earth is not saved. */
internal class SavedBook(private val store: NavStore, private val here: HereFix = HereFix()) : PlaceBook {
    private val _saved = MutableStateFlow(store.saved())
    override val saved: StateFlow<SavedPlaces> = _saved

    override fun saveHere(kind: SavedKind, replace: Boolean, done: (SaveHere) -> Unit): SaveWait {
        _saved.value[kind]?.takeIf { !replace }?.let { done(SaveHere.Taken(it)); return SaveWait.DONE }
        // answered at once, the GPS not woken: only approximate location allowed (waiting never helps), or the car is driving
        val now = here.fixes?.value
        val not = if (!here.precise()) SaveHere.Imprecise else here.whyNot(now)
        val known = if (now != null && not == null) keep(kind, now.at) else not?.takeIf { it == SaveHere.Imprecise || it == SaveHere.Moving }
        if (known != null) { done(known); return SaveWait.DONE }
        return here.find { at, why -> done(at?.let { keep(kind, it) } ?: why) }      // with no GPS at all it answers NotHere itself
    }

    /** Saves [at] as [kind], named after a recent destination within [HereFix.SAME_PLACE_M] if there is one: nothing is looked up. */
    private fun keep(kind: SavedKind, at: LatLon): SaveHere {
        val known = store.recents().firstOrNull { MapMath.distanceM(it.at, at) <= HereFix.SAME_PLACE_M }
        val place = Destination(known?.name ?: here.plainName(), known?.detail.orEmpty(), at)
        save(kind, place)
        return SaveHere.Saved(place)
    }

    init { store.watch(saved = true) { _saved.value = store.saved() } }      // Home or Work brought in from a copy shows at once

    override fun save(kind: SavedKind, place: Destination?) {
        if (place != null && !place.at.valid) return
        _saved.value = store.save(kind, place, _saved.value)
    }
}

/**
 * What the navigation keeps on disk: the destination of the drive under way (so a restart carries on), the last few places driven
 * to, and the saved Home and Work. One line per place; anything unreadable is dropped rather than trusted.
 */
internal class NavStore(private val prefs: SharedPreferences?, val route: RouteFile = RouteFile(null), private val wall: () -> Long) {
    private val watching = mutableListOf<SharedPreferences.OnSharedPreferenceChangeListener>()   // held here: prefs hold them weakly

    /** [reread] whenever someone else (a copy brought in, Settings > About) writes the saved places ([saved]) or the recents. */
    fun watch(saved: Boolean, reread: () -> Unit) {
        val keys = if (saved) setOf(KEY_HOME, KEY_WORK) else setOf(KEY_RECENTS)
        val l = SharedPreferences.OnSharedPreferenceChangeListener { _, key -> if (key in keys) reread() }
        watching += l
        prefs?.registerOnSharedPreferenceChangeListener(l)
    }

    /** The destination of a drive cut short by a restart, if it is recent enough to still be wanted. */
    fun resume(): Destination? {
        val p = prefs ?: return null
        val to = decode(read { p.getString(KEY_TO, null) })
        val age = wall() - (read { p.getLong(KEY_TO_AT, 0L) } ?: 0L)
        if (to != null && age in 0..RESUME_MS) return to
        if (age < 0) return null                     // the unit's clock is not set yet after the power cut: how old it is cannot be told, so it is kept
        save(null)
        return null
    }

    fun save(to: Destination?) {
        val e = prefs?.edit() ?: return
        if (to == null) route.save(null)                // the drive is over: its route goes with it
        if (to == null) e.remove(KEY_TO).remove(KEY_TO_AT).remove(KEY_STOPS) else e.putString(KEY_TO, encode(to)).putLong(KEY_TO_AT, wall())
        e.apply()
    }

    /** The stops left of the drive under way, kept with it; a damaged line is dropped. */
    var stops: List<Destination>
        get() = read { prefs?.getString(KEY_STOPS, null) }.orEmpty().lines().mapNotNull { decode(it) }
        set(v) {
            prefs?.edit()?.apply { if (v.isEmpty()) remove(KEY_STOPS) else putString(KEY_STOPS, v.joinToString("\n") { encode(it) }) }?.apply()
        }

    /** Home and Work as saved; a damaged line is dropped (that place reads as not saved). */
    fun saved(): SavedPlaces = SavedPlaces(
        decode(read { prefs?.getString(KEY_HOME, null) }), decode(read { prefs?.getString(KEY_WORK, null) }),
    )

    /** [place] saved as [kind] (null: removed) over [now]; the new set. */
    fun save(kind: SavedKind, place: Destination?, now: SavedPlaces): SavedPlaces {
        val key = if (kind == SavedKind.Home) KEY_HOME else KEY_WORK
        prefs?.edit()?.apply { if (place == null) remove(key) else putString(key, encode(place)) }?.apply()
        return now.with(kind, place)
    }

    fun recents(): List<Destination> = read { prefs?.getString(KEY_RECENTS, null) }.orEmpty().lines().mapNotNull { decode(it) }.take(RECENTS)

    /** [place] first, then the others without it, at most [RECENTS]; saved. */
    fun remember(place: Destination, now: List<Destination>): List<Destination> {
        val list = (listOf(place) + now.filterNot { same(it, place) }).take(RECENTS)
        prefs?.edit()?.putString(KEY_RECENTS, list.joinToString("\n") { encode(it) })?.apply()
        return list
    }

    /** A saved value, or null when the key holds another type (left by an older build): that must not stop the app starting. */
    private fun <T> read(get: () -> T?): T? = try { get() } catch (_: ClassCastException) { null }

    private fun same(a: Destination, b: Destination) = a.name == b.name && MapMath.distanceM(a.at, b.at) < SAME_PLACE_M

    private companion object {
        const val KEY_TO = "nav.to"
        const val KEY_TO_AT = "nav.to.at"
        const val KEY_RECENTS = "nav.recents"
        const val KEY_STOPS = "nav.stops"
        const val KEY_HOME = "nav.saved.home"
        const val KEY_WORK = "nav.saved.work"
        const val RECENTS = 5
        const val SAME_PLACE_M = 100.0
        const val RESUME_MS = 2 * 60 * 60 * 1000L       // a drive is picked up again within two hours of the last change
        const val FIELDS = 4
        const val LAT = 2
        const val LON = 3

        /** Tabs and newlines in a name are flattened so they can never break the format. */
        fun encode(p: Destination) = listOf(p.name, p.detail, p.at.lat.toString(), p.at.lon.toString())
            .joinToString("\t") { it.replace('\t', ' ').replace('\n', ' ') }

        fun decode(s: String?): Destination? {
            val f = s?.split('\t')?.takeIf { it.size == FIELDS } ?: return null
            val at = LatLon(f[LAT].toDoubleOrNull() ?: Double.NaN, f[LON].toDoubleOrNull() ?: Double.NaN)
            return if (at.valid && f[0].isNotBlank()) Destination(f[0], f[1], at) else null
        }
    }
}
