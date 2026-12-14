package dev.kuntal.cockpit.data

import dev.kuntal.cockpit.vehicle.VehicleSample
import dev.kuntal.cockpit.vehicle.VehicleSource
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.launch

enum class Link { Simulated, Connecting, Connected, Lost, Off }     // Off = no data source chosen

data class VehicleUiState(
    val sample: VehicleSample? = null,
    val link: Link = Link.Connecting,
    val trip: TripState = TripState(),
    val gear: Int? = null,                 // estimated from rpm / speed; null when unknown
)

/**
 * Wraps one [VehicleSource] into UI state. A real source that fails goes Lost, waits 1 s, 2 s, 4 s, 8 s, then 10 s
 * between attempts (Connecting), and returns to Connected on the first sample. A simulated source is always Simulated.
 * The collector decides the emission rate (the UI samples at 20 Hz).
 */
class VehicleRepository(
    private val source: VehicleSource,
    private val simulated: Boolean,
    private val trip: TripTracker = TripTracker(),
) {
    fun states(): Flow<VehicleUiState> = flow {
        var state = VehicleUiState(link = if (simulated) Link.Simulated else Link.Connecting)
        emit(state)
        var attempt = 0
        while (true) {
            source.samples()
                .catch { }                               // upstream failures only: a failing collector is never swallowed
                .collect { s ->
                    attempt = 0
                    if (TripResets.a.getAndSet(false)) trip.reset()
                    trip.accept(s)
                    state = state.copy(sample = s, link = if (simulated) Link.Simulated else Link.Connected, trip = trip.snapshot(), gear = GearEstimator.estimate(s.speedKmh, s.rpm))
                    emit(state)
                }
            state = state.copy(sample = null, gear = null, link = Link.Lost); emit(state)          // the trip is history and stays; the last speed and rpm are not live any more
            val waitMs = minOf(10_000L, 1_000L shl minOf(attempt, 4))
            attempt++
            delay(waitMs)
            state = state.copy(link = Link.Connecting); emit(state)
        }
    }
}

/**
 * The car's live state for the whole process, not for one screen (ARCH-01). It used to live in the ViewModel, so it ended with the
 * activity: a launcher whose activity was destroyed in the background (memory pressure, "don't keep activities", a crash of the UI
 * only) dropped the adapter link, lost the trip being recorded and started a second set of file stores on the same files.
 *
 *  - [states]: one repository per source choice. It restarts only when [Settings.sourceKey] changes, never for a theme or a unit.
 *    Nobody watching the simulator stops it after [keepMs] (it would run at 20 Hz behind Maps for nothing, PERF-17); its replay is
 *    dropped with it, so the first frame back is the fresh "Simulated" state, never a minutes-old reading.
 *  - A real adapter is always read while the process lives, whether or not a screen is in front: the hub itself subscribes, records
 *    finished trips into [trips] and, when the owner asked for it, the raw session ([session]). So Trip A, the trip history and the
 *    link recovery keep going while Maps is in front.
 *
 * [io] runs the recording (file writes); the shared state runs on [scope]'s dispatcher.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class VehicleHub(
    scope: CoroutineScope,
    private val settings: StateFlow<Settings>,
    sourceFor: (Settings) -> Flow<VehicleUiState>,
    private val trips: TripStore,
    io: CoroutineDispatcher,
    private val recorder: TripRecorder = TripRecorder(),
    private val session: SessionRecorder? = null,
    private val sessionName: () -> String = { "session.csv" },
    keepMs: Long = KEEP_MS,
) {
    val states: SharedFlow<VehicleUiState> = settings
        .distinctUntilChanged { a, b -> a.sourceKey == b.sourceKey }
        .flatMapLatest { sourceFor(it) }
        .shareIn(scope, SharingStarted.WhileSubscribed(stopTimeoutMillis = keepMs, replayExpirationMillis = 0), replay = 1)

    init { scope.launch(io) { record() } }

    /** Real adapter data only: a simulated drive is never written to the trip history. */
    private suspend fun record() {
        try {
            settings.map { it.source != SourceKind.Simulator }.distinctUntilChanged()
                // with the simulator: one 'off' state, which ends a trip still open from the adapter
                .flatMapLatest { real -> if (real) states else flowOf(VehicleUiState(link = Link.Off)) }
                .collect(::accept)
        } finally {
            session?.stop()
        }
    }

    private fun accept(s: VehicleUiState) {
        val smp = s.sample
        if (s.link == Link.Connected && smp != null) {
            recorder.accept(smp)?.let(trips::add)
            // only when the owner asked for it (Settings key "record")
            if (settings.value.recordSessions) session?.accept(smp, sessionName) else session?.stop()
        } else if (s.link != Link.Connected) {
            recorder.flush()?.let(trips::add)
            session?.stop()
        }
    }

    companion object {
        /** How long the simulator keeps running after the last screen stopped watching (a quick look at another app). */
        const val KEEP_MS = 5_000L
    }
}
