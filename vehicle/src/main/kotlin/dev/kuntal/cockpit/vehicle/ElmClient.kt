package dev.kuntal.cockpit.vehicle

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException

/** Shortest time between two polling cycles (25 Hz): above the UI's 20 Hz, so it never makes the display older. */
const val MIN_CYCLE_MS = 40L

/** How often a live session re-reads the fault memory: codes change rarely, and each read costs two polling slots. */
const val FAULT_PERIOD_MS = 5 * 60_000L

class ElmClient(
    private val transport: Transport,
    private val now: () -> Long = MonotonicClock,
    private val minCycleMs: Long = MIN_CYCLE_MS,
    /** Receives the fault memory (modes 03 and 07) after connecting and every [faultPeriodMs]. Null = never read it. */
    private val onFaults: ((FaultReport) -> Unit)? = null,
    private val faultPeriodMs: Long = FAULT_PERIOD_MS,
) : VehicleSource {
    var supported: Set<Pid> = emptySet()
        private set

    /**
     * One conversation with the adapter at a time. A fault read is four exchanges (headers on, 03, 07, headers off); a second read, or a
     * poll, started in between used to take the other's replies and leave the adapter with headers on. Now a second [readFaults] waits for
     * the first to finish and then reads afresh: each report comes whole from one read, never stitched from two.
     */
    private val link = Mutex()

    private suspend fun ask(cmd: String): String {
        require(CommandGuard.isAllowed(cmd)) { "blocked command: $cmd" }
        return transport.exchange(cmd)
    }

    /**
     * Reads stored and pending codes. Two short requests; a damaged reply is reported as null for that list, not as "no codes".
     * Headers are switched on for the two reads so a multi-frame answer can be reassembled per ECU ([DtcParser]), and off again
     * afterwards (the mode 01 parser expects them off), even when a read fails.
     */
    suspend fun readFaults(): FaultReport = link.withLock {
        ask(HEADERS_ON)
        try {
            val stored = DtcParser.parse(CommandGuard.DTC_STORED, ask(CommandGuard.DTC_STORED))
            val pending = DtcParser.parse(CommandGuard.DTC_PENDING, ask(CommandGuard.DTC_PENDING))
            FaultReport(stored, pending, now())
        } finally {
            withContext(NonCancellable) { ask(HEADERS_OFF) }
        }
    }

    /** EcoSport = ISO 15765-4 CAN 11-bit/500k, so ATSP6 skips the slow protocol search. */
    suspend fun connect(): Unit = link.withLock {
        transport.open()
        for (c in listOf("ATZ", "ATE0", "ATL0", "ATS0", "ATH0", "ATAT1", "ATSP6")) ask(c)
        val found = mutableSetOf<Int>()
        var base = 0x00
        while (base <= 0x60) {
            val bytes = ElmParser.parseBitmap(base, ask("01%02X".format(base))) ?: break
            val set = PidDecoder.supportedFrom(base, bytes)
            found += set
            if ((base + 0x20) !in set) break
            base += 0x20
        }
        supported = Pid.values().filter { it.code in found }.toSet()
    }

    override fun samples(): Flow<VehicleSample> = flow {
        try {
            connect()
            // A vehicle that answers nothing (ignition off, bench adapter: "UNABLE TO CONNECT") is not a connection. Without PIDs there
            // was nothing to wait for either, so the loop below used to spin and emit empty samples as fast as it could.
            if (supported.none { it in PollSchedule.FAST }) throw IOException("the vehicle did not report rpm or speed")
            val schedule = PollSchedule(supported)
            var faultsAt = onFaults?.let { cb -> cb(readFaults()); now() }
            var s = VehicleSample(now())
            val misses = HashMap<Pid, Int>()
            var cycle = 0
            var silentCycles = 0
            while (true) {
                currentCoroutineContext().ensureActive()
                val cycleStart = now()
                var answered = 0
                for (pid in schedule.pidsForCycle(cycle)) {
                    val v = link.withLock { ElmParser.parse(pid, ask(pid.request)) }
                    if (v != null) { s = s.with(pid, v); misses[pid] = 0; answered++ }
                    // one miss is noise and keeps the last reading; a reading that keeps failing must not stay on screen as if it were live
                    else if ((misses.merge(pid, 1, Int::plus) ?: 0) >= MISSES_BEFORE_DROP) s = s.without(pid)
                }
                silentCycles = if (answered == 0) silentCycles + 1 else 0
                if (silentCycles >= SILENT_CYCLES_BEFORE_LOST) throw IOException("the vehicle stopped answering")
                emit(s.copy(tsMs = now()))
                if (faultsAt != null && now() - faultsAt >= faultPeriodMs) { onFaults?.invoke(readFaults()); faultsAt = now() }
                cycle++
                val spent = now() - cycleStart
                // An adapter that answers at once must not pin a core (or the bus) at thousands of cycles a second.
                if (spent < minCycleMs) delay(minCycleMs - spent)
            }
        } finally {
            withContext(NonCancellable) { transport.close() }          // a cancelled coroutine cannot suspend: without this the socket was never closed
        }
    }

    private companion object {
        const val MISSES_BEFORE_DROP = 3
        const val SILENT_CYCLES_BEFORE_LOST = 5
        const val HEADERS_ON = "ATH1"
        const val HEADERS_OFF = "ATH0"
    }
}
