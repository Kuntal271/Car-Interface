package dev.kuntal.cockpit

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.kuntal.cockpit.data.CanboxState
import dev.kuntal.cockpit.data.CockpitData
import dev.kuntal.cockpit.data.FileTripStore
import dev.kuntal.cockpit.data.Link
import dev.kuntal.cockpit.data.MemoryTripStore
import dev.kuntal.cockpit.data.MockMediaSource
import dev.kuntal.cockpit.data.Radar
import dev.kuntal.cockpit.data.SessionRecorder
import dev.kuntal.cockpit.data.SourceKind
import dev.kuntal.cockpit.data.TripRecorder
import dev.kuntal.cockpit.data.VehicleUiState
import dev.kuntal.cockpit.data.throttleLatest
import dev.kuntal.cockpit.perf.Perf
import dev.kuntal.cockpit.source.Sources
import dev.kuntal.cockpit.ui.SnapshotFixtures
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

    val data: StateFlow<CockpitData> =
        if (DebugHooks.snapshot) MutableStateFlow(SnapshotFixtures.data(realTrips))
        else settings.flow.map { it.demoData }.distinctUntilChanged().drop(1).map { CockpitData(it, realTrips, realMedia = sessionMedia) }
            .stateIn(viewModelScope, SharingStarted.Eagerly, CockpitData(settings.flow.value.demoData, realTrips, realMedia = sessionMedia))

    val canbox: StateFlow<CanboxState?> =
        if (DebugHooks.snapshot) MutableStateFlow(SnapshotFixtures.canboxFor(DebugHooks.screen))
        else data.flatMapLatest { d -> flow<CanboxState?> { emit(null); d.canbox?.states()?.collect { emit(it) } } }     // null first: a stale mock never outlives "Demo data: off"
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val radar: StateFlow<Radar?> =
        if (DebugHooks.snapshot) MutableStateFlow(SnapshotFixtures.canboxFor(DebugHooks.screen).radar)
        else data.flatMapLatest { d -> flow<Radar?> { emit(null); d.radar?.readings()?.collect { emit(it) } } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    init {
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

    private suspend fun StateFlow<CockpitData>.collectLatestMedia() = collectLatest { d ->
        when (val m = d.media) { is MockMediaSource -> m.run(); is dev.kuntal.cockpit.source.SessionMediaSource -> m.run(); else -> Unit }
    }
}
