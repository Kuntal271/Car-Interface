package dev.kuntal.cockpit.data

import dev.kuntal.cockpit.vehicle.FaultReport
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/*
 * Fault codes. A live ELM327 session reads the fault memory with OBD modes 03 (stored) and 07 (pending) when it connects and every
 * few minutes (owner decision 2026-12-09, ADR-0003). Clearing codes is mode 04, which CommandGuard still refuses: this app can show
 * a fault but never erase one. With Demo data on, [MockDiagSource] shows three invented codes, labelled as such.
 */

enum class DtcStatus(val label: String) { Stored("Stored"), Pending("Pending"), Permanent("Permanent") }

/** [mapKpa] is manifold pressure, absolute (as OBD reports it); [boostKpa] is that against a standard atmosphere, for a gauge-style figure. */
data class FreezeFrame(val rpm: Int, val speedKmh: Int, val coolantC: Int, val loadPct: Int, val mapKpa: Int, val fuelTrimPct: Double) {
    val boostKpa: Double get() = mapKpa - STD_ATM_KPA
    private companion object { const val STD_ATM_KPA = 101.3 }
}

data class Dtc(val code: String, val title: String, val status: DtcStatus, val detail: String, val freeze: FreezeFrame?)

interface DiagSource {
    /** True for invented data: the screen labels it. */
    val demo: Boolean

    /** The codes now; null = not read yet (no adapter session, or the car did not answer). Empty = read, no faults. */
    fun faults(): List<Dtc>?

    /** [faults] as it changes. */
    fun updates(): Flow<List<Dtc>?> = flowOf(faults())
}

/** Three invented codes, deterministic. Never real data. */
class MockDiagSource : DiagSource {
    override val demo = true
    override fun faults(): List<Dtc> = listOf(
        Dtc("P0299", "Turbocharger underboost", DtcStatus.Stored, "Boost stayed below target under load. Check hoses and the wastegate.",
            FreezeFrame(rpm = 4_200, speedKmh = 96, coolantC = 91, loadPct = 84, mapKpa = 128, fuelTrimPct = 3.1)),
        Dtc("P0171", "System too lean, bank 1", DtcStatus.Pending, "Fuel trim ran positive for several drive cycles.",
            FreezeFrame(rpm = 1_900, speedKmh = 52, coolantC = 90, loadPct = 31, mapKpa = 88, fuelTrimPct = 11.7)),
        Dtc("P0456", "Evap system leak, very small", DtcStatus.Stored, "Often a loose fuel cap.", null),
    )
}

/**
 * The latest fault memory of the live adapter session. Process-wide because the ELM327 session is built deep inside the source
 * factory; the factory clears it whenever the owner switches source, so a report never outlives the adapter that produced it.
 */
object FaultHub {
    private val s = MutableStateFlow<FaultReport?>(null)
    val reports: StateFlow<FaultReport?> = s.asStateFlow()
    /**
     * A report replaces the shown one whole (stored and pending always come from the same read). One that was read before the report
     * already shown (two reads finishing out of order) is dropped, so the screen never goes back to an older answer.
     */
    fun publish(r: FaultReport) { s.update { cur -> if (cur != null && r.readAtMs < cur.readAtMs) cur else r } }
    fun clear() { s.value = null }
}

/** Real fault codes from [reports] (the adapter session), described from the generic SAE J2012 table. */
class ObdDiagSource(private val reports: StateFlow<FaultReport?> = FaultHub.reports) : DiagSource {
    override val demo = false
    override fun faults(): List<Dtc>? = toDtcs(reports.value)
    override fun updates(): Flow<List<Dtc>?> = reports.map(::toDtcs)

    companion object {
        fun toDtcs(r: FaultReport?): List<Dtc>? {
            if (r == null || !r.answered) return null
            // stored codes unknown and nothing pending: that is "not read", not "no faults" (the screen would say no codes are stored)
            if (r.stored == null && r.pending.isNullOrEmpty()) return null
            val stored = r.stored.orEmpty()
            val pending = r.pending.orEmpty().filterNot { it in stored }
            return stored.map { dtc(it, DtcStatus.Stored) } + pending.map { dtc(it, DtcStatus.Pending) }
        }

        private fun dtc(code: String, status: DtcStatus): Dtc {
            val detail = when (status) {
                DtcStatus.Stored -> "Confirmed by the engine computer and stored. ${DtcText.family(code)}"
                DtcStatus.Pending -> "Seen during the current or last drive cycle, not yet confirmed. ${DtcText.family(code)}"
                DtcStatus.Permanent -> DtcText.family(code)
            }
            return Dtc(code, DtcText.title(code), status, detail, freeze = null)
        }
    }
}

/** Short descriptions of common generic (SAE J2012) codes, chosen for a turbocharged petrol engine. Anything else gets its family. */
object DtcText {
    private const val CODE_LENGTH = 5
    private val TITLES = mapOf(
        "P0010" to "Camshaft actuator circuit, bank 1", "P0011" to "Camshaft timing over-advanced, bank 1",
        "P0012" to "Camshaft timing over-retarded, bank 1", "P0016" to "Crank / cam position correlation, bank 1",
        "P0030" to "O2 sensor heater circuit, bank 1 sensor 1", "P0068" to "MAP / MAF and throttle correlation",
        "P0101" to "Mass air flow sensor range", "P0102" to "Mass air flow sensor circuit low",
        "P0106" to "MAP sensor range / performance", "P0113" to "Intake air temp sensor circuit high",
        "P0117" to "Coolant temp sensor circuit low", "P0118" to "Coolant temp sensor circuit high",
        "P0121" to "Throttle position sensor A range", "P0128" to "Thermostat below regulating temperature",
        "P0130" to "O2 sensor circuit, bank 1 sensor 1", "P0133" to "O2 sensor slow response, bank 1 sensor 1",
        "P0171" to "System too lean, bank 1", "P0172" to "System too rich, bank 1",
        "P0234" to "Turbocharger overboost", "P0236" to "Boost sensor A range / performance", "P0299" to "Turbocharger underboost",
        "P0300" to "Random / multiple cylinder misfire",
        "P0325" to "Knock sensor 1 circuit, bank 1", "P0335" to "Crankshaft position sensor A circuit",
        "P0340" to "Camshaft position sensor A circuit, bank 1", "P0420" to "Catalyst efficiency below threshold, bank 1",
        "P0442" to "Evap system leak, small", "P0455" to "Evap system leak, large", "P0456" to "Evap system leak, very small",
        "P0500" to "Vehicle speed sensor A", "P0505" to "Idle air control system",
        "P0562" to "System voltage low", "P0563" to "System voltage high", "P0603" to "Control module keep-alive memory error",
        "P0700" to "Transmission control system (MIL request)",
        "P2195" to "O2 sensor stuck lean, bank 1 sensor 1", "P2196" to "O2 sensor stuck rich, bank 1 sensor 1",
        "U0100" to "Lost communication with engine computer", "U0121" to "Lost communication with ABS module",
        "U0140" to "Lost communication with body control module",
        // overheating and oil pressure first of all (night review C4): they were "powertrain fault", behind low fuel
        "P0217" to "Engine overheating", "P1285" to "Cylinder head overheating", "P1299" to "Cylinder head overheat protection on",
        "P0524" to "Engine oil pressure too low", "P0522" to "Oil pressure sensor circuit low",
        "P0116" to "Coolant temp sensor range / performance", "P0087" to "Fuel rail pressure too low", "P0480" to "Cooling fan control circuit",
        "P0013" to "Camshaft actuator B circuit, bank 1", "P0014" to "Camshaft B timing over-advanced, bank 1",
        "P0015" to "Camshaft B timing over-retarded, bank 1", "P0017" to "Crank / cam B position correlation, bank 1",
        "P0351" to "Ignition coil A circuit", "P0352" to "Ignition coil B circuit", "P0353" to "Ignition coil C circuit",
    )
    /** Stop the engine: it is overheating or has no oil pressure. */
    private val STOP_NOW = setOf("P0217", "P1285", "P1299", "P0524")
    /** Can wait for the next visit: the evaporative system's leaks. */
    private val CAN_WAIT = setOf("P0442", "P0455", "P0456")

    fun title(code: String): String {
        TITLES[code]?.let { return it }
        val cyl = Regex("P030([1-9])").matchEntire(code)?.groupValues?.get(1)
        if (cyl != null) return "Cylinder $cyl misfire detected"
        return when (code.firstOrNull()) { 'P' -> "Powertrain fault"; 'C' -> "Chassis fault"; 'B' -> "Body fault"; 'U' -> "Network fault"; else -> "Fault" }
    }

    /** Generic (the same meaning on every car) or manufacturer-specific (look it up for Ford). */
    fun family(code: String): String {
        val generic = code.length == CODE_LENGTH && when (code[0]) {
            'P' -> code[1] == '0' || code[1] == '2' || (code[1] == '3' && code[2] >= '4')
            else -> code[1] == '0'
        }
        return when {
            generic -> "Generic code."
            code in TITLES -> "Ford-specific code."
            else -> "Ford code this app does not know. Note it for the workshop."
        }
    }

    /** How soon a code needs the driver: stop now (overheating, oil pressure), soon, or it can wait (a pending code, a small leak). */
    fun urgency(code: String, status: DtcStatus = DtcStatus.Stored): DtcUrgency = when {
        code in STOP_NOW -> DtcUrgency.StopNow
        status == DtcStatus.Pending || code in CAN_WAIT -> DtcUrgency.CanWait
        else -> DtcUrgency.Soon
    }

    /** [codes] most urgent first, the order they are read out and listed in; within one urgency as the car gave them. */
    fun byUrgency(codes: List<Dtc>): List<Dtc> = codes.sortedBy { urgency(it.code, it.status).ordinal }
}

/** Most urgent first. */
enum class DtcUrgency { StopNow, Soon, CanWait }

/** The notes shown on the fault views. */
object DiagNote {
    const val DEMO_SUB = "Demo codes"
    const val EXPLAIN_DEMO = "These codes are invented demo data."
    const val EXPLAIN_REAL = "Read from the car with Mode 03 (stored) and Mode 07 (pending). This app never clears codes (Mode 04 is blocked)."
    const val NOT_READ = "Not read"
    const val WAITING = "Waiting for adapter"
}
