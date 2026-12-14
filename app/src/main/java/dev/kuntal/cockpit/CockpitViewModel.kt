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
import dev.kuntal.cockpit.data.MemoryFuelLog
import dev.kuntal.cockpit.data.MemoryServiceLog
import dev.kuntal.cockpit.data.MemoryTripStore
import dev.kuntal.cockpit.data.MockMediaSource
import dev.kuntal.cockpit.data.MusicLibrary
import dev.kuntal.cockpit.data.Radar
import dev.kuntal.cockpit.data.SessionRecorder
import dev.kuntal.cockpit.data.SourceKind
import dev.kuntal.cockpit.data.TripRecorder
import dev.kuntal.cockpit.data.VehicleUiState
import dev.kuntal.cockpit.data.throttleLatest
import dev.kuntal.cockpit.perf.Perf
import dev.kuntal.cockpit.sound.EngineSoundPlayer
import dev.kuntal.cockpit.source.MediaLibraryBrowser
import dev.kuntal.cockpit.source.Sources
import dev.kuntal.cockpit.ui.SnapshotFixtures
import dev.kuntal.cockpit.voice.android.TaskLauncher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.Executors

/** Holds the vehicle state for all screens. The source follows the owner's choice live; the UI sees at most 20 updates per second. */
@OptIn(ExperimentalCoroutinesApi::class)
class CockpitViewModel(app: Application) : AndroidViewModel(app) {
    val settings = SettingsStore.get(app)

    // One upstream per source choice: it restarts only when the connection itself changes (theme and units never reconnect).
    private val upstream = settings.flow
        .distinctUntilChanged { a, b -> a.sourceKey == b.sourceKey }
        .flatMapLatest { Sources.states(it) }
        .shareIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), replay = 1)

    // Rate-limited downstream (newest value, at most one per period, no idle ticker), so the lighter performance mode changes the rate without restarting the source.
    val state: StateFlow<VehicleUiState> =
        if (DebugHooks.snapshot) MutableStateFlow(DebugHooks.driveState)
        else Perf.mode.flatMapLatest { m -> upstream.throttleLatest(m.telemetryPeriodMs) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), VehicleUiState())

    // ---- mock-backed sources (Canbox, media, sound, trips...): rebuilt when the "Demo data" setting flips ----
    private val sessionMedia = if (DebugHooks.snapshot) null else dev.kuntal.cockpit.source.SessionMediaSource(app)
    private val tripWriter = Executors.newSingleThreadExecutor { r -> Thread(r, "trips-io").apply { isDaemon = true } }
    private val realTrips = if (DebugHooks.snapshot) MemoryTripStore() else FileTripStore(File(app.filesDir, "trips.tsv"), writer = tripWriter)
    private val realFuel = if (DebugHooks.snapshot) MemoryFuelLog() else FileFuelLog(File(app.filesDir, "fuel.tsv"), writer = tripWriter)
    private val realService = if (DebugHooks.snapshot) MemoryServiceLog() else FileServiceLog(File(app.filesDir, "service.tsv"), writer = tripWriter)

    val data: StateFlow<CockpitData> =
        if (DebugHooks.snapshot) MutableStateFlow(SnapshotFixtures.data(realTrips))
        else settings.flow.map { it.demoData }.distinctUntilChanged().drop(1).map { dataFor(it) }
            .stateIn(viewModelScope, SharingStarted.Eagerly, dataFor(settings.flow.value.demoData))

    private fun dataFor(demo: Boolean) = CockpitData(demo, realTrips, realMedia = sessionMedia, realFuel = realFuel, realService = realService)

    val canbox: StateFlow<CanboxState?> =
        if (DebugHooks.snapshot) MutableStateFlow(SnapshotFixtures.canboxFor(DebugHooks.screen))
        else data.flatMapLatest { d -> flow<CanboxState?> { emit(null); d.canbox?.states()?.collect { emit(it) } } }     // null first: a stale mock never outlives "Demo data: off"
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val radar: StateFlow<Radar?> =
        if (DebugHooks.snapshot) MutableStateFlow(SnapshotFixtures.canboxFor(DebugHooks.screen).radar)
        else data.flatMapLatest { d -> flow<Radar?> { emit(null); d.radar?.readings()?.collect { emit(it) } } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    // Sound > Engine sound: follows the source only while a style is chosen (Off by default: nothing runs)
    private val engineSound = EngineSoundPlayer()

    init {
        if (!DebugHooks.snapshot) viewModelScope.launch { engineSound.run(settings.flow, upstream) }
        if (!DebugHooks.snapshot) {
            // the demo player advances once a second; cancelled when demo data goes off
            viewModelScope.launch { data.collectLatestMedia() }
            viewModelScope.launch(Dispatchers.IO) { realTrips.all() }      // parse the history once, off the UI thread
            // real trips only: a simulated drive is never written to the trip history
            viewModelScope.launch(Dispatchers.IO) {
                val rec = TripRecorder()
                val session = SessionRecorder(File(app.filesDir, SessionRecorder.DIR))
                try {
                    // Subscribed only for a real adapter: with the simulator this collector would keep it running at 20 Hz behind
                    // Maps and YouTube Music only to throw every sample away (PERF-17).
                    settings.flow.map { it.source != SourceKind.Simulator }.distinctUntilChanged()
                        // with the simulator: one 'off' state, which ends a trip still open from the adapter
                        .flatMapLatest { real -> if (real) upstream else flowOf(VehicleUiState(link = Link.Off)) }.collect { s ->
                        val smp = s.sample
                        if (s.link == Link.Connected && smp != null) {
                            rec.accept(smp)?.let { realTrips.add(it) }
                            // real adapter data only, and only when the owner asked for it (Settings key "record")
                            if (settings.flow.value.recordSessions) session.accept(smp) { SessionRecorder.nameFor(System.currentTimeMillis()) }
                            else session.stop()
                        } else if (s.link != Link.Connected) { rec.flush()?.let { realTrips.add(it) }; session.stop() }
                    }
                } finally { session.stop() }
            }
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
        sessionMedia?.onForeground()
        if (!installed.isInitialized()) return
        viewModelScope.launch {
            val now = withContext(Dispatchers.IO) { tasks.isInstalled(TaskLauncher.YOUTUBE_MUSIC) }
            if (now != installed.value.value) { installed.value.value = now; library?.reload() }
        }
    }

    override fun onCleared() { library?.close(); engineSound.close() }

    private suspend fun StateFlow<CockpitData>.collectLatestMedia() = collectLatest { d ->
        when (val m = d.media) { is MockMediaSource -> m.run(); is dev.kuntal.cockpit.source.SessionMediaSource -> m.run(); else -> Unit }
    }
}
