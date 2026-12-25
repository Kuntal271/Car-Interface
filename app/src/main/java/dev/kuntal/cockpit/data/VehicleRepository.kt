package dev.kuntal.cockpit.data

import dev.kuntal.cockpit.vehicle.VehicleSample
import dev.kuntal.cockpit.vehicle.VehicleSource
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

enum class Link { Simulated, Connecting, Connected, Lost, Off }     // Off = no data source chosen

data class VehicleUiState(
    val sample: VehicleSample? = null,
    val link: Link = Link.Connecting,
    val trip: TripState = TripState(),
    val gear: Int? = null,                 // estimated from rpm / speed; null when unknown
    /** The adapter choice this state came from ([Settings.sourceKey]): Trip A is filed under it, not under the choice made since. */
    val sourceKey: String = "",
)

/**
 * Wraps one [VehicleSource] into UI state. A real source that fails goes Lost, waits 1 s, 2 s, 4 s, 8 s, then 10 s
 * between attempts (Connecting), and returns to Connected on the first sample. A simulated source is always Simulated.
 * The collector decides the emission rate (the UI samples at 20 Hz).
 *
 * The wait goes back to 1 s only after [STEADY_MS] of answers: an adapter that handshakes, answers once and drops was reset to
 * the shortest wait each time and re-initialised (ATZ...) every second for ever. Failures that are not the adapter's (anything but
 * an I/O error) go to [onError] before the retry: a bug in the protocol code was a silent reconnect loop with no trace anywhere.
 */
class VehicleRepository(
    private val source: VehicleSource,
    private val simulated: Boolean,
    private val trip: TripTracker = TripTracker(),
    private val onError: (Throwable) -> Unit = {},
    /** Trip A as it was when the process last stopped (ADR-0008 part 4): it goes on from there instead of from zero. */
    startTrip: TripState? = null,
) {
    init { startTrip?.let(trip::restore) }

    fun states(): Flow<VehicleUiState> = flow {
        val idle = if (simulated) Link.Simulated else Link.Connecting
        var state = VehicleUiState(link = idle, trip = trip.snapshot())
        emit(state)
        var attempt = 0
        while (true) {
            var firstTs = Long.MIN_VALUE
            source.samples()
                // upstream failures only: a failing collector is never swallowed
                .catch { e -> if (e !is java.io.IOException && e !is kotlinx.coroutines.CancellationException) onError(e) }
                .collect { s ->
                    if (firstTs == Long.MIN_VALUE) firstTs = s.tsMs
                    if (s.tsMs - firstTs >= STEADY_MS) attempt = 0
                    if (TripResets.a.getAndSet(false)) trip.reset()
                    trip.accept(s)
                    val link = if (simulated) Link.Simulated else Link.Connected
                    state = state.copy(sample = s, link = link, trip = trip.snapshot(), gear = GearEstimator.estimate(s.speedKmh, s.rpm))
                    emit(state)
                }
            // the trip is history and stays; the last speed and rpm are not live any more. A simulator that ended (a replay file
            // played to its end) is still the simulator: it never reads "OBD lost".
            state = state.copy(sample = null, gear = null, link = if (simulated) Link.Simulated else Link.Lost); emit(state)
            val waitMs = minOf(MAX_WAIT_MS, FIRST_WAIT_MS shl minOf(attempt, MAX_DOUBLINGS))
            attempt++
            // "Reset Trip A" while the adapter is away (parked, ignition off) shows at once, not at the next answer, possibly hours
            // later; the wait then starts again
            while (withTimeoutOrNull(waitMs) { TripResets.a.asked() } != null) {
                if (TripResets.a.getAndSet(false)) { trip.reset(); state = state.copy(trip = trip.snapshot()); emit(state) }
            }
            state = state.copy(link = idle); emit(state)
        }
    }

    private companion object {
        const val FIRST_WAIT_MS = 1_000L
        const val MAX_WAIT_MS = 10_000L
        const val MAX_DOUBLINGS = 4
        const val STEADY_MS = 30_000L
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
/** Trip A goes on only for the same real adapter: the simulator always starts afresh (a demo drive is never kept). */
private fun Pair<String, TripState>?.forAdapter(s: Settings): TripState? =
    this?.takeIf { s.source != SourceKind.Simulator && it.first == s.sourceKey }?.second

/** Trip A went down from [saved], for the same adapter: the owner reset it (it only ever grows otherwise). */
private fun VehicleUiState.resets(saved: Pair<String, TripState>?): Boolean {
    val (key, a) = saved ?: return false
    return key == sourceKey && (trip.distanceKm < a.distanceKm || trip.elapsedSec < a.elapsedSec)
}

@OptIn(ExperimentalCoroutinesApi::class)
class VehicleHub(
    private val scope: CoroutineScope,
    private val settings: StateFlow<Settings>,
    /** The source for a choice of adapter; its second argument is Trip A as it was when the process last stopped, to go on from. */
    sourceFor: (Settings, TripState?) -> Flow<VehicleUiState>,
    private val trips: TripStore,
    private val io: CoroutineDispatcher,
    private val recorder: TripRecorder = TripRecorder(),
    private val session: SessionRecorder? = null,
    private val sessionName: () -> String = { "session.csv" },
    keepMs: Long = KEEP_MS,
    /** Where the trip in progress and Trip A survive the process (ADR-0008 part 4); null: nothing is kept. */
    private val checkpoints: TripCheckpointStore? = null,
    /** The wall clock, to tell a restart within minutes from the next morning. */
    private val wallNow: () -> Long = { 0L },
    /**
     * Whether the source is to be read with no screen watching. False only for the GPS once nothing holds it ([HubHolds.reads]): the
     * hub's own reading kept the GPS listener for as long as the process lived.
     */
    private val reading: Flow<Boolean> = flowOf(true),
    /** A finished trip was saved (not a checkpoint of one still open): where the car was left is noted then (data/Parking.kt). */
    private val onTripSaved: (TripRecord) -> Unit = {},
    /**
     * A trip's saved places ("Home to Work", data/TripPlaces.kt), given to every part of it as it is checkpointed or saved, before
     * parts are joined: the checkpoint keeps them, so a trip ended by the unit losing power is named too. Never stops a save.
     */
    private val nameTrip: (TripRecord) -> TripRecord = { it },
    /** The look ([ThemeId.id]) on screen, kept with each trip saved (night C48); null: none kept. */
    private val look: () -> String? = { null },
) {
    private val lock = Mutex()
    // The trip that was open when the process was killed minutes ago: the drive goes on, and the next part of it joins this one.
    private var carry: TripRecord? = null
    private var carrySavedMs = 0L
    private var carryJoined = false
    // The trip that ended last, kept in the checkpoint for [CLOSED_KEEP_MS]: the history file is written by its own thread, and a
    // power cut right after the engine went off could leave the trip in neither file.
    private var closed: TripRecord? = null
    // The trip last closed by standing still (its id goes with the checkpoint): a drive on within minutes is the same drive (night C34)
    private var stood: TripRecord? = null
    private val soFar = OpenTripHistory(trips, everyTime = checkpoints == null)
    private var closedAtMs = 0L
    // Trip A as last checkpointed, for the adapter it belongs to: a new repository for that adapter goes on from it.
    @Volatile private var tripA: Pair<String, TripState>? = null
    private var lastCheckpointTs = Long.MIN_VALUE / 2
    // when the trip being driven began (sample time), for how often it is written: -1 with none open
    private var openSinceTs = -1L
    @Volatile private var last: VehicleUiState? = null
    // The adapter gone quiet while the car moved: a blip, not the end of the drive (night C3, C10)
    private val blips = AdapterBlip()

    /**
     * How long the drive a restart cut short had run (the trip checkpoint, carried on), for the break reminder; null when none was.
     * Set once the checkpoint is read, before any state is shared.
     */
    @Volatile var resumedDriveMs: Long? = null
        private set

    /** With [resumedDriveMs]: the driving time at which the break reminder had last been said in it (0: not said). */
    @Volatile var resumedBreakSaidMs: Long = 0L
        private set

    @Volatile private var breakKept = 0L

    /** The break reminder was said at this driving time (ms) of the drive now open (0: not): kept in the checkpoint, written at once. */
    var breakSaidMs: Long
        get() = breakKept
        set(ms) { breakKept = ms; checkpointNow() }
    // Before [restored]: that starts on another thread at once, and could set it before the constructor got here (a crash at start).
    private val opened = MutableStateFlow(false)
    /** Done once the checkpoint of the last process is read, and [tripOpen] with it. */
    val restored: Deferred<Unit> = scope.async(io) { restore() }

    /**
     * A trip is open: one being driven now, or one carried over a restart that may still go on (ADR-0008 part 3 holds the process
     * for it, so a link lost at the lights does not end the drive's recording with the process).
     */
    val tripOpen: StateFlow<Boolean> = opened

    val states: SharedFlow<VehicleUiState> = settings
        .distinctUntilChanged { a, b -> a.sourceKey == b.sourceKey }
        .flatMapLatest { s -> flow { restored.await(); emitAll(sourceFor(s, tripA.forAdapter(s)).map { it.copy(sourceKey = s.sourceKey) }) } }
        .shareIn(scope, SharingStarted.WhileSubscribed(stopTimeoutMillis = keepMs, replayExpirationMillis = 0), replay = 1)

    init { scope.launch(io) { restored.await(); record() } }

    /** Real adapter data only: a simulated drive is never written to the trip history. */
    private suspend fun record() {
        try {
            combine(settings.map { it.source }.distinctUntilChanged(), reading) { source, on -> if (source != SourceKind.Simulator) on else null }
                .distinctUntilChanged()
                // with the simulator: one 'off' state, which ends a trip still open from the adapter
                .flatMapLatest { on ->
                    when (on) {
                        null -> flowOf(VehicleUiState(link = Link.Off))
                        true -> states
                        false -> emptyFlow()           // no trip is open then: there is nothing to end
                    }
                }
                .collect { s -> lock.withLock { accept(s) } }
        } finally {
            session?.stop()
        }
    }

    private fun accept(s: VehicleUiState) {
        last = s
        val smp = s.sample
        if (s.link != Link.Off && s.resets(tripA)) checkpoint(s)       // the owner's reset survives a kill straight after it
        if (s.link == Link.Connected && smp != null) {
            blips.answered(smp.speedKmh)
            driving(s, smp)
            // only when the owner asked for it (Settings key "record")
            if (settings.value.recordSessions) session?.accept(smp, sessionName) else session?.stop()
        } else if (blips.holds(settings.value.source, s.link, recorder.open || carry != null, wallNow())) {
            // The adapter went quiet with the car moving: one drive goes on when it answers again. What is open is written now.
            if (s.link == Link.Lost) checkpoint(s)
            session?.stop()
        } else {
            blips.over()
            // The engine went off (the adapter stopped answering) or the source was switched: the drive is over. A carried part ends
            // with it only once this process drove on from it, or on a switch: right after a restart the first attempt to reach the
            // adapter often fails (it still holds the dead process's connection), and that is no reason to split the drive.
            val over = s.link.gone()
            val carryEnds = carryEnds(s.link, carryJoined)
            val ended = recorder.flush()?.let(::withCarry) ?: carry?.takeIf { carryEnds }
            ended?.let(::save)
            if (ended != null) { carry = null; carryJoined = false; stood = null } else endCarry(overdue(wallNow(), carrySavedMs))
            if (over || ended != null) checkpoint(s)
            session?.stop()
        }
        opened.value = recorder.open || carry != null
    }

    private fun driving(s: VehicleUiState, smp: dev.kuntal.cockpit.vehicle.VehicleSample) {
        endCarry(overdue(wallNow(), carrySavedMs))
        val done = recorder.accept(smp)
        when {
            done != null -> { stood = save(withCarry(done)); carry = null; carryJoined = false; checkpoint(s) }
            // the trip so far in the history too, every few minutes (car team): a lost checkpoint file still leaves most of it
            else -> recorder.checkpoint()?.let { soFar.note(withCarry(it)) }
        }
        // the carried trip joins only the first part driven after the restart
        if (carry != null && recorder.open) carryJoined = true
        endCarry(carryJoined)
        openSinceTs = if (!recorder.open) -1L else if (openSinceTs < 0) smp.tsMs else openSinceTs
        val openMs = (if (openSinceTs < 0) 0L else smp.tsMs - openSinceTs) + (carry?.durationSec ?: 0) * MS_PER_S
        if (smp.tsMs - lastCheckpointTs >= checkpointEvery(openMs) || smp.tsMs < lastCheckpointTs) checkpoint(s)
    }

    /**
     * The carried trip goes into the history as it is, once [over]: a part too short to be a trip was all that followed the restart, or
     * nothing for [RESUME_MS] ([overdue]). The next part joins it as saved, not the part before it alone: that replaced the line and
     * lost the carried kilometres. Written at once: read back as still open, it would be a second line.
     */
    private fun endCarry(over: Boolean) {
        val c = carry ?: return
        if (recorder.open || !over) return
        stood = save(c); carry = null; carryJoined = false
        last?.let(::checkpoint)
    }

    /**
     * A finished trip into the history, and kept in the checkpoint for a minute in case the history write is cut off. Joined to the part
     * before a level crossing however it ended: most drives end by switching the engine off, not by standing with it on.
     */
    private fun save(trip: TripRecord): TripRecord {
        val t = TripRejoin.after(stood, trip, trips).wearing(look)
        trips.add(t)
        closed = t; closedAtMs = wallNow()
        runCatching { onTripSaved(t) }                // a failure to note the spot must not stop the recording
        return t
    }

    /** [r] named, joined to the part carried over a restart (named when it was checkpointed: where the drive began is in it). */
    private fun withCarry(r: TripRecord): TripRecord =
        runCatching { nameTrip(r) }.getOrDefault(r).wearing(look).let { n -> carry?.let { TripJoin.join(it, n) } ?: n }

    /** Writes the checkpoint: Trip A of a real adapter's state ([s]), and the trip open now (with the carried part). */
    private fun checkpoint(s: VehicleUiState) {
        val store = checkpoints ?: return
        if (s.link != Link.Off && s.sourceKey.isNotEmpty()) tripA = s.sourceKey to s.trip
        s.sample?.let { lastCheckpointTs = it.tsMs }
        val a = tripA
        val live = recorder.soFar?.let(::withCarry)
        val open = live ?: carry
        val now = wallNow()
        val keep = closed?.takeIf { now - closedAtMs in 0..CLOSED_KEEP_MS }
        if (a == null && open == null && keep == null) { store.clear(); return }
        // Only the carried part, nothing driven on: its time stays the time it was saved, so ten minutes means ten minutes however
        // often the app is started again.
        val at = if (live == null && open != null) carrySavedMs else now
        store.write(TripCheckpoint(at, a?.first ?: settings.value.sourceKey, a?.second ?: TripState(), open, keep, breakKept, stood?.id))
    }

    /**
     * The process started: the checkpoint left by the last one. Trip A goes on from it whatever its age (it resets only when the
     * owner resets it). The open trip goes on if the checkpoint is at most [RESUME_MS] old (a kill and a restart at the lights);
     * older, or with no trustworthy clock to tell, it was over and goes into the history now, ending at its last checkpoint. The
     * history adds a trip by its id, so one already there (the car team's few-minute checkpoint) is replaced, never doubled.
     */
    private suspend fun restore() = lock.withLock {
        val c = checkpoints?.read() ?: return@withLock
        tripA = c.sourceKey to c.tripA
        val now = wallNow()
        val recent = WallClock.plausible(now) && WallClock.plausible(c.savedWallMs) && now - c.savedWallMs in 0..RESUME_MS
        // a trip that had just ended, in case its history write was cut off (the history replaces it by id if it is there)
        if (recent) c.closed?.let(trips::add)
        val before = c.stoodId?.let { id -> trips.all().firstOrNull { it.id == id } }
        if (recent) stood = before
        val open = c.open ?: return@withLock
        if (recent) {
            trips.note(open)                          // the file may be half an hour behind it ([OpenTripHistory])
            carry = open; carrySavedMs = c.savedWallMs; carryJoined = false; opened.value = true
            resumedDriveMs = (open.endMs - open.startMs).coerceAtLeast(0L)
            resumedBreakSaidMs = c.breakSaidMs; breakKept = c.breakSaidMs
        }
        else {
            val ended = TripRejoin.after(before, open, trips)
            trips.add(ended); checkpoints.write(c.copy(open = null, closed = null, stoodId = null))
            runCatching { onTripSaved(ended) }        // closed at this start: the spot of the drive before is no longer where the car is
        }
    }

    /** The app is leaving the screen or the system is short of memory: write what is open now (off the main thread). */
    fun checkpointNow() {
        scope.launch(io) { restored.await(); lock.withLock { last?.let(::checkpoint) } }
    }

    companion object {
        /** How long the simulator keeps running after the last screen stopped watching (a quick look at another app). */
        const val KEEP_MS = 5_000L

        /**
         * How often the trip in progress is written in its first hour. A kill loses at most this much of it. Each write is the whole
         * trip so far (one line per 5 s point, about 11 kB an hour of it), synced, so a longer trip is written less often
         * ([checkpointEvery]): 1 to 2 MB an hour of driving however long the drive (guard G-11: it grew to 45 MB over six hours).
         */
        const val CHECKPOINT_MS = 15_000L

        /** A trip open for [openMs]: written every [CHECKPOINT_MS] in its first hour, twice that in its second, and so on. */
        fun checkpointEvery(openMs: Long): Long = CHECKPOINT_MS * (1 + openMs.coerceAtLeast(0L) / HOUR_MS)
        private const val HOUR_MS = 3_600_000L
        private const val MS_PER_S = 1_000L

        /** A restart within this of the last checkpoint is the same drive going on; later, the trip was over. */
        const val RESUME_MS = 10 * 60_000L

        /** How long a trip that just ended is kept in the checkpoint as well: far longer than its history write takes. */
        const val CLOSED_KEEP_MS = 60_000L
    }
}

/**
 * The trip being driven, in the history every few minutes of it. The list has it at once (Trips, the totals); the file, a megabyte or
 * two after years of driving, is written the first time and then every [WRITE_MS] of the trip: the checkpoint file has the same trip
 * every 15 s, and this is the second copy, should that one be lost. Without a checkpoint file ([everyTime]) it is the only one.
 */
class OpenTripHistory(private val trips: TripStore, private val everyTime: Boolean) {
    private var id: Long? = null
    private var writtenMs = 0L

    fun note(t: TripRecord) {
        val ms = t.endMs - t.startMs
        if (!everyTime && t.id == id && ms - writtenMs < WRITE_MS) { trips.note(t); return }
        id = t.id; writtenMs = ms
        trips.add(t)
    }

    companion object { const val WRITE_MS = 30 * 60_000L }
}

/**
 * An adapter that stops answering while the car moves (its last speed at least [TripRecorder.MOVE_KMH]) is a blip for [BLIP_MS]:
 * nothing is closed or saved, the parked spot is not moved, and the recorder goes on with the same trip when it answers again
 * ([TripRecorder.AWAY_MS]). At a standstill the engine was switched off: the trip closes at once, as the unit may lose power
 * seconds later. Link.Off (the source switched) and the GPS (it has its own tunnel allowance) close at once too, as does an unset
 * clock, which cannot time the wait. Night C3, C10. Used under the hub's lock.
 */
class AdapterBlip {
    private var movingKmh = 0.0
    private var lostSinceMs = -1L

    /** The adapter answered with [kmh]. */
    fun answered(kmh: Double?) { movingKmh = kmh ?: 0.0; lostSinceMs = -1L }

    /** The drive was closed: the next silence is judged afresh. */
    fun over() { movingKmh = 0.0; lostSinceMs = -1L }

    /** The adapter is silent ([link]) with a trip [open] at [now]: whether to wait for it rather than close the drive. */
    fun holds(source: SourceKind, link: Link, open: Boolean, now: Long): Boolean {
        val moving = open && movingKmh >= TripRecorder.MOVE_KMH && link != Link.Off
        if (!adapter(source) || !moving || !WallClock.plausible(now)) return false
        if (lostSinceMs < 0) lostSinceMs = now
        return now - lostSinceMs < BLIP_MS
    }

    private fun adapter(source: SourceKind) = source == SourceKind.ObdTcp || source == SourceKind.ObdBluetooth

    companion object {
        /** How long an adapter gone quiet while the car moved is waited for before the drive is closed. */
        const val BLIP_MS = TripRecorder.AWAY_MS
    }
}

/** This trip with the look on screen, unless it has one: at every checkpoint too, as a trip ended by a power cut is never saved otherwise. */
private fun TripRecord.wearing(look: () -> String?) = if (this.look != null) this else copy(look = runCatching(look).getOrNull())

/** The adapter stopped answering, or the source was switched. */
private fun Link.gone() = this == Link.Lost || this == Link.Off

/** Not driven on within [VehicleHub.RESUME_MS] of the checkpoint [savedMs]: the carried trip was over. */
private fun overdue(now: Long, savedMs: Long) = WallClock.plausible(now) && now - savedMs > VehicleHub.RESUME_MS

/** A carried part ends with a switch, or with the adapter lost once this process drove on from it ([joined]). */
private fun carryEnds(link: Link, joined: Boolean) = link == Link.Off || (link == Link.Lost && joined)

/**
 * A level crossing or a jam: three minutes standing close a trip, and the car drives on. The trip that follows within [GAP_MS] of
 * one closed by standing still is joined to it under the first one's id, so one drive stays one trip (night C34), unless the first
 * ended at a saved place (Home, Work: a stop there is the end) or the new part never went faster than [MIN_TOP_KMH]. Joined when the
 * second is saved, never by holding the trip open: the drive is in the history at every stop, and a power cut keeps what was saved.
 */
object TripRejoin {
    const val GAP_MS = 10 * 60_000L
    const val MIN_TOP_KMH = DrivingFix.DRIVE_KMH

    /** [next] as saved, or [next] joined to [stood] (the second part's own line taken out of [trips]). */
    fun after(stood: TripRecord?, next: TripRecord, trips: TripStore): TripRecord {
        val prev = stood ?: return next
        val gap = next.startMs - prev.endMs
        val drovenOn = gap in 0..GAP_MS && next.topKmh > MIN_TOP_KMH
        if (!drovenOn || prev.ends?.to != null || prev.id == next.id) return next
        trips.delete(next.id)                         // its few-minute checkpoint line, if one was written
        return TripJoin.join(prev, next, stood = true)
    }
}
