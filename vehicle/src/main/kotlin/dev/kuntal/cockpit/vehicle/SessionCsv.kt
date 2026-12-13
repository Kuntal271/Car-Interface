package dev.kuntal.cockpit.vehicle

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/**
 * Recorded drives (plan 1.7): one CSV line per [VehicleSample], columns in declaration order, header first, an empty cell = null.
 * A drive recorded in the car can be replayed on the emulator with its original timing ([ReplaySource]) to tune the UI.
 */
object SessionCsv {
    val COLUMNS = listOf(
        "tsMs", "rpm", "speedKmh", "coolantC", "intakeC", "ambientC", "oilC", "mapKpa", "baroKpa", "throttlePct", "loadPct", "fuelPct", "batteryV",
    )
    val HEADER: String = COLUMNS.joinToString(",")
    /** The PID behind each column after tsMs, in [COLUMNS] order. */
    private val PIDS = listOf(
        Pid.RPM, Pid.SPEED, Pid.COOLANT_TEMP, Pid.INTAKE_TEMP, Pid.AMBIENT_TEMP, Pid.OIL_TEMP, Pid.MAP, Pid.BARO, Pid.THROTTLE,
        Pid.ENGINE_LOAD, Pid.FUEL_LEVEL, Pid.MODULE_VOLTAGE,
    )

    /** Whole numbers without ".0" (most PIDs are integers), everything else as Kotlin prints it, so parsing gives the same double back. */
    private fun cell(v: Double?): String =
        v?.let { if (it == Math.rint(it) && kotlin.math.abs(it) < LONG_SAFE) it.toLong().toString() else it.toString() }.orEmpty()
    private const val LONG_SAFE = 1e15

    fun line(s: VehicleSample): String = listOf(
        s.tsMs.toString(), cell(s.rpm), cell(s.speedKmh), cell(s.coolantC), cell(s.intakeC), cell(s.ambientC), cell(s.oilC),
        cell(s.mapKpa), cell(s.baroKpa), cell(s.throttlePct), cell(s.loadPct), cell(s.fuelPct), cell(s.batteryV),
    ).joinToString(",")

    fun write(samples: Iterable<VehicleSample>): String = buildString {
        append(HEADER).append('\n')
        for (s in samples) append(line(s)).append('\n')
    }

    /** One line back to a sample; null for the header, a blank line, or anything malformed (a recording cut off mid-line). */
    fun parse(line: String): VehicleSample? {
        val c = line.trim().split(',')
        if (c.size != COLUMNS.size) return null
        val ts = c[0].toLongOrNull() ?: return null
        val v = DoubleArray(COLUMNS.size - 1)
        val present = BooleanArray(v.size)
        for (i in 1 until c.size) {
            if (c[i].isEmpty()) continue
            val d = c[i].toDoubleOrNull()?.takeIf { it.isFinite() } ?: return null
            // A number no car reports (an edited or damaged file: speed 1e9, fuel 500 %) is unknown, as from the adapter.
            if (!PidDecoder.plausible(PIDS[i - 1], d)) continue
            v[i - 1] = d; present[i - 1] = true
        }
        val g = List(v.size) { if (present[it]) v[it] else null }
        var i = 0
        fun next() = g[i++]
        return VehicleSample(ts, next(), next(), next(), next(), next(), next(), next(), next(), next(), next(), next(), next())
    }

    /** At most [MAX_REPLAY] samples (about 2 h 45 min at 25 Hz): a ten-hour recording would otherwise be ~900k objects in memory. */
    fun read(lines: Sequence<String>): List<VehicleSample> = lines.mapNotNull(::parse).take(MAX_REPLAY).toList()

    const val MAX_REPLAY = 250_000
}

/**
 * Plays recorded samples back with their original spacing (scaled by [speedFactor]), stamped on this device's monotonic clock so
 * trip and rate maths downstream behave as if live. Gaps longer than [maxGapMs] (the recording paused) are shortened to it; a gap
 * of zero or less (a repeated or backwards timestamp, the jump from the end of the loop back to its start) waits [MIN_CYCLE_MS], so
 * a one-line recording cannot loop without ever suspending.
 */
class ReplaySource(
    private val samples: List<VehicleSample>,
    private val speedFactor: Double = 1.0,
    private val loop: Boolean = true,
    private val now: () -> Long = MonotonicClock,
    private val maxGapMs: Long = 2_000,
    private val sleep: suspend (Long) -> Unit = { delay(it) },
) : VehicleSource {
    init { require(speedFactor > 0) { "speedFactor must be positive" } }

    override fun samples(): Flow<VehicleSample> = flow {
        if (samples.isEmpty()) return@flow
        var prev: Long? = null
        do {
            for (s in samples) {
                prev?.let { p -> sleep(pause(s.tsMs - p)) }
                prev = s.tsMs
                emit(s.copy(tsMs = now()))
            }
        } while (loop)
    }

    private fun pause(gap: Long): Long = if (gap <= 0) MIN_CYCLE_MS else (gap.coerceAtMost(maxGapMs) / speedFactor).toLong().coerceAtLeast(1)
}
