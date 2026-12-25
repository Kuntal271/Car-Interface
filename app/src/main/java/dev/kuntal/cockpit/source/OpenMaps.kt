package dev.kuntal.cockpit.source

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import dev.kuntal.cockpit.SettingsStore
import dev.kuntal.cockpit.data.ArrivalTime
import dev.kuntal.cockpit.data.DriveTimeBook
import dev.kuntal.cockpit.data.DriveTimes
import dev.kuntal.cockpit.data.NavGuide
import dev.kuntal.cockpit.data.NavPrompts
import dev.kuntal.cockpit.data.NavState
import dev.kuntal.cockpit.data.Navigator
import dev.kuntal.cockpit.data.RouteProgress
import dev.kuntal.cockpit.data.RouteWords
import dev.kuntal.cockpit.data.RouteRunning
import dev.kuntal.cockpit.data.SavedWords
import dev.kuntal.cockpit.data.SpeedUnit
import dev.kuntal.cockpit.voice.android.MegNavigator
import dev.kuntal.cockpit.voice.core.MapMiss
import dev.kuntal.cockpit.voice.core.Planner
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.time.ZoneId

/**
 * The split screen's map, GPS and navigation, one of each for the whole process: a drive under way survives the activity being
 * recreated (a locale or font change), and the GPS listener and the navigation's coroutines are never left running twice.
 */
class OpenMaps private constructor(private val app: Context, speaker: NavSpeaker) {
    private val prefs = app.getSharedPreferences("opennav", Context.MODE_PRIVATE)
    val gps = LocationFeed.of(app)
    /** Google Maps' route ([NavWatch.route]) when the driver asked for our trip, 0 with none; null: no trip asked for in this process. */
    private var over: Int? = null
    val nav = OpenNav(OpenRoute(), prefs, gps.fix, gps = { on ->
        if (on) gps.hold(NAV) else gps.release(NAV)
    }, lastKnown = gps::lastKnown, routeFile = java.io.File(app.filesDir, "nav-route.json"),
        hereGps = { on -> if (on) gps.hold(HERE) else gps.release(HERE) },
        searchGps = { on -> if (on) gps.hold(SEARCH) else gps.release(SEARCH) },
        fileIo = RouteFile.WRITER,
        asked = { over = NavWatch.route.value },
        started = ::endGoogles,
        networkBack = NetworkBack.of(app),
        precise = { app.checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED })
    val surface = MapLibreSurface(app).also { it.warm() }

    // Spoken turn-by-turn for our own navigation (Google Maps speaks for itself). It talks over Meg if both speak at once: both duck
    // the music, and a turn instruction is too time-bound to wait for her to finish.
    private val voice = NavVoice(
        prefs, speaker,
        speedMps = { gps.fix.value?.speedMps?.toDouble() },
        miles = { SettingsStore.get(app).flow.value.speedUnit == SpeedUnit.MPH },
        directions = { SettingsStore.get(app).flow.value.directions },
    )
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + CoroutineExceptionHandler { _, _ -> })

    /** The driver's mute for the turn-by-turn voice (kept across restarts). */
    val voiceMuted: StateFlow<Boolean> = voice.muted
    /** The directions cannot be spoken now: no speech engine, or one that does not answer. */
    val voiceFailed: StateFlow<Boolean> = voice.failed

    init {
        // Arrival times from the driver's own drives (DriveTimes), kept on the unit: before the first route, whatever screen asked for it
        DriveTimeBook.useFile(File(app.filesDir, "drive-times.tsv"))
        nav.arrival = ArrivalTime { s, nowMs -> DriveTimes.shown(s, nowMs, ZoneId.systemDefault(), DriveTimeBook.log.all(), nav.startedMs).seconds }
        scope.launch { nav.finished.collect(DriveTimeBook::finished) }
        scope.launch { nav.state.collect { voice.arrival = nav.arrival; voice.on(it) } }
        // Google Maps' route begun while ours still waits for its own (no signal, no GPS) is the driver's newer choice: ours gives up,
        // or it would come minutes later, by itself, into the middle of that drive.
        scope.launch {
            NavWatch.route.collect { r ->
                val pending = nav.state.value.let { it is NavState.Planning || it is NavState.Failed }
                val newer = r != 0 && over.let { it != null && it != r }
                if (pending && newer) nav.stop()
            }
        }
        // for the process hold: a route keeps its GPS behind another app (night C25)
        // (only the engine in use: one left from an earlier Application is not this process's route)
        scope.launch { nav.state.collect { if (one === this@OpenMaps) RouteRunning.on.value = it is NavState.Guiding || it is NavState.Planning } }
        // a stop reached: she says so, and the drive goes on (item 14)
        scope.launch {
            nav.stops.note.collect { n ->
                if (n is dev.kuntal.cockpit.data.StopNote.Reached) {
                    voice.tell(if (voice.hinglish) dev.kuntal.cockpit.data.NavHinglish.reached(n) else NavPrompts.reached(n))
                }
            }
        }
    }

    fun toggleVoice() = voice.toggle()

    /**
     * Takes up the drive a restart cut short, when no drive is on and nothing did yet (the map built before the unit's clock was set, and
     * how old a drive is, is told by the clock). True when a drive is on now.
     */
    fun carryOn(): Boolean {
        if (nav.state.value == NavState.Idle) nav.retry()
        return nav.state.value != NavState.Idle
    }

    /**
     * A new trip has its route here, by voice or touch: the one Google Maps was guiding when it was asked for ends, or both would show
     * and speak at once. Google's own newer route is left alone.
     */
    private fun endGoogles() {
        val r = NavWatch.route.value
        if (r != 0 && r == over && !NavWatch.endRoute(marked = true)) voice.googleToo = true
    }

    private fun close() {
        scope.cancel()
        RouteRunning.on.value = false
        nav.close()
        voice.shutdown()
    }

    companion object {
        private const val NAV = "nav"
        /** "Set this as home" waiting for a fix: its own hold, so letting it go never stops a drive's GPS. */
        private const val HERE = "save-here"
        private const val SEARCH = "search"
        const val SCREEN = "map"
        private const val LIBRARY_AFTER_MS = 15_000L
        @Volatile private var one: OpenMaps? = null

        /**
         * The one for this process. A different Application (a new Robolectric test) gets a fresh one and the old one is closed, so
         * no navigation or GPS state leaks from one to the next.
         */
        fun of(ctx: Context): OpenMaps = of(ctx) { TtsNavSpeaker(it) }

        /**
         * The map's library, read into the process some time after start, off the main thread (it stopped the screen and Meg at the
         * first visit to the map). After Meg's own models, not beside them; the map itself is still only built on its first use.
         */
        suspend fun preload(ctx: Context) {
            delay(LIBRARY_AFTER_MS)
            MapLibreSurface.preload(ctx.applicationContext)
        }

        /**
         * The drive a restart cut short, without starting the map engine to find out; null with a drive on already, whose kept
         * destination is then its own (and, begun before the clock was set, would read as decades old and be dropped). Reads the disk:
         * not on the main thread.
         */
        fun unfinished(ctx: Context): dev.kuntal.cockpit.data.Destination? {
            if (running(ctx).let { it != null && it.nav.state.value != NavState.Idle }) return null
            return NavStore(ctx.applicationContext.getSharedPreferences("opennav", Context.MODE_PRIVATE), wall = System::currentTimeMillis).resume()
        }

        /** The same, speaking through [speaker] instead of the phone's TextToSpeech (tests). */
        internal fun of(ctx: Context, speaker: (Context) -> NavSpeaker): OpenMaps = synchronized(this) {
            val app = ctx.applicationContext
            one?.takeIf { it.app === app } ?: OpenMaps(app, speaker(app)).also { one?.close(); one = it; built.value++ }
        }

        /** Counts the ones built: Home watches it to read a route from a map built after Home showed ([running]). */
        val built = kotlinx.coroutines.flow.MutableStateFlow(0)

        /** The one already built for [ctx]'s app, or null: Home shows a running route without starting the map engine. */
        fun running(ctx: Context): OpenMaps? = one?.takeIf { it.app === ctx.applicationContext }

        /** Android's location switch, for when the owner turned location off for the whole unit. */
        fun locationSettings(ctx: Context) =
            dev.kuntal.cockpit.voice.android.AppStarts.start(ctx, Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))      // full screen

        /** This app's own page in Settings: the only way back after location was denied for good. */
        fun appSettings(ctx: Context) = dev.kuntal.cockpit.voice.android.AppStarts.start(
            ctx, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null)),
        )
    }
}

/**
 * Meg's way into the open map: "navigate to Toit" routes here instead of to Google Maps, "find a petrol pump" opens the pick list,
 * "stop navigation" ends the drive. [maps] is only built on Meg's first route or search (not at app start); [show] runs once it is
 * asked. A place the map cannot find goes to [lost]; stops along the way are not supported yet: false, and Meg hands that trip to
 * Google Maps.
 */
class OpenMapsNavigator(
    // The map's navigation, built on first use. A function rather than the OpenMaps itself so the whole voice chain can be tested
    // over a navigation with recorded answers (OpenMaps holds the GPS and the map view, which the JVM cannot build).
    nav: () -> Navigator,
    /** The map found no such place, or could not look it up (no internet): the trip goes to Google Maps instead. */
    private val lost: (String) -> Unit = {},
    /**
     * A route is ready while Cockpit is kept behind another app (Android refused to bring it to the front): shows the driver a way to
     * it (a notification, [RouteNotice]). True when shown.
     */
    private val notice: (String) -> Boolean = { false },
    /** Takes that notice down (the route ended, or Cockpit came to the front). */
    private val clearNotice: () -> Unit = {},
    private val show: () -> Unit,
) : MegNavigator {
    constructor(
        maps: Lazy<OpenMaps>,
        lost: (String) -> Unit = {},
        notice: (String) -> Boolean = { false },
        clearNotice: () -> Unit = {},
        show: () -> Unit,
    ) : this({ maps.value.nav }, lost, notice, clearNotice, show) { built = { maps.isInitialized() } }

    private val nav = lazy(nav)
    /** Whether the map is already built (a drive picked by touch, or one carried over a restart): Meg then reads its trip too. */
    private var built: () -> Boolean = { false }
    /** The map's navigation if it is running already; never built just to answer Meg. */
    private val running: Navigator? get() = if (nav.isInitialized() || built()) nav.value else null

    override fun navigate(destination: String, stops: List<String>, answer: (Boolean) -> Unit): Boolean {
        if (destination.isBlank()) return false
        if (stops.isNotEmpty()) return withStops(destination, stops, answer)
        val n = nav.value
        val before = n.state.value
        // "take me home" with no Home saved here: nothing is searched, and she says where to save it ([miss])
        missed = SavedWords.of(destination)?.takeIf { n.saved.value[it] == null }?.let { destination to MapMiss.NotSaved }
        // Meg's answer is the route's, not the place's: "Starting navigation" only once there is a route to drive. A place found but
        // with no route (the router down, or no internet by then) goes to Google Maps like a place not found, and the map stops
        // trying on its own, so the two never guide at once.
        val asked = ++asks
        n.navigateTo(destination, routed = { ok ->
            if (asked != asks) return@navigateTo                    // abandoned, or a newer trip: this answer reaches nobody
            // the place was found (its route failed, a new Failed state) rather than not found at all: Meg says so ([miss])
            val noRoute = !ok && n.state.value.let { it is NavState.Failed && it !== before }
            if (noRoute) missed = destination to MapMiss.NoRoute
            if (!ok && n.state.value is NavState.Failed) n.stop()
            answer(ok)
            if (!ok) lost(destination)
        })
        show()
        return true
    }

    /**
     * A trip with stops (item 14). On a drive already guided, the newest stop is added to it: the route stays whatever comes of it, so
     * the answer is true and [stopNote] says what happened. A new trip goes to the destination first, then through each stop in turn;
     * Google Maps takes it only when our map has no route at all.
     */
    private fun withStops(destination: String, stops: List<String>, answer: (Boolean) -> Unit): Boolean {
        val n = nav.value
        val book = n.stops ?: return false
        // the stops one after the other, each answered before the next is asked for; then the answer
        fun addEach(i: Int, done: () -> Unit) {
            if (i >= stops.size) return done()
            book.add(stops[i]) { note -> stopNote = note; addEach(i + 1, done) }
        }
        if (n.state.value is NavState.Guiding) {
            book.add(stops.last()) { note -> stopNote = note; answer(true) }
            show()
            return true
        }
        return navigate(destination, emptyList()) { ok ->
            if (ok) addEach(0) { answer(true) } else answer(false)
        }
    }


    /** "Set this as home" by voice: the map's own navigation saves where the car stands (built for it if need be: the GPS is its). */
    override fun saveHere(
        kind: dev.kuntal.cockpit.data.SavedKind, replace: Boolean, done: (dev.kuntal.cockpit.data.SaveHere) -> Unit,
    ): dev.kuntal.cockpit.data.SaveWait = nav.value.saveHere(kind, replace, done)

    /** What is saved as [kind], for Meg to ask before replacing it; null while the map is not built (nothing is built to answer). */
    override fun saved(kind: dev.kuntal.cockpit.data.SavedKind): dev.kuntal.cockpit.data.Destination? = running?.saved?.value?.get(kind)

    /** Takes the next stop ([next]) or the last one on the road off the route, which then goes on through the rest; false when none. */
    override fun removeStop(next: Boolean, at: Int?): Boolean {
        val book = nav.value.stops ?: return false       // the map's own navigation: after a restart it holds the stops kept
        val n = book.list.value.size
        val i = at ?: if (next) 0 else n - 1             // Meg's "remove the coffee stop" names its place
        if (i !in 0 until n) return false
        book.remove(i)
        return true
    }

    /** What came of the last stop asked for: added with its minutes, reached, or why not (Meg's reply). */
    override var stopNote: dev.kuntal.cockpit.data.StopNote? = null
        private set

    /**
     * Why the last route to [destination] was not taken, when it is more than found or not: the place found but no route, or a saved
     * place ("home") not saved here.
     */
    override fun miss(destination: String): MapMiss? = missed?.takeIf { it.first.equals(destination, ignoreCase = true) }?.second
    private var missed: Pair<String, MapMiss>? = null

    /** The notice names the place the route goes to ("Kempegowda International Airport"), not only the words said. */
    override fun ready(destination: String): Boolean =
        notice((nav.value.state.value as? NavState.Guiding)?.route?.to?.name ?: Planner.titleCase(destination))

    override fun search(query: String): Boolean {
        if (query.isBlank()) return false
        // Meg's "find X nearby" comes without its "nearby" (the grammar takes it off): her searches are near the car, closest first,
        // never across the world (night review M6). A kind of place is so already.
        nav.value.find(if (dev.kuntal.cockpit.data.PlaceQuery.of(query).nearest) query else "nearest $query")
        show()
        return true
    }

    override fun stop() { clearNotice(); if (nav.isInitialized()) nav.value.stop() }

    /** Counts the trips asked for: an answer for an older one, or one abandoned, is dropped. */
    private var asks = 0

    override fun abandon() {
        asks++
        if (!nav.isInitialized()) return
        val n = nav.value
        // the look-up (and a route still being worked out for it) stops; a drive already under way is left alone
        if (n.state.value is NavState.Guiding) n.clearSearch() else n.stop()
    }

    // only once Meg has used the map: an idle map built for the screen must not end a trip she started in Google Maps
    override val active: Boolean? get() = if (nav.isInitialized()) nav.value.state.value != NavState.Idle else null

    /** The route it is guiding, as Meg is told it: the next turn and the time and distance left ("12 min · 4.5 km"). */
    override val guide: NavGuide? get() = running?.let { guideOf(it.state.value, it.arrival) }

    /** The trip being guided, by touch or by Meg, also after a restart: its destination and the stops still ahead (Meg's finding 48). */
    override val trip: dev.kuntal.cockpit.voice.core.NavSession? get() {
        val n = running ?: return null
        val to = (n.state.value as? NavState.Guiding)?.route?.to?.name ?: return null
        return dev.kuntal.cockpit.voice.core.NavSession(to, to, n.stops?.list?.value?.map { it.name }.orEmpty())
    }
}

/** A guided route as a [NavGuide] (the same shape as Google Maps' notification), or null when nothing is being guided. */
internal fun guideOf(state: NavState, arrival: ArrivalTime = ArrivalTime.ROUTER, nowMs: Long = System.currentTimeMillis()): NavGuide? {
    val g = state as? NavState.Guiding ?: return null
    val p = g.progress
    val step = p?.next ?: g.route.steps.firstOrNull()
    // off the route the old turn no longer holds, for minutes when there is no signal: it is told as Google Maps tells it
    val lost = g.rerouting || p != null && p.offM > RouteProgress.OFF_ROUTE_M
    val instruction = if (lost) "Rerouting" else step?.instruction?.takeIf { it.isNotBlank() } ?: "Head to ${g.route.to.name}"
    val leftM = p?.leftM ?: g.route.lengthM
    val leftS = arrival.shown(p?.leftS ?: g.route.durationS, nowMs)
    return NavGuide(
        instruction = instruction,
        distance = p?.takeIf { !lost }?.let { RouteWords.distance(it.toNextM) },
        eta = listOf(RouteWords.duration(leftS), RouteWords.distance(leftM)).filter { it.isNotBlank() }.joinToString(" · ").ifEmpty { null },
    )
}
