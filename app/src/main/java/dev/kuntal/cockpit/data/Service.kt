package dev.kuntal.cockpit.data

import dev.kuntal.cockpit.voice.core.DueState
import dev.kuntal.cockpit.voice.core.ServiceItems
import dev.kuntal.cockpit.voice.core.ServiceLine
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/*
 * Service reminders: when each item (ServiceItems: oil, tyres, air filter, brakes, insurance, PUC) was last done, and what is left
 * until the next one, by distance and by date, whichever comes first. Recorded by voice ("oil change done") or on Diagnostics'
 * Service panel. The distance is the odometer (Canbox) when both ends have it, else the recorded trips since.
 */

/** [item] was last done at [doneMs], with the odometer at [odoKm] when it was known. */
data class ServiceRecord(val item: String, val doneMs: Long, val odoKm: Int? = null, val demo: Boolean = false)

interface ServiceLog {
    /** The latest record of each item. */
    fun all(): List<ServiceRecord>
    fun put(r: ServiceRecord)
}

class MemoryServiceLog(records: List<ServiceRecord> = emptyList()) : ServiceLog {
    private val m = LinkedHashMap<String, ServiceRecord>().apply { records.forEach { put(it.item, it) } }
    override fun all() = synchronized(m) { m.values.toList() }
    override fun put(r: ServiceRecord) { synchronized(m) { m[r.item] = r }; StoreChanges.bump() }
}

/**
 * A history to show what the reminders look like: the PUC lapsed a month ago, insurance is due in two weeks, the oil change in about
 * 300 km (against the demo odometer, 48,2xx km), the rest are fine.
 */
class MockServiceLog(nowMs: Long, zone: ZoneId = ZoneId.systemDefault()) : ServiceLog {
    private val log by lazy {
        val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
        fun ago(days: Long) = today.minusDays(days).atTime(NOON, 0).atZone(zone).toInstant().toEpochMilli()
        MemoryServiceLog(listOf(
            ServiceRecord(ServiceItems.OIL, ago(300), 38_500, demo = true),
            ServiceRecord(ServiceItems.TYRES, ago(95), 44_000, demo = true),
            ServiceRecord(ServiceItems.AIR_FILTER, ago(400), 30_000, demo = true),
            ServiceRecord(ServiceItems.BRAKES, ago(240), 40_000, demo = true),
            ServiceRecord(ServiceItems.INSURANCE, ago(351), demo = true),
            ServiceRecord(ServiceItems.PUC, ago(212), demo = true),
        ))
    }
    override fun all() = log.all()
    override fun put(r: ServiceRecord) = log.put(r)
    private companion object { const val NOON = 12 }
}

/** One line per item in [file]: item, time, odometer ("-" when unknown). The last line of an item wins; corrupt lines are skipped. */
class FileServiceLog(
    private val file: File,
    private val writer: java.util.concurrent.Executor = java.util.concurrent.Executor { it.run() },
) : ServiceLog {
    private val lock = Any()
    private var cache: Map<String, ServiceRecord>? = null

    override fun all(): List<ServiceRecord> = synchronized(lock) { map().values.toList() }

    override fun put(r: ServiceRecord) {
        val next = synchronized(lock) { (map() + (r.item to r)).also { cache = it } }
        StoreChanges.bump()
        writer.execute { synchronized(file) { TextFiles.write(file, next.values.joinToString("") { encode(it) + "\n" }) } }
    }

    private fun map(): Map<String, ServiceRecord> = cache ?: load().also { cache = it }

    private fun load(): Map<String, ServiceRecord> =
        TextFiles.lines(file).mapNotNull(::decode).associateBy { it.item }

    companion object {
        fun encode(r: ServiceRecord) = listOf(r.item, r.doneMs, r.odoKm ?: "-").joinToString("\t")
        fun decode(line: String): ServiceRecord? {
            val c = TextFiles.cells(line)
            val item = c.getOrNull(0)?.takeIf { it in ServiceItems.ALL }
            val at = c.getOrNull(1)?.toLongOrNull()
            val odo = c.getOrNull(2)?.toIntOrNull()?.takeIf { it in 0..FileFuelLog.MAX_ODO }
            return if (item == null || at == null) null else ServiceRecord(item, at, odo)
        }
    }
}

/** The owner's records; with Demo data, the invented ones fill in any item the owner has not recorded. */
class CompositeServiceLog(private val real: ServiceLog, private val demo: ServiceLog?) : ServiceLog {
    override fun all(): List<ServiceRecord> {
        val mine = real.all().associateBy { it.item }
        return ServiceItems.ALL.mapNotNull { mine[it] ?: demo?.all()?.firstOrNull { d -> d.item == it } }
    }
    override fun put(r: ServiceRecord) = real.put(r)
}

/** An item for the Service panel: its status and when it was last done (null = never recorded). */
data class ServiceRow(val line: ServiceLine, val doneMs: Long?, val demo: Boolean = false)

object ServiceDue {
    const val SOON_KM = 500
    const val SOON_DAYS = 14
    private const val MAX_KM = 10_000_000L
    private const val MAX_DAYS = 1_000_000L

    /** Every item, in [ServiceItems.ALL] order; an item never recorded is [DueState.Unknown]. */
    fun lines(records: List<ServiceRecord>, odoKm: Int?, trips: List<TripRecord>, nowMs: Long, zone: ZoneId): List<ServiceLine> {
        val by = records.associateBy { it.item }
        return ServiceItems.ALL.map { item -> by[item]?.let { line(it, odoKm, trips, nowMs, zone) } ?: ServiceLine(item, DueState.Unknown) }
    }

    fun rows(records: List<ServiceRecord>, odoKm: Int?, trips: List<TripRecord>, nowMs: Long, zone: ZoneId): List<ServiceRow> {
        val by = records.associateBy { it.item }
        return lines(records, odoKm, trips, nowMs, zone).map { l -> by[l.item].let { ServiceRow(l, it?.doneMs, it?.demo == true) } }
    }

    fun line(r: ServiceRecord, odoKm: Int?, trips: List<TripRecord>, nowMs: Long, zone: ZoneId): ServiceLine {
        // In Long, then clamped: a damaged record (odometer -2e9, a time 292 million years out) wrapped Int into "due" or "fine".
        val kmLeft = ServiceItems.everyKm(r.item)?.let { every -> (every - driven(r, odoKm, trips, nowMs)).toInt() }
        val daysLeft = ServiceItems.everyMonths(r.item)?.let { m ->
            val done = date(r.doneMs.coerceAtMost(nowMs), zone)                 // done in the future = the clock was wrong then: today
            ChronoUnit.DAYS.between(date(nowMs, zone), done.plusMonths(m.toLong())).coerceIn(-MAX_DAYS, MAX_DAYS).toInt()
        }
        val due = (kmLeft != null && kmLeft <= 0) || (daysLeft != null && daysLeft <= 0)
        val soon = (kmLeft != null && kmLeft <= SOON_KM) || (daysLeft != null && daysLeft <= SOON_DAYS)
        return ServiceLine(r.item, if (due) DueState.Due else if (soon) DueState.Soon else DueState.Ok, kmLeft, daysLeft)
    }

    /** Km since [r]: the odometer when both ends have it, else the recorded trips that started since. */
    private fun driven(r: ServiceRecord, odoKm: Int?, trips: List<TripRecord>, nowMs: Long): Long {
        val then = r.odoKm?.takeIf { it >= 0 }
        val km = if (then != null && odoKm != null && odoKm >= then) odoKm.toLong() - then
        else trips.filter { it.startMs >= r.doneMs && it.startMs <= nowMs }.sumOf { it.distanceKm.takeIf { d -> d.isFinite() && d > 0 } ?: 0.0 }.toLong()
        return km.coerceIn(0, MAX_KM)
    }

    private fun date(ms: Long, zone: ZoneId): LocalDate = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
}
