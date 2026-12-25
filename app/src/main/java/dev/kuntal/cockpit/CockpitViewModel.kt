package dev.kuntal.cockpit

import android.app.Application
import android.content.Context
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.kuntal.cockpit.data.CanboxState
import dev.kuntal.cockpit.data.CockpitData
import dev.kuntal.cockpit.data.FileFuelLog
import dev.kuntal.cockpit.data.FileParkedStore
import dev.kuntal.cockpit.data.Parking
import dev.kuntal.cockpit.data.FileServiceLog
import dev.kuntal.cockpit.data.FileTripStore
import dev.kuntal.cockpit.data.GpsSpeed
import dev.kuntal.cockpit.data.HubHold
import dev.kuntal.cockpit.data.HubHolds
import dev.kuntal.cockpit.data.Link
import dev.kuntal.cockpit.data.MemoryTripStore
import dev.kuntal.cockpit.data.MockMediaSource
import dev.kuntal.cockpit.data.MusicLibrary
import dev.kuntal.cockpit.data.Radar
import dev.kuntal.cockpit.data.SessionRecorder
import dev.kuntal.cockpit.data.StopFix
import dev.kuntal.cockpit.data.DrivingFix
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.data.TripCheckpointStore
import dev.kuntal.cockpit.data.TripRecorder
import dev.kuntal.cockpit.data.VehicleHub
import dev.kuntal.cockpit.data.SourceKind
import dev.kuntal.cockpit.data.VehicleUiState
import dev.kuntal.cockpit.data.throttleLatest
import dev.kuntal.cockpit.perf.Perf
import dev.kuntal.cockpit.sound.EngineSoundPlayer
import dev.kuntal.cockpit.source.LocationFeed
import dev.kuntal.cockpit.source.MediaLibraryBrowser
import dev.kuntal.cockpit.source.Sources
import dev.kuntal.cockpit.source.VehicleService
import dev.kuntal.cockpit.ui.SnapshotFixtures
import dev.kuntal.cockpit.ui.screens.ThemeChoices
import dev.kuntal.cockpit.voice.android.Meg
import dev.kuntal.cockpit.voice.android.TaskLauncher
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.concurrent.Executors

/**
 * What must outlive any screen, one per process (ARCH-01): the car's live state ([VehicleHub]) and the record files. Each file has
 * exactly one store with one in-memory copy and one writer thread; a second ViewModel (the activity rebuilt after being destroyed in
 * the background) used to open a second set over the same files, each with its own copy that the other's writes never reached.
 * In snapshot mode none of this is used (the ViewModel takes the design fixtures instead).
 */
class CockpitCore private constructor(val app: Application, io: CoroutineDispatcher = Dispatchers.IO) {
    val settings = SettingsStore.get(app)
    // The shared vehicle state stays on the main thread as before (per sample it is a few additions); the recording runs on IO.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val writer = Executors.newSingleThreadExecutor { r -> Thread(r, "trips-io").apply { isDaemon = true } }
    val trips = FileTripStore(File(app.filesDir, "trips.tsv"), writer = writer)
    val fuel = FileFuelLog(File(app.filesDir, "fuel.tsv"), writer = writer)
    val service = FileServiceLog(File(app.filesDir, "service.tsv"), writer = writer)
    val media = dev.kuntal.cockpit.source.SessionMediaSource(app)
    private val reading = MutableStateFlow(true)
    private val parked = FileParkedStore(File(app.filesDir, Parking.FILE))
    private val stopFix = StopFix()
    private val drivingFix = DrivingFix()
    private val tripFixes = dev.kuntal.cockpit.data.TripFixes()
    // Home and Work as the map saved them (team maps' store), read when a trip is saved
    private val savedPlaces = {
        dev.kuntal.cockpit.source.NavStore(app.getSharedPreferences("opennav", Context.MODE_PRIVATE), wall = System::currentTimeMillis).saved()
    }
    // a tunnel is no reason to split a drive the GPS records
    // ... and a walk with the phone is no drive (night C14, S16)
    private val recorder = if (settings.flow.value.carData) TripRecorder(bootNow = SystemClock::elapsedRealtime)
        else TripRecorder(awayMs = GpsSpeed.LOST_MS, minTopKmh = DrivingFix.DRIVE_KMH, bootNow = SystemClock::elapsedRealtime)
    val hub = VehicleHub(
        scope, settings.flow, { s, a -> Sources.states(s, a, LocationFeed.of(app)) }, trips, io,
        recorder = recorder,
        session = SessionRecorder(File(app.filesDir, SessionRecorder.DIR)),
        sessionName = { SessionRecorder.nameFor(System.currentTimeMillis()) },
        // the trip in progress and Trip A, through a kill (ADR-0008 part 4)
        checkpoints = TripCheckpointStore(File(app.filesDir, "trip-open.txt"), onBad = { android.util.Log.w("Cockpit", it) }),
        wallNow = System::currentTimeMillis,
        reading = reading,
        // where the car was left: the position when a finished trip is saved, from a fix no older than two minutes (item 10)
        // or, when no app held the GPS by then, the fix asked for when the car stopped ([StopFix])
        onTripSaved = { t ->
            val fix = Parking.spot(drivingFix.take(), LocationFeed.of(app).fresh(Parking.MAX_FIX_AGE_MS), stopFix.spot())
            Parking.saved(parked, fix, t, System.currentTimeMillis())
        },
        // "Home to Work": the saved places at its ends, from fixes near them (data/TripPlaces.kt); never a guess
        // the look on screen, by sunset or the day's own too: not only the one chosen by hand
        look = {
            val at = java.time.ZonedDateTime.now()
            settings.flow.value.let { ThemeChoices.now(it, ThemeChoices.dark(it, at), at.toLocalDate()).id.id }
        },
        nameTrip = { t ->
            val (start, end) = tripFixes.take(ahead = recorder.aheadMs)
            dev.kuntal.cockpit.data.TripPlaces.name(t, start, end, savedPlaces())
        },
    )

    // The data for the current "Demo data" value, built once per change and shared by the screens and the car watch (a second
    // CockpitData meant a second demo player and Canbox for nothing). Main thread.
    private var current: CockpitData? = null
    fun dataFor(demo: Boolean, madeUpCar: Boolean = demo): CockpitData = current?.takeIf { it.demo == demo && it.madeUpCar == madeUpCar }
        ?: CockpitData(demo, trips, realMedia = media, realFuel = fuel, realService = service, madeUpCar = madeUpCar).also { current = it }

    /** The data for [s]: its "Demo data", and whether the car itself is made up (night C2: not with an adapter). */
    fun dataFor(s: Settings): CockpitData = dataFor(s.demoData, s.madeUpCar)

    /** The odometer as the Canbox last read it (the screens' Canbox feed), for the start-up service reminder. */
    @Volatile var odoKm: Int? = null

    // Car alerts and usual trips, decided here and not in a screen (ADR-0008 part 3): they go on behind other apps.
    private val watch = CarWatch(app, object : CarFeed {
        override val state get() = hub.states.replayCache.lastOrNull()
        override val settings get() = this@CockpitCore.settings.flow.value
        override val data get() = dataFor(settings)
        override val datas = this@CockpitCore.settings.flow.map { it.demoData to it.madeUpCar }.distinctUntilChanged().map { (d, m) -> dataFor(d, m) }
        override val odoKm get() = this@CockpitCore.odoKm
        override val resumedDriveMs get() = hub.resumedDriveMs
        override val resumedBreakSaidMs get() = hub.resumedBreakSaidMs
        override fun breakSaid(ms: Long) { hub.breakSaidMs = ms }
        override val navSpeaking get() = dev.kuntal.cockpit.source.CockpitAudio.of(app).playing == dev.kuntal.cockpit.data.Voice.Nav
        override val turnNear get() = dev.kuntal.cockpit.source.TurnNear.now(app)       // our map's turn or Google Maps', muted or not
        override val speedKmh get() = TurnWatch.speedKmh(app)
    }, MegOrNotice(app, Meg::current))

    init { scope.launch(io) { trips.all() } }      // parse the history once, off the UI thread

    // the drives kept for arrival times, read on their own thread: Settings > Maps lists and forgets them with the map never opened
    init { dev.kuntal.cockpit.data.DriveTimeBook.useFile(File(app.filesDir, "drive-times.tsv")) }

    init { dev.kuntal.cockpit.source.OfflineMaps.install(app) }      // kept map areas can be listed before the map is shown

    private val locating = kotlinx.coroutines.flow.MutableStateFlow(false)

    /** Cockpit came to the front, or left it: with the GPS as the source (Cockpit Lite) drives are recorded from there on. */
    fun front(on: Boolean) {
        val before = gpsHold.takeIf { on && !inFront }                         // a hold that starts now is taken on screen anyway
        inFront = on
        locating.value = on && LocationFeed.of(app).allowed
        // A hold taken from the background (Android restarted the process, or took a route up again, behind another app) gets no position
        // once Cockpit leaves the screen again: taken anew now that it is on screen, the rest of the drive is recorded and guided.
        if (before != null) VehicleService.hold(app, before.first, route = before.second)
    }
    @Volatile private var inFront = false

    /** The hold now, and whether our own map guides a route, when it is held for the position; else null. */
    private var gpsHold: Pair<HubHold, Boolean>? = null

    // A route under way when Android stopped Cockpit behind another app goes on when it brings the service, and so this core, back
    init { scope.launch { carryOnRoute(app, io) { inFront } } }

    // The process is held for the car while a real adapter is selected or a trip is open; never for the simulator.
    private val holding = scope.launch {
        // our own map's route is held too, with the location type, so its guidance keeps the GPS behind another app (night C25)
        val routed = dev.kuntal.cockpit.data.RouteRunning.on
        // the open trip of the last process first: without it nothing seemed to need the hold, and the service Android had just
        // restarted was stopped and started again from the background
        hub.restored.await()
        combine(HubHolds.of(settings.flow, hub.states, hub.tripOpen, inFront = locating, routed = routed), routed) { h, r -> h to r }
            .distinctUntilChanged().collect { (h, r) ->
                gpsHold = (h to r).takeIf { r || h == HubHold.Gps || h == HubHold.Guiding }
                reading.value = HubHolds.reads(settings.flow.value.source, h)
                if (h == HubHold.None) VehicleService.release(app) else VehicleService.hold(app, h, route = r)
            }
    }
    private val watching = watch.start(scope)

    /** The car is in reverse, as the Canbox last read it: no hello then ("One good start"). */
    @Volatile var reversing = false
    // "One good start": Meg's one hello on the day's first drive, as a caption (GoodStartWatch)
    init {
        GoodStartWatch.of(app, { hub.states.replayCache.lastOrNull() }, { settings.flow.value }, { dataFor(settings.flow.value) }, { odoKm }, { reversing })
            .start(scope)
        // "Music carries on": the last drive's music plays again at the start, when the switch is on (CarryOnWatch)
        CarryOnWatch.of(app, { hub.states.replayCache.lastOrNull() }, { settings.flow.value }, { dataFor(settings.flow.value) }, { reversing })
            .start(scope)
    }

    // Each fix that comes while the car drives (the map open, or Lite's GPS): the last one is where it was left (qa-drive 25, 26)
    private val driving = scope.launch {
        LocationFeed.of(app).fix.collect { f ->
            drivingFix.note(hub.states.replayCache.lastOrNull()?.sample?.speedKmh, f?.at)
            f?.let { tripFixes.fix(dev.kuntal.cockpit.data.TimedFix(it.at, SystemClock.elapsedRealtime()), hub.tripOpen.value) }
        }
    }

    /**
     * The car's states for the core's own followers below: only while the hub reads the source by itself. Following the simulator, or
     * a GPS that nothing holds, would keep it running for as long as the process lives.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val read = combine(settings.flow.map { it.source }, reading) { source, on -> on && source != SourceKind.Simulator }
        .distinctUntilChanged()
        .flatMapLatest { on -> if (on) hub.states else flowOf(VehicleUiState(link = dev.kuntal.cockpit.data.Link.Simulated)) }

    // How far the car drove since the driving fix, from its own speed: a fix from the start of a long drive is no spot (night C1)
    private val moving = scope.launch {
        var lastTs: Long? = null
        read.collect { s ->
            val smp = s.sample?.takeIf { s.link == dev.kuntal.cockpit.data.Link.Connected }
            val dt = smp?.let { p -> lastTs?.let { p.tsMs - it } }
            lastTs = smp?.tsMs
            // a gap in the readings at driving speed counts too: the car went on, and the fix is the older for it
            if (dt != null) drivingFix.moved(smp.speedKmh, dt)
        }
    }

    // One fix when the car stops with a trip open: with an OBD adapter nothing else holds the GPS during a drive (item 10)
    private val stopping = scope.launch {
        val feed = LocationFeed.of(app)
        stopFix.watch(combine(read, hub.tripOpen, StopFix::standing)) {
            // let go in any case: a refused hold is remembered, and kept the GPS on once something else had started it
            try {
                if (!feed.hold(STOP_FIX)) null
                else withTimeoutOrNull(Parking.ASK_MS) { feed.fix.first { feed.fresh(Parking.ASKED_FIX_AGE_MS) != null }; feed.fresh(Parking.ASKED_FIX_AGE_MS) }
            } finally { feed.release(STOP_FIX) }
        }
    }

    // One fix when a trip begins, for where it began ("Home to Work"): with an adapter nothing else holds the GPS then
    private val starting = scope.launch {
        val feed = LocationFeed.of(app)
        hub.tripOpen.collectLatest { open ->
            if (open) {
                try {
                    if (feed.hold(START_FIX)) withTimeoutOrNull(Parking.ASK_MS) { feed.fix.first { feed.fresh(Parking.ASKED_FIX_AGE_MS) != null } }
                } finally { feed.release(START_FIX) }
            }
        }
    }

    /** Waits, at most [ms], until the trips, fill-ups and service records added so far are in their files. Never on the main thread. */
    internal fun flush(ms: Long): Boolean = dev.kuntal.cockpit.data.TextFiles.settled(writer, ms)

    /** The car-link hold, the car watch and the parking fixes are running: true for the life of the core, false once it is closed. */
    internal val running get() = holding.isActive && watching.isActive && stopping.isActive && driving.isActive && starting.isActive &&
        moving.isActive

    /** Ends what the core started: its coroutines (the source, the hold, the watch), the trips writer and the car-link service. */
    internal fun close() { scope.cancel(); writer.shutdown(); VehicleService.release(app) }

    companion object {
        /** Who holds the GPS for the fix at a stop ([StopFix]). */
        private const val STOP_FIX = "stop-fix"
        /** Who holds the GPS for the fix when a trip begins. */
        private const val START_FIX = "start-fix"
        @Volatile private var instance: CockpitCore? = null

        /**
         * The process's core. Keyed on the Application object, which a process has exactly one of; a JVM test run builds a new
         * Application per test, and a core left from an earlier test (its main-thread work dropped with that test's looper) is closed.
         */
        fun get(app: Application): CockpitCore = synchronized(this) {
            instance?.takeIf { it.app === app } ?: CockpitCore(app).also { fresh -> instance?.close(); instance = fresh }
        }

        /** The core when this process has one, without making it: for a checkpoint when the screen goes or memory runs short. */
        fun current(): CockpitCore? = instance

    }
}

/** Holds the vehicle state for all screens. The source follows the owner's choice live; the UI sees at most 20 updates per second. */
@OptIn(ExperimentalCoroutinesApi::class)
class CockpitViewModel(app: Application) : AndroidViewModel(app) {
    private val core = if (DebugHooks.snapshot) null else CockpitCore.get(app)
    val settings = SettingsStore.get(app)
    /** The last songs searched, on Media and asked of Meg alike (night M7); kept in the app's own preferences. */
    val recentSearches by lazy { dev.kuntal.cockpit.data.RecentSearches(dev.kuntal.cockpit.source.PrefsRecentStore(app)) }

    // Rate-limited view of the process's vehicle state (newest value, at most one per period, no idle ticker), so the lighter
    // performance mode changes the rate without restarting the source. Its last value is kept while nobody watches: it is what the
    // screen showed when the owner left, and the hub's live value replaces it as soon as the screen is back (an emptied value
    // flashed "Connecting" for a frame instead).
    val state: StateFlow<VehicleUiState> =
        if (core == null) MutableStateFlow(DebugHooks.driveState)
        else Perf.mode.flatMapLatest { m -> core.hub.states.throttleLatest(m.telemetryPeriodMs) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(), VehicleUiState())       // the hub alone holds the 5 s grace

    // ---- mock-backed sources (Canbox, media, sound, trips...): rebuilt when the "Demo data" setting flips ----
    // The data for the current "Demo data" value comes from the core (CockpitCore.dataFor): the stateIn's first value and the
    // flow's first emission carry the same choice and must be the same object.
    val data: StateFlow<CockpitData> =
        if (core == null) MutableStateFlow(SnapshotFixtures.data(MemoryTripStore()))
        else settings.flow.map { it.demoData to it.madeUpCar }.distinctUntilChanged().map { (d, m) -> core.dataFor(d, m) }
            .stateIn(viewModelScope, SharingStarted.Eagerly, core.dataFor(settings.flow.value))

    val canbox: StateFlow<CanboxState?> =
        if (core == null) MutableStateFlow(SnapshotFixtures.canboxFor(DebugHooks.screen))
        else data.flatMapLatest { d -> flow<CanboxState?> { emit(null); d.canbox?.states()?.collect { emit(it) } } }     // null first: a stale mock never outlives "Demo data: off"
            .onEach { c -> c?.odometerKm?.let { core.odoKm = it }; core.reversing = c?.reverse == true }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val radar: StateFlow<Radar?> =
        if (core == null) MutableStateFlow(SnapshotFixtures.canboxFor(DebugHooks.screen).radar)
        else data.flatMapLatest { d -> flow<Radar?> { emit(null); d.radar?.readings()?.collect { emit(it) } } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    // Sound > Engine sound: follows the source only while a style is chosen (Off by default: nothing runs)
    private val engineSound = EngineSoundPlayer(
        voices = { dev.kuntal.cockpit.source.CockpitAudio.of(app).holds }, inCall = dev.kuntal.cockpit.voice.android.PhoneCalls(app),
    )

    init {
        if (core != null) {
            viewModelScope.launch { engineSound.run(settings.flow, core.hub.states) }
            // the demo player advances once a second; cancelled when demo data goes off
            viewModelScope.launch { data.collectLatestMedia() }
        }
    }

    // ---- YouTube Music around the Media screen: asked once per app session, not on every visit ----
    private val tasks by lazy { TaskLauncher(app) }
    private var library: MediaLibraryBrowser? = null
    private val installed = lazy { MutableStateFlow(tasks.isInstalled(TaskLauncher.YOUTUBE_MUSIC)) }

    /** Whether YouTube Music is installed: asked on the first Media visit (one package query), then again only at each resume. */
    val musicInstalled: StateFlow<Boolean> get() = installed.value

    /**
     * YouTube Music's library for the Media screen, loaded on the first visit and kept with its answer (rows or a refusal) for the
     * session; a refusal is not re-asked (and its 8 s timeout not re-waited) on every visit. Null in snapshot mode (no panel).
     */
    fun musicLibrary(): MusicLibrary? {
        if (DebugHooks.snapshot) return null
        val l = library ?: MediaLibraryBrowser(getApplication(), TaskLauncher.YOUTUBE_MUSIC).also { library = it }
        l.connect()
        return l
    }

    /** The app came to the front: the media-session grant may have changed, and YouTube Music may have been installed or removed. */
    fun onForeground() {
        core?.media?.onForeground()
        if (!installed.isInitialized()) return
        viewModelScope.launch {
            val now = withContext(Dispatchers.IO) { tasks.isInstalled(TaskLauncher.YOUTUBE_MUSIC) }
            if (now != installed.value.value) { installed.value.value = now; library?.reload() }
        }
    }

    /**
     * The car as it is now, for what keeps working while another app is in front (Meg's alerts and answers): the hub's newest
     * value, not [state], which stops with the screen. With nothing live (the simulator nobody watches), no reading at all.
     */
    fun live(): VehicleUiState =
        if (core == null) state.value else core.hub.states.replayCache.lastOrNull() ?: VehicleUiState(link = Link.Lost)

    // The last run crashed (CrashRecord): told once, by the first screen that asks. Not in snapshot mode (no core).
    private var crashed = core != null && CrashRecord.takeEarlier(app.filesDir)

    /** "Cockpit restarted after an error" once after a crash, else null. */
    fun takeStartNotice(): String? = if (crashed) { crashed = false; RESTARTED } else null

    override fun onCleared() { library?.close(); engineSound.close() }

    companion object { const val RESTARTED = "Cockpit restarted after an error" }

    private suspend fun StateFlow<CockpitData>.collectLatestMedia() = collectLatest { d ->
        when (val m = d.media) { is MockMediaSource -> m.run(); is dev.kuntal.cockpit.source.SessionMediaSource -> m.run(); else -> Unit }
    }
}
