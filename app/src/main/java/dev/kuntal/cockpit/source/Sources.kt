package dev.kuntal.cockpit.source

import dev.kuntal.cockpit.DebugHooks
import dev.kuntal.cockpit.data.FaultHub
import dev.kuntal.cockpit.data.GpsSpeed
import dev.kuntal.cockpit.data.Link
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.data.SourceKind
import dev.kuntal.cockpit.data.TripState
import dev.kuntal.cockpit.data.VehicleRepository
import dev.kuntal.cockpit.data.VehicleUiState
import dev.kuntal.cockpit.vehicle.ElmClient
import dev.kuntal.cockpit.vehicle.SimSource
import dev.kuntal.cockpit.vehicle.TcpTransport
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import dev.kuntal.cockpit.vehicle.ReplaySource
import dev.kuntal.cockpit.vehicle.SessionCsv
import dev.kuntal.cockpit.vehicle.VehicleSample
import dev.kuntal.cockpit.vehicle.VehicleSource

/**
 * The one place that turns "what the owner chose" into a stream of vehicle state. Each call builds a fresh repository
 * (fresh trip counters); the caller restarts it only when [Settings.sourceKey] changes.
 */
object Sources {
    private const val TCP_TIMEOUT_MS = 4000
    /**
     * [tripA]: Trip A as it was when the process last stopped, for a real adapter (ADR-0008 part 4); the simulator ignores it.
     * [gps]: the unit's position, for [SourceKind.Gps]. Collected on the main thread, where the feed lives.
     */
    fun states(s: Settings, tripA: TripState? = null, gps: LocationFeed? = null): Flow<VehicleUiState> {
        FaultHub.clear()                       // a fault report belongs to the adapter that read it
        return if (s.source == SourceKind.Gps && gps != null) {
            VehicleRepository(gps.speedSource(), simulated = false, onError = ::report, startTrip = tripA).states()
        } else build(s, tripA)
    }

    /** The GPS held for as long as its speed is read, whatever else (the map, screen control) holds it too. */
    private fun LocationFeed.speedSource() = GpsSpeed(
        start = { allowed && enabled && hold(GPS_HOLDER) }, stop = { release(GPS_HOLDER) }, speed = { gpsSpeed() },
        fixAge = { gpsAgeMs }, next = GpsSpeed.after(fix),
    )
    private const val GPS_HOLDER = "speed"

    private fun build(s: Settings, tripA: TripState?): Flow<VehicleUiState> = when {
        s.sourceKey == "sim" && DebugHooks.freeze ->
            VehicleRepository(FrozenSource(DebugHooks.driveState.sample!!), simulated = true, onError = ::report).states()
        s.sourceKey == "sim" -> VehicleRepository(DebugHooks.replayFile?.let(::replay) ?: SimSource(), simulated = true, onError = ::report).states()
        s.sourceKey.startsWith("tcp:") -> {
            val tcp = TcpTransport(s.tcpHost.trim(), s.tcpPort, timeoutMs = TCP_TIMEOUT_MS)
            VehicleRepository(offMain(ElmClient(tcp, onFaults = FaultHub::publish)), simulated = false, onError = ::report, startTrip = tripA)
                .states()
        }
        s.sourceKey.startsWith("bt:") ->
            VehicleRepository(
                offMain(ElmClient(BluetoothTransport(s.btAddress), onFaults = FaultHub::publish)), simulated = false, onError = ::report,
                startTrip = tripA,
            ).states()
        else -> flowOf(VehicleUiState(link = Link.Off))
    }

    /**
     * [adapter] with its whole conversation on [io]: the main thread woke for every request and reply, tens a second for the whole
     * drive. Only the newest sample waits for a main thread that is busy: each is complete and carries its own time, and the gauges
     * would otherwise play the old ones back.
     */
    internal fun offMain(adapter: VehicleSource, io: CoroutineDispatcher = Dispatchers.IO): VehicleSource = object : VehicleSource {
        override fun samples(): Flow<VehicleSample> = adapter.samples().flowOn(io).conflate()
    }

    /**
     * A source failure that is not an I/O error (a missing Bluetooth permission, a bug in the protocol code): logged with its trace.
     * The connection is retried as for any failure, so the car keeps its display, but the cause is never silent.
     */
    private fun report(e: Throwable) = android.util.Log.w("Cockpit", "vehicle source failed, retrying", e)

    /** A recorded drive, read off the main thread when the source starts; a missing or empty file simply ends (and is retried). */
    private fun replay(file: java.io.File, io: CoroutineDispatcher = Dispatchers.IO): VehicleSource = object : VehicleSource {
        override fun samples(): Flow<VehicleSample> = flow {
            val list = withContext(io) { try { file.useLines { SessionCsv.read(it) } } catch (_: java.io.IOException) { emptyList() } }
            emitAll(ReplaySource(list).samples())
        }
    }
}
