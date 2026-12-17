package dev.kuntal.cockpit

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.kuntal.cockpit.data.CanboxState
import dev.kuntal.cockpit.data.CockpitData
import dev.kuntal.cockpit.data.FileFuelLog
import dev.kuntal.cockpit.data.FileServiceLog
import dev.kuntal.cockpit.data.FileTripStore
import dev.kuntal.cockpit.data.Link
import dev.kuntal.cockpit.data.MemoryTripStore
import dev.kuntal.cockpit.data.MockMediaSource
import dev.kuntal.cockpit.data.MusicLibrary
import dev.kuntal.cockpit.data.Radar
import dev.kuntal.cockpit.data.SessionRecorder
import dev.kuntal.cockpit.data.TripCheckpointStore
import dev.kuntal.cockpit.data.VehicleHub
import dev.kuntal.cockpit.data.VehicleUiState
import dev.kuntal.cockpit.data.throttleLatest
import dev.kuntal.cockpit.perf.Perf
import dev.kuntal.cockpit.sound.EngineSoundPlayer
import dev.kuntal.cockpit.source.MediaLibraryBrowser
import dev.kuntal.cockpit.source.Sources
import dev.kuntal.cockpit.ui.SnapshotFixtures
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
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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
    val hub = VehicleHub(
        scope, settings.flow, Sources::states, trips, io,
        session = SessionRecorder(File(app.filesDir, SessionRecorder.DIR)),
        sessionName = { SessionRecorder.nameFor(System.currentTimeMillis()) },
        // the trip in progress and Trip A, through a kill (ADR-0008 part 4)
        checkpoints = TripCheckpointStore(File(app.filesDir, "trip-open.txt")) { android.util.Log.w("Cockpit", it) },
        wallNow = System::currentTimeMillis,
    )

    init { scope.launch(io) { trips.all() } }      // parse the history once, off the UI thread

    private fun close() { scope.cancel(); writer.shutdown() }

    companion object {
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

    // Rate-limited view of the process's vehicle state (newest value, at most one per period, no idle ticker), so the lighter
    // performance mode changes the rate without restarting the source. Its last value is kept while nobody watches: it is what the
    // screen showed when the owner left, and the hub's live value replaces it as soon as the screen is back (an emptied value
    // flashed "Connecting" for a frame instead).
    val state: StateFlow<VehicleUiState> =
        if (core == null) MutableStateFlow(DebugHooks.driveState)
        else Perf.mode.flatMapLatest { m -> core.hub.states.throttleLatest(m.telemetryPeriodMs) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(), VehicleUiState())       // the hub alone holds the 5 s grace

    // ---- mock-backed sources (Canbox, media, sound, trips...): rebuilt when the "Demo data" setting flips ----
    // The data for the current "Demo data" value, built once per change: the stateIn's first value and the flow's first emission
    // carry the same choice and must be the same object (a second CockpitData meant a second demo player and Canbox for nothing).
    // Declared before [data], whose initializer fills it.
    private var current: CockpitData? = null
    private fun CockpitCore.dataFor(demo: Boolean): CockpitData = current?.takeIf { it.demo == demo }
        ?: CockpitData(demo, trips, realMedia = media, realFuel = fuel, realService = service).also { current = it }

    val data: StateFlow<CockpitData> =
        if (core == null) MutableStateFlow(SnapshotFixtures.data(MemoryTripStore()))
        else settings.flow.map { it.demoData }.distinctUntilChanged().map { core.dataFor(it) }
            .stateIn(viewModelScope, SharingStarted.Eagerly, core.dataFor(settings.flow.value.demoData))

    val canbox: StateFlow<CanboxState?> =
        if (core == null) MutableStateFlow(SnapshotFixtures.canboxFor(DebugHooks.screen))
        else data.flatMapLatest { d -> flow<CanboxState?> { emit(null); d.canbox?.states()?.collect { emit(it) } } }     // null first: a stale mock never outlives "Demo data: off"
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val radar: StateFlow<Radar?> =
        if (core == null) MutableStateFlow(SnapshotFixtures.canboxFor(DebugHooks.screen).radar)
        else data.flatMapLatest { d -> flow<Radar?> { emit(null); d.radar?.readings()?.collect { emit(it) } } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    // Sound > Engine sound: follows the source only while a style is chosen (Off by default: nothing runs)
    private val engineSound = EngineSoundPlayer()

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
