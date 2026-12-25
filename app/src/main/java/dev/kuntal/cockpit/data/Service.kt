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
 * Service reminders: when each item (ServiceItems: oil, tyres, coolant, the timing belt, insurance, PUC...) was last done, and what is left
 * until the next one, by distance and by date, whichever comes first. Recorded by voice ("oil change done") or on Diagnostics'
 * Service panel. The distance is the odometer (Canbox) when both ends have it, else the recorded trips since.
 */

/**
 * [item] was last done at [doneMs], with the odometer at [odoKm] when it was known. [untilMs]: for a paper that runs out (insurance,
 * PUC), the day it runs out as the driver set it from the paper; it then wins over [doneMs] plus the usual period.
 */
data class ServiceRecord(val item: String, val doneMs: Long, val odoKm: Int? = null, val demo: Boolean = false, val untilMs: Long? = null)

/**
 * Dates the driver sets for a service, by touch or by voice. On day one every item read "Never recorded" and the only way to record
 * one was "done today", so every reminder after that was wrong. A job is dated in the past (never in the future, never before
 * [ServiceItems.earliestYears]); insurance and PUC are set by the day they run out, which may be ahead or already gone.
 */
object ServiceDates {
    const val UNTIL_YEARS = 2L
    private const val NOON = 12

    /** Insurance and the PUC certificate: set by the date they run out, as printed on the paper. */
    fun byExpiry(item: String) = item == ServiceItems.INSURANCE || item == ServiceItems.PUC

    /** The dates the picker offers for [item]: done dates up to today, expiry dates around it. */
    fun range(item: String, today: LocalDate): ClosedRange<LocalDate> =
        if (byExpiry(item)) today.minusYears(UNTIL_YEARS)..today.plusYears(UNTIL_YEARS) else today.minusYears(ServiceItems.earliestYears(item))..today

    /** [date] held to [range]: a done date in the future is today, never a date ahead. */
    fun clamp(item: String, date: LocalDate, today: LocalDate): LocalDate {
        val r = range(item, today)
        return if (date < r.start) r.start else if (date > r.endInclusive) r.endInclusive else date
    }

    /** "on 14 February 2026", for the notice after a date is set. */
    fun say(date: LocalDate): String = "on " + SAY.format(date)
    private val SAY = java.time.format.DateTimeFormatter.ofPattern("d MMMM yyyy", java.util.Locale.US)

    /** Noon of [date] in [zone]: a day that stays the same day whatever the time zone does an hour either way. */
    fun noon(date: LocalDate, zone: ZoneId): Long = date.atTime(NOON, 0).atZone(zone).toInstant().toEpochMilli()

    /**
     * The record for "done on [date]" (a past day: the odometer then is not known, so the distance since counts the trips since), or,
     * for insurance and PUC with [expiry], "runs out on [date]". [odoKm] is kept only for a job dated today.
     */
    fun record(item: String, date: LocalDate, today: LocalDate, zone: ZoneId, odoKm: Int?, expiry: Boolean = byExpiry(item)): ServiceRecord {
        val d = if (expiry) clamp(item, date, today) else date.coerceAtMost(today)
        if (!expiry) return ServiceRecord(item, noon(d, zone), odoKm.takeIf { d == today })
        val months = ServiceItems.everyMonths(item)?.toLong() ?: 0
        return ServiceRecord(item, noon(d.minusMonths(months).coerceAtMost(today), zone), null, untilMs = noon(d, zone))
    }
}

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
            ServiceRecord(ServiceItems.COOLANT, ago(700), demo = true),
            ServiceRecord(ServiceItems.TIMING_BELT, ago(700), 24_000, demo = true),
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

    override fun put(r: ServiceRecord) = putAll(listOf(r))

    /** A copy's records ([CopyMerge.service]: the newer of each item) in one write; returns how many were taken. */
    fun bringIn(incoming: List<ServiceRecord>): Int = synchronized(lock) { CopyMerge.service(all(), incoming).also(::putAll).size }

    private fun putAll(rs: List<ServiceRecord>) {
        if (rs.isEmpty()) return
        val next = synchronized(lock) { (map() + rs.associateBy { it.item }).also { cache = it } }
        StoreChanges.bump()
        writer.execute { synchronized(file) { TextFiles.write(file, next.values.joinToString("") { encode(it) + "\n" }) } }
    }

    private fun map(): Map<String, ServiceRecord> = cache ?: load().also { cache = it }

    private fun load(): Map<String, ServiceRecord> =
        TextFiles.lines(file).mapNotNull(::decode).associateBy { it.item }

    companion object {
        // A fourth column (the day a paper runs out) was added later: lines with three still load, as records without it.
        fun encode(r: ServiceRecord) = listOf(r.item, r.doneMs, r.odoKm ?: "-", r.untilMs ?: "-").joinToString("\t")
        fun decode(line: String): ServiceRecord? {
            val c = TextFiles.cells(line)
            val item = c.getOrNull(0)?.takeIf { it in ServiceItems.ALL }
            val at = c.getOrNull(1)?.toLongOrNull()
            val odo = c.getOrNull(2)?.toIntOrNull()?.takeIf { it in 0..FileFuelLog.MAX_ODO }
            val until = c.getOrNull(UNTIL)?.toLongOrNull()?.takeIf { ServiceDates.byExpiry(item.orEmpty()) }
            return if (item == null || at == null) null else ServiceRecord(item, at, odo, untilMs = until)
        }
        private const val UNTIL = 3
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
data class ServiceRow(val line: ServiceLine, val doneMs: Long?, val demo: Boolean = false, val untilMs: Long? = null)

object ServiceDue {
    const val SOON_KM = 500
    const val SOON_DAYS = 14
    private const val MAX_KM = 10_000_000L
    private const val MAX_DAYS = 1_000_000L

    /** Every item, in [ServiceItems.ALL] order; an item never recorded is [DueState.Unknown]. */
    fun lines(records: List<ServiceRecord>, odoKm: Int?, trips: List<TripRecord>, nowMs: Long, zone: ZoneId): List<ServiceLine> {
        val by = records.associateBy { it.item }
        val year = date(nowMs, zone).year
        return ServiceItems.ALL.map { item ->
            by[item]?.let { line(it, odoKm, trips, nowMs, zone) } ?: ServiceLine(item, DueState.Unknown, byAge = ServiceItems.dueByAge(item, year))
        }
    }

    fun rows(records: List<ServiceRecord>, odoKm: Int?, trips: List<TripRecord>, nowMs: Long, zone: ZoneId): List<ServiceRow> {
        val by = records.associateBy { it.item }
        return lines(records, odoKm, trips, nowMs, zone).map { l -> by[l.item].let { ServiceRow(l, it?.doneMs, it?.demo == true, it?.untilMs) } }
    }

    fun line(r: ServiceRecord, odoKm: Int?, trips: List<TripRecord>, nowMs: Long, zone: ZoneId): ServiceLine {
        // In Long, then clamped: a damaged record (odometer -2e9, a time 292 million years out) wrapped Int into "due" or "fine".
        val kmLeft = ServiceItems.everyKm(r.item)?.let { every -> (every - driven(r, odoKm, trips, nowMs)).toInt() }
        val daysLeft = r.untilMs?.let { until -> ChronoUnit.DAYS.between(date(nowMs, zone), date(until, zone)).coerceIn(-MAX_DAYS, MAX_DAYS).toInt() }
            ?: ServiceItems.everyMonths(r.item)?.let { m ->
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
